package com.fridgeboard.server.board.service

import com.fridgeboard.server.board.data.BoardRepository
import com.fridgeboard.server.board.data.ChangeRefusedException
import com.fridgeboard.server.board.data.LoggedOperation
import com.fridgeboard.server.board.data.SavedBoard
import com.fridgeboard.server.house.data.Member
import com.fridgeboard.shared.board.BoardOperation
import com.fridgeboard.shared.board.BoardRules
import com.fridgeboard.shared.board.BoardState
import com.fridgeboard.shared.board.CardType
import com.fridgeboard.shared.board.RejectionReason
import com.fridgeboard.shared.protocol.ClientMessage
import com.fridgeboard.shared.protocol.LockPurpose
import com.fridgeboard.shared.protocol.OnlineMember
import com.fridgeboard.shared.protocol.SequencedOperation
import com.fridgeboard.shared.protocol.ServerMessage
import com.fridgeboard.shared.protocol.SyncTimings
import kotlin.time.TimeSource
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.SendChannel
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.slf4j.LoggerFactory

private const val MAX_CATCH_UP_OPERATIONS = 500

private val logger = LoggerFactory.getLogger(HouseRoom::class.java)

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

    private val connectionByClient = mutableMapOf<String, Connection>()
    private val cardLocks = CardLocks(timeSource)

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
                ?: textChangedMeanwhileReason(mutation)
                ?: lockRejectionReason(clientId, operation)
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
                saveAndAnnounce(loggedOperation, updatedBoard)
            }
        }
    }

    // Saved before anyone is told, so no phone ever sees a change that could be lost.
    private suspend fun saveAndAnnounce(loggedOperation: LoggedOperation, updatedBoard: BoardState) {
        val clientId = loggedOperation.clientId
        val mutationId = loggedOperation.mutationId
        try {
            boardRepository.save(houseId, loggedOperation, updatedBoard)
        } catch (exception: ChangeRefusedException) {
            // Refused instead of dropping the connection, so the phone does not send it again forever.
            logger.error("House $houseId refused change $mutationId from $clientId: ${exception.message}")
            lastMutationIdByClient[clientId] = mutationId
            sendTo(clientId, ServerMessage.MutationRejected(mutationId, RejectionReason.INVALID))
            return
        }

        board = updatedBoard
        lastSequenceNumber = loggedOperation.sequenceNumber
        lastMutationIdByClient[clientId] = mutationId
        sendToEveryone(
            ServerMessage.OperationAccepted(
                sequenceNumber = loggedOperation.sequenceNumber,
                clientId = clientId,
                mutationId = mutationId,
                operation = loggedOperation.operation,
            ),
        )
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

    // Someone else changed the text after this phone saw it, for example while the phone was offline (D83).
    private fun textChangedMeanwhileReason(mutation: ClientMessage.Mutation): RejectionReason? {
        val expectedText = mutation.expectedText ?: return null
        val card = board.cards.find { boardCard -> boardCard.id == mutation.operation.cardId } ?: return null
        if (card.text == expectedText) return null
        return RejectionReason.TEXT_CHANGED
    }

    private fun lockRejectionReason(clientId: String, operation: BoardOperation): RejectionReason? {
        if (cardLocks.blocks(clientId, operation)) return RejectionReason.LOCKED
        return null
    }

    suspend fun acquireLock(clientId: String, member: Member, request: ClientMessage.AcquireLock) {
        mutex.withLock {
            grantLock(clientId, member, request.cardId, request.purpose)
        }
    }

    suspend fun renewLock(clientId: String, member: Member, request: ClientMessage.RenewLock) {
        mutex.withLock {
            val ownLock = cardLocks.ownLockOn(clientId, request.cardId)
            if (ownLock == null) {
                // The lock expired, for example during a pause in the network. Only a shared lock of a drawing
                // or a list is given back, because the others change them at the same time anyway; text may have
                // been changed by someone else and would be overwritten (D48).
                val isCardOnBoard = board.cards.any { card -> card.id == request.cardId }
                val canGetItBack = request.purpose.isShared && isCardOnBoard
                if (!canGetItBack) {
                    val holderName = cardLocks.lockHeldBySomeoneElse(clientId, request.cardId)?.holderName
                    sendTo(clientId, ServerMessage.LockDenied(request.cardId, holderName))
                    return
                }
                grantLock(clientId, member, request.cardId, request.purpose)
                return
            }

            cardLocks.renew(ownLock)
        }
    }

    suspend fun releaseLock(clientId: String, cardId: String) {
        mutex.withLock {
            val changedCardIds = cardLocks.release(clientId, cardId)
            announceHolders(changedCardIds)
        }
    }

    suspend fun forwardDrag(clientId: String, drag: ClientMessage.DragCard) {
        mutex.withLock {
            val ownLock = cardLocks.ownLockOn(clientId, drag.cardId) ?: return
            if (ownLock.purpose != LockPurpose.MOVE) return

            val cardDragged = ServerMessage.CardDragged(ownLock.holderMemberId, drag.cardId, drag.x, drag.y)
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
            val changedCardIds = cardLocks.removeExpired()
            announceHolders(changedCardIds)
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
        val locks = cardLocks.heldLocks()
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

    private fun grantLock(clientId: String, member: Member, cardId: String, purpose: LockPurpose) {
        if (clientId !in connectionByClient) return

        val card = board.cards.find { boardCard -> boardCard.id == cardId } ?: return
        // Only drawings and lists may be shared, so a text card can never be held by several phones (D48).
        if (purpose == LockPurpose.DRAW && card.type != CardType.DRAWING) return
        if (purpose == LockPurpose.EDIT_LIST && card.type != CardType.LIST) return

        val blockingLock = cardLocks.lockBlocking(clientId, cardId, purpose)
        if (blockingLock != null) {
            sendTo(clientId, ServerMessage.LockDenied(cardId, blockingLock.holderName))
            return
        }

        cardLocks.take(clientId, member, cardId, purpose)
        sendTo(clientId, ServerMessage.LockGranted(cardId, SyncTimings.LOCK_LIFETIME.inWholeMilliseconds))
        announceHolders(listOf(cardId))
    }

    private fun announceHolders(cardIds: List<String>) {
        for (cardId in cardIds) {
            sendToEveryone(ServerMessage.LockChanged(cardId, cardLocks.holderMemberIdsOn(cardId)))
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
        val changedCardIds = cardLocks.releaseAllOf(clientId)
        announceHolders(changedCardIds)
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
