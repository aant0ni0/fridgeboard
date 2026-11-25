package com.fridgeboard.server.board.service

import com.fridgeboard.server.board.data.BoardRepository
import com.fridgeboard.server.board.data.LoggedOperation
import com.fridgeboard.server.board.data.SavedBoard
import com.fridgeboard.server.house.data.Member
import com.fridgeboard.shared.board.BoardOperation
import com.fridgeboard.shared.board.BoardRules
import com.fridgeboard.shared.board.RejectionReason
import com.fridgeboard.shared.protocol.ClientMessage
import com.fridgeboard.shared.protocol.HeldLock
import com.fridgeboard.shared.protocol.LockPurpose
import com.fridgeboard.shared.protocol.OnlineMember
import com.fridgeboard.shared.protocol.SequencedOperation
import com.fridgeboard.shared.protocol.ServerMessage
import com.fridgeboard.shared.protocol.SyncTimings
import com.fridgeboard.shared.protocol.requiredLockPurpose
import kotlin.time.TimeMark
import kotlin.time.TimeSource
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.SendChannel
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

private const val MAX_CATCH_UP_OPERATIONS = 500

class HouseRoom private constructor(
    private val houseId: String,
    private val boardRepository: BoardRepository,
    private val timeSource: TimeSource,
    savedBoard: SavedBoard,
) {
    private val mutex = Mutex()
    private var board = savedBoard.board
    private var lastSequenceNumber = savedBoard.lastSequenceNumber
    private val lastMutationIdByClient = savedBoard.lastMutationIdByClient.toMutableMap()
    private class Connection(
        val member: Member,
        val outbox: SendChannel<ServerMessage>,
        val disconnect: () -> Unit,
    )

    private data class CardLock(
        val clientId: String,
        val holderMemberId: String,
        val holderName: String,
        val purpose: LockPurpose,
        val expiresAt: TimeMark,
    ) {
        fun isExpired(): Boolean = expiresAt.hasPassedNow()
    }

    private val connectionByClient = mutableMapOf<String, Connection>()
    private val lockByCardId = mutableMapOf<String, CardLock>()

    suspend fun join(
        clientId: String,
        member: Member,
        lastKnownSequenceNumber: Long,
        outbox: SendChannel<ServerMessage>,
        disconnect: () -> Unit,
    ) {
        mutex.withLock {
            // Loaded before anything changes, so a failed load leaves the room as it was.
            val missedOperations = missedOperationsAfter(lastKnownSequenceNumber)
            disconnectClient(clientId)
            connectionByClient[clientId] = Connection(member, outbox, disconnect)
            sendTo(clientId, catchUpMessageFor(clientId, missedOperations))
            sendToEveryoneExcept(clientId, ServerMessage.Presence(onlineMembers()))
        }
    }

    suspend fun receive(clientId: String, mutation: ClientMessage.Mutation) {
        mutex.withLock {
            if (clientId !in connectionByClient) return

            val lastMutationId = lastMutationIdByClient[clientId] ?: 0
            if (mutation.mutationId <= lastMutationId) return

            val rejectionReason =
                BoardRules.validate(board, mutation.operation) ?: lockRejectionReason(clientId, mutation)
            if (rejectionReason != null) {
                lastMutationIdByClient[clientId] = mutation.mutationId
                sendTo(clientId, ServerMessage.MutationRejected(mutation.mutationId, rejectionReason))
                return
            }

            val loggedOperation = LoggedOperation(
                sequenceNumber = lastSequenceNumber + 1,
                clientId = clientId,
                mutationId = mutation.mutationId,
                operation = mutation.operation,
            )
            val updatedBoard = BoardRules.applyOperation(board, mutation.operation, loggedOperation.sequenceNumber)
            // Once saving starts, it must finish even if this phone disconnects meanwhile.
            // Otherwise the database would have a change that this room does not remember.
            withContext(NonCancellable) {
                // Saved before anyone is told, so no phone ever sees a change that could be lost.
                boardRepository.save(houseId, loggedOperation, updatedBoard)
                board = updatedBoard
                lastSequenceNumber = loggedOperation.sequenceNumber
                lastMutationIdByClient[clientId] = mutation.mutationId
                sendToEveryone(
                    ServerMessage.OperationAccepted(
                        sequenceNumber = loggedOperation.sequenceNumber,
                        clientId = clientId,
                        mutationId = mutation.mutationId,
                        operation = mutation.operation,
                    ),
                )
            }
        }
    }

    suspend fun acquireLock(clientId: String, member: Member, request: ClientMessage.AcquireLock) {
        mutex.withLock {
            if (clientId !in connectionByClient) return

            val isCardOnBoard = board.cards.any { card -> card.id == request.cardId }
            if (!isCardOnBoard) return

            val lockOfSomeoneElse = lockHeldBySomeoneElse(clientId, request.cardId)
            if (lockOfSomeoneElse != null) {
                sendTo(clientId, ServerMessage.LockDenied(request.cardId, lockOfSomeoneElse.holderName))
                return
            }

            lockByCardId[request.cardId] = CardLock(
                clientId = clientId,
                holderMemberId = member.id,
                holderName = member.displayName,
                purpose = request.purpose,
                expiresAt = newExpiryTime(),
            )
            sendTo(clientId, ServerMessage.LockGranted(request.cardId, SyncTimings.LOCK_LIFETIME.inWholeMilliseconds))
            sendToEveryone(ServerMessage.LockChanged(request.cardId, member.id))
        }
    }

    suspend fun renewLock(clientId: String, cardId: String) {
        mutex.withLock {
            val lock = lockByCardId[cardId]
            val holdsLock = lock != null && lock.clientId == clientId && !lock.isExpired()
            if (!holdsLock) {
                // The phone still edits a card whose lock it lost, for example after a long pause, so it is told to stop.
                val holderName = lockHeldBySomeoneElse(clientId, cardId)?.holderName
                sendTo(clientId, ServerMessage.LockDenied(cardId, holderName))
                return
            }

            lockByCardId[cardId] = lock.copy(expiresAt = newExpiryTime())
        }
    }

    suspend fun releaseLock(clientId: String, cardId: String) {
        mutex.withLock {
            val lock = lockByCardId[cardId] ?: return
            if (lock.clientId != clientId) return

            removeLock(cardId)
        }
    }

    suspend fun forwardDrag(clientId: String, drag: ClientMessage.DragCard) {
        mutex.withLock {
            if (!holdsLock(clientId, drag.cardId, LockPurpose.MOVE)) return

            val lock = lockByCardId.getValue(drag.cardId)
            val cardDragged = ServerMessage.CardDragged(lock.holderMemberId, drag.cardId, drag.x, drag.y)
            sendToEveryoneExcept(clientId, cardDragged)
        }
    }

    // A stroke being drawn is only shown to the others, never stored. Like a saved stroke it needs no lock.
    suspend fun forwardStrokeProgress(clientId: String, member: Member, progress: ClientMessage.StrokeProgress) {
        mutex.withLock {
            // A stroke the server would refuse when it is finished is not shown to the others either.
            val strokeSoFar = BoardOperation.AddStroke(
                cardId = progress.cardId,
                strokeId = progress.strokeId,
                points = progress.points,
                color = progress.color,
                width = progress.width,
            )
            if (BoardRules.validate(board, strokeSoFar) != null) return

            val strokeBeingDrawn = ServerMessage.StrokeBeingDrawn(
                memberId = member.id,
                cardId = progress.cardId,
                strokeId = progress.strokeId,
                points = progress.points,
                color = progress.color,
                width = progress.width,
            )
            sendToEveryoneExcept(clientId, strokeBeingDrawn)
        }
    }

    suspend fun removeExpiredLocks() {
        mutex.withLock {
            removeLocksWhere { lock -> lock.isExpired() }
        }
    }

    suspend fun leave(clientId: String, outbox: SendChannel<ServerMessage>) {
        mutex.withLock {
            val connection = connectionByClient[clientId] ?: return
            if (connection.outbox !== outbox) return
            disconnectClient(clientId)
        }
    }

    suspend fun hasConnections(): Boolean {
        mutex.withLock {
            return connectionByClient.isNotEmpty()
        }
    }

    // Null when the phone should get the whole board instead of the missed changes.
    private suspend fun missedOperationsAfter(lastKnownSequenceNumber: Long): List<SequencedOperation>? {
        val missedCount = lastSequenceNumber - lastKnownSequenceNumber
        val isNewPhone = lastKnownSequenceNumber == 0L
        val isAheadOfServer = missedCount < 0
        if (isNewPhone || isAheadOfServer || missedCount > MAX_CATCH_UP_OPERATIONS) return null

        val missedOperations = boardRepository.loadOperationsAfter(houseId, lastKnownSequenceNumber)
        return missedOperations.map { loggedOperation ->
            SequencedOperation(loggedOperation.sequenceNumber, loggedOperation.operation)
        }
    }

    private fun catchUpMessageFor(clientId: String, missedOperations: List<SequencedOperation>?): ServerMessage {
        val lastMutationId = lastMutationIdByClient[clientId] ?: 0
        val presence = onlineMembers()
        val locks = heldLocks()
        if (missedOperations == null) {
            return ServerMessage.Snapshot(lastSequenceNumber, board, lastMutationId, presence, locks)
        }
        return ServerMessage.CatchUp(missedOperations, lastMutationId, presence, locks)
    }

    private fun onlineMembers(): List<OnlineMember> {
        val members = connectionByClient.values.map { connection ->
            OnlineMember(connection.member.id, connection.member.displayName)
        }
        return members.distinct()
    }

    private fun heldLocks(): List<HeldLock> {
        val validLocks = lockByCardId.filterValues { lock -> !lock.isExpired() }
        return validLocks.map { (cardId, lock) -> HeldLock(cardId, lock.holderMemberId) }
    }

    // Deleting needs no lock of its own, but a card someone else is using cannot be deleted (S4).
    private fun lockRejectionReason(clientId: String, mutation: ClientMessage.Mutation): RejectionReason? {
        val cardId = mutation.operation.cardId
        if (mutation.operation is BoardOperation.DeleteCard) return rejectIfHeldBySomeoneElse(clientId, cardId)

        val requiredPurpose = mutation.operation.requiredLockPurpose() ?: return null
        return rejectUnlessHeld(clientId, cardId, requiredPurpose)
    }

    private fun rejectUnlessHeld(clientId: String, cardId: String, purpose: LockPurpose): RejectionReason? {
        if (holdsLock(clientId, cardId, purpose)) return null
        return RejectionReason.LOCKED
    }

    private fun rejectIfHeldBySomeoneElse(clientId: String, cardId: String): RejectionReason? {
        if (lockHeldBySomeoneElse(clientId, cardId) == null) return null
        return RejectionReason.LOCKED
    }

    private fun lockHeldBySomeoneElse(clientId: String, cardId: String): CardLock? {
        val lock = lockByCardId[cardId] ?: return null
        if (lock.clientId == clientId || lock.isExpired()) return null
        return lock
    }

    private fun holdsLock(clientId: String, cardId: String, purpose: LockPurpose): Boolean {
        val lock = lockByCardId[cardId] ?: return false
        return lock.clientId == clientId && lock.purpose == purpose && !lock.isExpired()
    }

    private fun newExpiryTime(): TimeMark = timeSource.markNow() + SyncTimings.LOCK_LIFETIME

    private fun removeLock(cardId: String) {
        lockByCardId.remove(cardId) ?: return
        sendToEveryone(ServerMessage.LockChanged(cardId, holderMemberId = null))
    }

    private fun removeLocksWhere(condition: (CardLock) -> Boolean) {
        val cardIds = lockByCardId.filterValues(condition).keys
        for (cardId in cardIds) {
            removeLock(cardId)
        }
    }

    private fun sendToEveryone(message: ServerMessage) {
        for (clientId in connectionByClient.keys.toList()) {
            sendTo(clientId, message)
        }
    }

    private fun sendToEveryoneExcept(excludedClientId: String, message: ServerMessage) {
        for (clientId in connectionByClient.keys.toList()) {
            if (clientId != excludedClientId) {
                sendTo(clientId, message)
            }
        }
    }

    private fun sendTo(clientId: String, message: ServerMessage) {
        val connection = connectionByClient[clientId] ?: return
        val isQueued = connection.outbox.trySend(message).isSuccess
        if (!isQueued) {
            disconnectClient(clientId)
        }
    }

    private fun disconnectClient(clientId: String) {
        val connection = connectionByClient.remove(clientId) ?: return
        connection.outbox.close()
        connection.disconnect()
        removeLocksWhere { lock -> lock.clientId == clientId }
        sendToEveryone(ServerMessage.Presence(onlineMembers()))
    }

    companion object {
        suspend fun load(
            houseId: String,
            boardRepository: BoardRepository,
            timeSource: TimeSource = TimeSource.Monotonic,
        ): HouseRoom {
            val savedBoard = boardRepository.loadBoard(houseId)
            return HouseRoom(houseId, boardRepository, timeSource, savedBoard)
        }
    }
}
