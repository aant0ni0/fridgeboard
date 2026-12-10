package com.fridgeboard.sync

import com.fridgeboard.shared.board.BoardOperation
import com.fridgeboard.shared.board.BoardRules
import com.fridgeboard.shared.board.BoardState
import com.fridgeboard.shared.board.RejectionReason
import com.fridgeboard.shared.board.Stroke
import com.fridgeboard.shared.board.StrokeColor
import com.fridgeboard.shared.board.StrokePoint
import com.fridgeboard.shared.protocol.ClientMessage
import com.fridgeboard.shared.protocol.HeldLock
import com.fridgeboard.shared.protocol.LockPurpose
import com.fridgeboard.shared.protocol.OnlineMember
import com.fridgeboard.shared.protocol.PROTOCOL_VERSION
import com.fridgeboard.shared.protocol.ServerMessage
import com.fridgeboard.shared.protocol.SyncTimings
import com.fridgeboard.shared.protocol.requiredLockPurpose
import kotlin.time.Duration
import kotlin.time.TimeMark
import kotlin.time.TimeSource
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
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

    // One stroke per person, because a person draws one stroke at a time; the list never grows past the members.
    private val strokeBeingDrawnByMemberId = mutableMapOf<String, ServerMessage.StrokeBeingDrawn>()
    private var lastStrokeProgressSendTime: TimeMark? = null
    private var lastLatency: Duration? = null
    private var isConnected = false
    private var isBoardLoaded = false

    private val mutableVisibleBoard = MutableStateFlow(BoardState())
    val visibleBoard: StateFlow<BoardState> = mutableVisibleBoard.asStateFlow()

    private val mutableStatus = MutableStateFlow(SyncStatus())
    val status: StateFlow<SyncStatus> = mutableStatus.asStateFlow()

    private val mutableConfirmedSnapshot = MutableStateFlow(ConfirmedSnapshot())
    val confirmedSnapshot: StateFlow<ConfirmedSnapshot> = mutableConfirmedSnapshot.asStateFlow()

    private val mutableRejections = eventsForEveryWindow<Rejection>()
    val rejections: SharedFlow<Rejection> = mutableRejections.asSharedFlow()

    private val mutableLockDenials = eventsForEveryWindow<ServerMessage.LockDenied>()
    val lockDenials: SharedFlow<ServerMessage.LockDenied> = mutableLockDenials.asSharedFlow()

    private val mutableLockGrants = eventsForEveryWindow<String>()
    val lockGrants: SharedFlow<String> = mutableLockGrants.asSharedFlow()

    private val mutableCollaboration = MutableStateFlow(Collaboration())
    val collaboration: StateFlow<Collaboration> = mutableCollaboration.asStateFlow()

    // Strokes the others are drawing right now, by card. They are only shown, never stored (T9).
    private val mutableStrokesBeingDrawn = MutableStateFlow<Map<String, List<Stroke>>>(emptyMap())
    val strokesBeingDrawn: StateFlow<Map<String, List<Stroke>>> = mutableStrokesBeingDrawn.asStateFlow()

    suspend fun restore(snapshot: ConfirmedSnapshot) {
        mutex.withLock {
            confirmedBoard = snapshot.board
            lastSequenceNumber = snapshot.sequenceNumber
            // Nothing saved means the phone has never had this board.
            isBoardLoaded = snapshot.sequenceNumber > 0
            showCurrentState()
        }
    }

    // After leaving the house nothing of its board may stay, so the next house starts empty (D58).
    // Mutation IDs keep counting, because the server allows a gap in them (D31).
    suspend fun clear() {
        mutex.withLock {
            confirmedBoard = BoardState()
            lastSequenceNumber = 0
            isBoardLoaded = false
            pendingMutations.clear()
            requestedLockPurposeByCardId.clear()
            sendTimesByMutationId.clear()
            dragByCardId.clear()
            strokeBeingDrawnByMemberId.clear()
            lastLatency = null
            mutableCollaboration.value = Collaboration()
            showCurrentState()
        }
    }

    suspend fun submit(operation: BoardOperation): RejectionReason? {
        mutex.withLock {
            val rejectionReason = BoardRules.validate(visibleBoard.value, operation)
            if (rejectionReason != null) return rejectionReason

            lastCreatedMutationId++
            val mutation = ClientMessage.Mutation(
                lastCreatedMutationId,
                operation,
                expectedText = textBefore(operation),
            )
            pendingMutations.add(mutation)
            showCurrentState()
            if (isConnected) {
                sendMutation(mutation)
            }
            return null
        }
    }

    // The text this phone sees now, its own unconfirmed changes included, so its next change still matches.
    private fun textBefore(operation: BoardOperation): String? {
        if (operation !is BoardOperation.SetCardText) return null
        val card = visibleBoard.value.cards.find { boardCard -> boardCard.id == operation.cardId }
        return card?.text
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
            for ((cardId, purpose) in requestedLockPurposeByCardId) {
                transport.send(ClientMessage.RenewLock(cardId, purpose))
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

            if (isTooSoonAfter(lastDragSendTime)) return

            lastDragSendTime = timeSource.markNow()
            transport.send(ClientMessage.DragCard(cardId, x, y))
        }
    }

    suspend fun sendStrokeProgress(
        cardId: String,
        strokeId: String,
        points: List<StrokePoint>,
        color: StrokeColor,
        width: Float,
    ) {
        mutex.withLock {
            if (!isConnected) return
            if (isTooSoonAfter(lastStrokeProgressSendTime)) return

            lastStrokeProgressSendTime = timeSource.markNow()
            transport.send(ClientMessage.StrokeProgress(cardId, strokeId, points, color, width))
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
            transport.send(ClientMessage.Hello(clientId, lastSequenceNumber, PROTOCOL_VERSION))
            // The server released this phone's locks when it disconnected, so they are taken again before the changes.
            for ((cardId, purpose) in requestedLockPurposeByCardId) {
                transport.send(ClientMessage.AcquireLock(cardId, purpose))
            }
            for (pendingMutation in pendingMutations) {
                resendMutation(pendingMutation)
            }
            showCurrentState()
        }
    }

    suspend fun onDisconnected() {
        mutex.withLock {
            isConnected = false
            // Without a connection nobody's presence or locks are known, and no one is still dragging or drawing.
            dragByCardId.clear()
            strokeBeingDrawnByMemberId.clear()
            mutableCollaboration.value = Collaboration()
            showCurrentState()
        }
    }

    suspend fun receive(message: ServerMessage) {
        mutex.withLock {
            when (message) {
                is ServerMessage.OperationAccepted -> confirmOperation(message)

                is ServerMessage.MutationRejected -> dropRejectedMutation(message)

                is ServerMessage.CatchUp -> {
                    catchUp(message)
                    replaceCollaboration(message.presence, message.locks)
                }

                is ServerMessage.Snapshot -> {
                    replaceBoard(message)
                    replaceCollaboration(message.presence, message.locks)
                }

                is ServerMessage.Presence -> replaceOnlineMembers(message.members)

                // The server closes the connection after an error; the transport reconnects.
                is ServerMessage.Error -> Unit

                is ServerMessage.LockDenied -> dropDeniedLock(message)

                is ServerMessage.CardDragged -> dragByCardId[message.cardId] = message

                is ServerMessage.StrokeBeingDrawn -> strokeBeingDrawnByMemberId[message.memberId] = message

                is ServerMessage.LockChanged -> replaceLockHolders(message)

                is ServerMessage.LockGranted -> mutableLockGrants.tryEmit(message.cardId)
            }
            forgetStrokesTheBoardWouldRefuse()
            showCurrentState()
        }
    }

    private fun confirmOperation(message: ServerMessage.OperationAccepted) {
        applyConfirmedOperation(message.sequenceNumber, message.operation)
        forgetFinishedLiveChange(message.operation)
        if (message.clientId == clientId) {
            measureLatency(message.mutationId)
            dropPendingUpTo(message.mutationId)
        }
    }

    // A change made just before the connection was lost may have given its lock back already,
    // so it takes the lock again only for itself. If someone else took the card meanwhile, it is refused.
    private fun resendMutation(mutation: ClientMessage.Mutation) {
        val cardId = mutation.operation.cardId
        val requiredPurpose = mutation.operation.requiredLockPurpose()
        if (requiredPurpose == null || cardId in requestedLockPurposeByCardId) {
            sendMutation(mutation)
            return
        }
        transport.send(ClientMessage.AcquireLock(cardId, requiredPurpose))
        sendMutation(mutation)
        transport.send(ClientMessage.ReleaseLock(cardId))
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
        val rejectedMutation = pendingMutations.find { pendingMutation ->
            pendingMutation.mutationId == message.mutationId
        }
        dropPendingUpTo(message.mutationId)
        val cardId = rejectedMutation?.operation?.cardId
        mutableRejections.tryEmit(Rejection(message.reason, cardId))
    }

    private fun dropDeniedLock(message: ServerMessage.LockDenied) {
        requestedLockPurposeByCardId.remove(message.cardId)
        mutableLockDenials.tryEmit(message)
    }

    private fun replaceCollaboration(onlineMembers: List<OnlineMember>, heldLocks: List<HeldLock>) {
        val lockHoldersByCardId = heldLocks.associate { heldLock -> heldLock.cardId to heldLock.holderMemberIds }
        mutableCollaboration.value = Collaboration(onlineMembers, lockHoldersByCardId)
    }

    private fun replaceOnlineMembers(onlineMembers: List<OnlineMember>) {
        mutableCollaboration.value = mutableCollaboration.value.copy(onlineMembers = onlineMembers)
        // A stroke of someone who left will never be finished.
        val onlineMemberIds = onlineMembers.map { member -> member.memberId }
        strokeBeingDrawnByMemberId.keys.removeAll { memberId -> memberId !in onlineMemberIds }
    }

    // A saved move or stroke replaces what was shown live; a deleted card takes its live strokes with it.
    private fun forgetFinishedLiveChange(operation: BoardOperation) {
        when (operation) {
            is BoardOperation.MoveCard -> dragByCardId.remove(operation.cardId)

            is BoardOperation.AddStroke -> {
                strokeBeingDrawnByMemberId.values.removeAll { stroke -> stroke.strokeId == operation.strokeId }
            }

            is BoardOperation.DeleteCard -> {
                dragByCardId.remove(operation.cardId)
                forgetStrokesBeingDrawnOn(operation.cardId)
            }

            is BoardOperation.AddCard,
            is BoardOperation.RestoreCard,
            is BoardOperation.SetCardText,
            is BoardOperation.SetCardColor,
            is BoardOperation.DeleteStroke,
            is BoardOperation.SetCardTitle,
            is BoardOperation.AddListItem,
            is BoardOperation.SetListItemText,
            is BoardOperation.CheckListItem,
            is BoardOperation.MoveListItem,
            is BoardOperation.DeleteListItem,
            -> Unit
        }
    }

    // A stroke the board would now refuse, for example because the drawing filled up meanwhile,
    // will never be saved, so nothing would ever replace what is shown of it.
    private fun forgetStrokesTheBoardWouldRefuse() {
        strokeBeingDrawnByMemberId.values.removeAll { strokeBeingDrawn ->
            val finishedStroke = BoardOperation.AddStroke(
                cardId = strokeBeingDrawn.cardId,
                strokeId = strokeBeingDrawn.strokeId,
                points = strokeBeingDrawn.points,
                color = strokeBeingDrawn.color,
                width = strokeBeingDrawn.width,
            )
            BoardRules.validate(confirmedBoard, finishedStroke) != null
        }
    }

    private fun forgetStrokesBeingDrawnOn(cardId: String) {
        strokeBeingDrawnByMemberId.values.removeAll { stroke -> stroke.cardId == cardId }
    }

    private fun isTooSoonAfter(lastSendTime: TimeMark?): Boolean {
        if (lastSendTime == null) return false
        return lastSendTime.elapsedNow() < SyncTimings.LIVE_UPDATE_INTERVAL
    }

    private fun strokesBeingDrawnByCardId(): Map<String, List<Stroke>> {
        val strokesByCardId = mutableMapOf<String, MutableList<Stroke>>()
        for (strokeBeingDrawn in strokeBeingDrawnByMemberId.values) {
            val stroke = Stroke(
                id = strokeBeingDrawn.strokeId,
                points = strokeBeingDrawn.points,
                color = strokeBeingDrawn.color,
                width = strokeBeingDrawn.width,
                // Drawn above the saved strokes, like the stroke under one's own finger.
                z = Long.MAX_VALUE,
            )
            val strokesOfCard = strokesByCardId.getOrPut(strokeBeingDrawn.cardId) { mutableListOf() }
            strokesOfCard.add(stroke)
        }
        return strokesByCardId
    }

    private fun replaceLockHolders(message: ServerMessage.LockChanged) {
        forgetLiveChangesOfFormerHolders(message.cardId, message.holderMemberIds)
        val lockHoldersByCardId = mutableCollaboration.value.lockHoldersByCardId.toMutableMap()
        if (message.holderMemberIds.isEmpty()) {
            lockHoldersByCardId.remove(message.cardId)
        } else {
            lockHoldersByCardId[message.cardId] = message.holderMemberIds
        }
        mutableCollaboration.value = mutableCollaboration.value.copy(lockHoldersByCardId = lockHoldersByCardId)
    }

    // Someone who no longer holds the card has stopped dragging or drawing on it, also half way through.
    private fun forgetLiveChangesOfFormerHolders(cardId: String, holderMemberIds: List<String>) {
        val drag = dragByCardId[cardId]
        if (drag != null && drag.memberId !in holderMemberIds) {
            dragByCardId.remove(cardId)
        }
        strokeBeingDrawnByMemberId.values.removeAll { stroke ->
            stroke.cardId == cardId && stroke.memberId !in holderMemberIds
        }
    }

    private fun catchUp(message: ServerMessage.CatchUp) {
        isBoardLoaded = true
        for (sequencedOperation in message.operations) {
            applyConfirmedOperation(sequencedOperation.sequenceNumber, sequencedOperation.operation)
        }
        dropPendingUpTo(message.lastMutationId)
    }

    private fun replaceBoard(message: ServerMessage.Snapshot) {
        confirmedBoard = message.board
        lastSequenceNumber = message.sequenceNumber
        isBoardLoaded = true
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

    // Cards that other phones are dragging right now are shown where they are, not where they were saved,
    // and on top of the others, like the card the person drags on their own phone.
    private fun showDraggedCards(board: BoardState): BoardState {
        val cards = board.cards.map { card ->
            val drag = dragByCardId[card.id]
            if (drag == null) {
                card
            } else {
                card.copy(x = BoardRules.clampX(drag.x), y = BoardRules.clampY(drag.y), z = Long.MAX_VALUE)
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
            isConnected = isConnected,
            isBoardLoaded = isBoardLoaded,
        )
        mutableConfirmedSnapshot.value = ConfirmedSnapshot(confirmedBoard, lastSequenceNumber)
        mutableStrokesBeingDrawn.value = strokesBeingDrawnByCardId()
    }
}

// The app can have two windows at once, so every open board screen hears every answer; only the screen
// waiting for a card opens it on a lock grant. The buffer has no limit, so no answer is lost while the
// screens are busy, but an answer that comes while no screen is listening is not kept.
private fun <T> eventsForEveryWindow() = MutableSharedFlow<T>(extraBufferCapacity = Int.MAX_VALUE)
