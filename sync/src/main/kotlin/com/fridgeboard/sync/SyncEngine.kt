package com.fridgeboard.sync

import com.fridgeboard.shared.board.BoardOperation
import com.fridgeboard.shared.board.BoardRules
import com.fridgeboard.shared.board.BoardState
import com.fridgeboard.shared.board.RejectionReason
import com.fridgeboard.shared.protocol.ClientMessage
import com.fridgeboard.shared.protocol.LockPurpose
import com.fridgeboard.shared.protocol.ServerMessage
import com.fridgeboard.shared.protocol.SyncTimings
import kotlin.time.Duration
import kotlin.time.TimeMark
import kotlin.time.TimeSource
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class SyncEngine(
    private val clientId: String,
    private val transport: Transport,
    private val timeSource: TimeSource = TimeSource.Monotonic,
) {
    private val mutex = Mutex()
    private var confirmedBoard = BoardState()
    private var lastSequenceNumber = 0L
    private var lastCreatedMutationId = 0L
    private val pendingMutations = mutableListOf<ClientMessage.Mutation>()
    private val requestedLockPurposeByCardId = mutableMapOf<String, LockPurpose>()
    private val sendTimesByMutationId = mutableMapOf<Long, TimeMark>()
    private val dragByCardId = mutableMapOf<String, ServerMessage.CardDragged>()
    private var lastDragSendTime: TimeMark? = null
    private var lastLatency: Duration? = null
    private var isConnected = false

    private val mutableVisibleBoard = MutableStateFlow(BoardState())
    val visibleBoard: StateFlow<BoardState> = mutableVisibleBoard.asStateFlow()

    private val mutableStatus = MutableStateFlow(SyncStatus())
    val status: StateFlow<SyncStatus> = mutableStatus.asStateFlow()

    private val mutableConfirmedSnapshot = MutableStateFlow(ConfirmedSnapshot())
    val confirmedSnapshot: StateFlow<ConfirmedSnapshot> = mutableConfirmedSnapshot.asStateFlow()

    private val rejectionChannel = Channel<RejectionReason>(Channel.UNLIMITED)
    val rejections: Flow<RejectionReason> = rejectionChannel.receiveAsFlow()

    private val lockDenialChannel = Channel<ServerMessage.LockDenied>(Channel.UNLIMITED)
    val lockDenials: Flow<ServerMessage.LockDenied> = lockDenialChannel.receiveAsFlow()

    suspend fun restore(snapshot: ConfirmedSnapshot) {
        mutex.withLock {
            confirmedBoard = snapshot.board
            lastSequenceNumber = snapshot.sequenceNumber
            showCurrentState()
        }
    }

    suspend fun submit(operation: BoardOperation): RejectionReason? {
        mutex.withLock {
            val rejectionReason = BoardRules.validate(visibleBoard.value, operation)
            if (rejectionReason != null) return rejectionReason

            lastCreatedMutationId++
            val mutation = ClientMessage.Mutation(lastCreatedMutationId, operation)
            pendingMutations.add(mutation)
            showCurrentState()
            if (isConnected) {
                sendMutation(mutation)
            }
            return null
        }
    }

    suspend fun acquireLock(cardId: String, purpose: LockPurpose) {
        mutex.withLock {
            requestedLockPurposeByCardId[cardId] = purpose
            if (isConnected) {
                transport.send(ClientMessage.AcquireLock(cardId, purpose))
            }
        }
    }

    suspend fun renewLocks() {
        mutex.withLock {
            if (!isConnected) return
            for (cardId in requestedLockPurposeByCardId.keys) {
                transport.send(ClientMessage.RenewLock(cardId))
            }
        }
    }

    suspend fun releaseLock(cardId: String) {
        mutex.withLock {
            requestedLockPurposeByCardId.remove(cardId) ?: return
            if (isConnected) {
                transport.send(ClientMessage.ReleaseLock(cardId))
            }
        }
    }

    suspend fun dragCard(cardId: String, x: Float, y: Float) {
        mutex.withLock {
            if (!isConnected) return
            if (requestedLockPurposeByCardId[cardId] != LockPurpose.MOVE) return

            val lastSendTime = lastDragSendTime
            val isTooSoon = lastSendTime != null && lastSendTime.elapsedNow() < SyncTimings.DRAG_UPDATE_INTERVAL
            if (isTooSoon) return

            lastDragSendTime = timeSource.markNow()
            transport.send(ClientMessage.DragCard(cardId, x, y))
        }
    }

    suspend fun hasRequestedLock(cardId: String): Boolean {
        mutex.withLock {
            return cardId in requestedLockPurposeByCardId
        }
    }

    suspend fun hasRequestedAnyLock(): Boolean {
        mutex.withLock {
            return requestedLockPurposeByCardId.isNotEmpty()
        }
    }

    suspend fun onConnected() {
        mutex.withLock {
            isConnected = true
            transport.send(ClientMessage.Hello(clientId, lastSequenceNumber))
            // The server released this phone's locks when it disconnected, so they are taken again before the changes.
            for ((cardId, purpose) in requestedLockPurposeByCardId) {
                transport.send(ClientMessage.AcquireLock(cardId, purpose))
            }
            for (pendingMutation in pendingMutations) {
                sendMutation(pendingMutation)
            }
        }
    }

    suspend fun onDisconnected() {
        mutex.withLock {
            isConnected = false
            // The server releases the locks of a disconnected phone, so no one is still dragging a card.
            dragByCardId.clear()
            showCurrentState()
        }
    }

    suspend fun receive(message: ServerMessage) {
        mutex.withLock {
            when (message) {
                is ServerMessage.OperationAccepted -> confirmOperation(message)

                is ServerMessage.MutationRejected -> dropRejectedMutation(message)

                is ServerMessage.CatchUp -> catchUp(message)

                is ServerMessage.Snapshot -> replaceBoard(message)

                // The server closes the connection after an error; the transport reconnects.
                is ServerMessage.Error -> Unit

                is ServerMessage.LockDenied -> dropDeniedLock(message)

                is ServerMessage.CardDragged -> dragByCardId[message.cardId] = message

                // A new holder or no holder at all means the previous drag is over.
                is ServerMessage.LockChanged -> dragByCardId.remove(message.cardId)

                is ServerMessage.LockGranted -> Unit
            }
            showCurrentState()
        }
    }

    private fun confirmOperation(message: ServerMessage.OperationAccepted) {
        applyConfirmedOperation(message.sequenceNumber, message.operation)
        if (message.operation is BoardOperation.MoveCard) {
            dragByCardId.remove(message.operation.cardId)
        }
        if (message.clientId == clientId) {
            measureLatency(message.mutationId)
            dropPendingUpTo(message.mutationId)
        }
    }

    private fun sendMutation(mutation: ClientMessage.Mutation) {
        sendTimesByMutationId[mutation.mutationId] = timeSource.markNow()
        transport.send(mutation)
    }

    private fun measureLatency(mutationId: Long) {
        val sendTime = sendTimesByMutationId[mutationId] ?: return
        lastLatency = sendTime.elapsedNow()
    }

    private fun dropRejectedMutation(message: ServerMessage.MutationRejected) {
        dropPendingUpTo(message.mutationId)
        rejectionChannel.trySend(message.reason)
    }

    private fun dropDeniedLock(message: ServerMessage.LockDenied) {
        requestedLockPurposeByCardId.remove(message.cardId)
        lockDenialChannel.trySend(message)
    }

    private fun catchUp(message: ServerMessage.CatchUp) {
        for (sequencedOperation in message.operations) {
            applyConfirmedOperation(sequencedOperation.sequenceNumber, sequencedOperation.operation)
        }
        dropPendingUpTo(message.lastMutationId)
    }

    private fun replaceBoard(message: ServerMessage.Snapshot) {
        confirmedBoard = message.board
        lastSequenceNumber = message.sequenceNumber
        dropPendingUpTo(message.lastMutationId)
    }

    private fun applyConfirmedOperation(sequenceNumber: Long, operation: BoardOperation) {
        confirmedBoard = BoardRules.applyOperation(confirmedBoard, operation, sequenceNumber)
        lastSequenceNumber = sequenceNumber
    }

    private fun dropPendingUpTo(mutationId: Long) {
        pendingMutations.removeAll { pendingMutation -> pendingMutation.mutationId <= mutationId }
        sendTimesByMutationId.keys.removeAll { sentMutationId -> sentMutationId <= mutationId }
    }

    // Cards that other phones are dragging right now are shown where they are, not where they were saved.
    private fun showDraggedCards(board: BoardState): BoardState {
        val cards = board.cards.map { card ->
            val drag = dragByCardId[card.id]
            if (drag == null) {
                card
            } else {
                card.copy(x = BoardRules.clampX(drag.x), y = BoardRules.clampY(drag.y))
            }
        }
        return board.copy(cards = cards)
    }

    private fun showCurrentState() {
        var board = confirmedBoard
        var sequenceNumber = lastSequenceNumber
        for (pendingMutation in pendingMutations) {
            val rejectionReason = BoardRules.validate(board, pendingMutation.operation)
            if (rejectionReason != null) continue

            sequenceNumber++
            board = BoardRules.applyOperation(board, pendingMutation.operation, sequenceNumber)
        }
        mutableVisibleBoard.value = showDraggedCards(board)
        mutableStatus.value = SyncStatus(
            lastSequenceNumber,
            pendingMutationCount = pendingMutations.size,
            latency = lastLatency,
        )
        mutableConfirmedSnapshot.value = ConfirmedSnapshot(confirmedBoard, lastSequenceNumber)
    }
}
