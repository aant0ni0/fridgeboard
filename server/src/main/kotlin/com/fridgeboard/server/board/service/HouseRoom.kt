package com.fridgeboard.server.board.service

import com.fridgeboard.server.board.data.BoardRepository
import com.fridgeboard.server.board.data.LoggedOperation
import com.fridgeboard.server.board.data.SavedBoard
import com.fridgeboard.server.house.data.Member
import com.fridgeboard.shared.board.BoardOperation
import com.fridgeboard.shared.board.BoardRules
import com.fridgeboard.shared.board.CardType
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
        val cardId: String,
        val clientId: String,
        val holderMemberId: String,
        val holderName: String,
        val purpose: LockPurpose,
        val expiresAt: TimeMark,
    ) {
        fun isExpired(): Boolean = expiresAt.hasPassedNow()
    }

    private val connectionByClient = mutableMapOf<String, Connection>()

    // A text card or a moved card has at most one lock; a drawing card may have one per phone drawing on it (D48).
    private val locks = mutableListOf<CardLock>()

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

            val operation = withDeletedCardFilledIn(mutation.operation)
            val rejectionReason = missingRestoredCardReason(operation)
                ?: BoardRules.validate(board, operation)
                ?: lockRejectionReason(clientId, mutation)
            if (rejectionReason != null) {
                lastMutationIdByClient[clientId] = mutation.mutationId
                sendTo(clientId, ServerMessage.MutationRejected(mutation.mutationId, rejectionReason))
                return
            }

            val loggedOperation = LoggedOperation(
                sequenceNumber = lastSequenceNumber + 1,
                clientId = clientId,
                mutationId = mutation.mutationId,
                operation = operation,
            )
            val updatedBoard = BoardRules.applyOperation(board, operation, loggedOperation.sequenceNumber)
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
                        operation = operation,
                    ),
                )
            }
        }
    }

    // A restore names only the card; the card itself always comes from the database, never from the phone,
    // so a phone cannot slip in content that breaks the limits (D59).
    private suspend fun withDeletedCardFilledIn(operation: BoardOperation): BoardOperation {
        if (operation !is BoardOperation.RestoreCard) return operation
        val deletedCard = boardRepository.loadDeletedCard(houseId, operation.cardId)
        return operation.copy(card = deletedCard)
    }

    private fun missingRestoredCardReason(operation: BoardOperation): RejectionReason? {
        if (operation !is BoardOperation.RestoreCard) return null
        if (operation.card == null) return RejectionReason.NOT_FOUND
        return null
    }

    suspend fun acquireLock(clientId: String, member: Member, request: ClientMessage.AcquireLock) {
        mutex.withLock {
            grantLock(clientId, member, request.cardId, request.purpose)
        }
    }

    suspend fun renewLock(clientId: String, member: Member, request: ClientMessage.RenewLock) {
        mutex.withLock {
            val ownLock = validLocksOn(request.cardId).find { lock -> lock.clientId == clientId }
            if (ownLock == null) {
                // The lock expired, for example during a pause in the network. Only a shared lock of a drawing
                // or a list is given back, because the others change them at the same time anyway; text may have
                // been changed by someone else and would be overwritten (D48).
                val isCardOnBoard = board.cards.any { card -> card.id == request.cardId }
                val canGetItBack = request.purpose.isShared && isCardOnBoard
                if (!canGetItBack) {
                    val holderName = lockHeldBySomeoneElse(clientId, request.cardId)?.holderName
                    sendTo(clientId, ServerMessage.LockDenied(request.cardId, holderName))
                    return
                }
                grantLock(clientId, member, request.cardId, request.purpose)
                return
            }

            locks.remove(ownLock)
            locks.add(ownLock.copy(expiresAt = newExpiryTime()))
        }
    }

    suspend fun releaseLock(clientId: String, cardId: String) {
        mutex.withLock {
            removeLocksWhere { lock -> lock.clientId == clientId && lock.cardId == cardId }
        }
    }

    suspend fun forwardDrag(clientId: String, drag: ClientMessage.DragCard) {
        mutex.withLock {
            val moveLock = validLocksOn(drag.cardId).find { lock ->
                lock.clientId == clientId && lock.purpose == LockPurpose.MOVE
            } ?: return

            val cardDragged = ServerMessage.CardDragged(moveLock.holderMemberId, drag.cardId, drag.x, drag.y)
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
        val validLocks = locks.filterNot { lock -> lock.isExpired() }
        val lockedCardIds = validLocks.map { lock -> lock.cardId }.distinct()
        return lockedCardIds.map { cardId -> HeldLock(cardId, holderMemberIdsOn(cardId)) }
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

    private fun grantLock(clientId: String, member: Member, cardId: String, purpose: LockPurpose) {
        if (clientId !in connectionByClient) return

        val card = board.cards.find { boardCard -> boardCard.id == cardId } ?: return
        // Only drawings and lists may be shared, so a text card can never be held by several phones (D48).
        if (purpose == LockPurpose.DRAW && card.type != CardType.DRAWING) return
        if (purpose == LockPurpose.EDIT_LIST && card.type != CardType.LIST) return

        val blockingLock = lockBlocking(clientId, cardId, purpose)
        if (blockingLock != null) {
            sendTo(clientId, ServerMessage.LockDenied(cardId, blockingLock.holderName))
            return
        }

        locks.removeAll { lock -> lock.clientId == clientId && lock.cardId == cardId }
        val newLock = CardLock(
            cardId = cardId,
            clientId = clientId,
            holderMemberId = member.id,
            holderName = member.displayName,
            purpose = purpose,
            expiresAt = newExpiryTime(),
        )
        locks.add(newLock)
        sendTo(clientId, ServerMessage.LockGranted(cardId, SyncTimings.LOCK_LIFETIME.inWholeMilliseconds))
        announceHolders(cardId)
    }

    // A shared lock shares the card only with locks of the same purpose; any other lock needs the card to itself.
    private fun lockBlocking(clientId: String, cardId: String, purpose: LockPurpose): CardLock? {
        val locksOfOthers = validLocksOn(cardId).filter { lock -> lock.clientId != clientId }
        if (purpose.isShared) {
            return locksOfOthers.find { lock -> lock.purpose != purpose }
        }
        return locksOfOthers.firstOrNull()
    }

    private fun lockHeldBySomeoneElse(clientId: String, cardId: String): CardLock? =
        validLocksOn(cardId).find { lock -> lock.clientId != clientId }

    private fun holdsLock(clientId: String, cardId: String, purpose: LockPurpose): Boolean =
        validLocksOn(cardId).any { lock -> lock.clientId == clientId && lock.purpose == purpose }

    private fun validLocksOn(cardId: String): List<CardLock> =
        locks.filter { lock -> lock.cardId == cardId && !lock.isExpired() }

    private fun holderMemberIdsOn(cardId: String): List<String> =
        validLocksOn(cardId).map { lock -> lock.holderMemberId }.distinct()

    private fun newExpiryTime(): TimeMark = timeSource.markNow() + SyncTimings.LOCK_LIFETIME

    private fun announceHolders(cardId: String) {
        sendToEveryone(ServerMessage.LockChanged(cardId, holderMemberIdsOn(cardId)))
    }

    private fun removeLocksWhere(condition: (CardLock) -> Boolean) {
        val removedLocks = locks.filter(condition)
        locks.removeAll(removedLocks)
        val changedCardIds = removedLocks.map { lock -> lock.cardId }.distinct()
        for (cardId in changedCardIds) {
            announceHolders(cardId)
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
