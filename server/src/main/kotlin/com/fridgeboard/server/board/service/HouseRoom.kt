package com.fridgeboard.server.board.service

import com.fridgeboard.server.board.data.BoardRepository
import com.fridgeboard.server.board.data.LoggedOperation
import com.fridgeboard.server.board.data.SavedBoard
import com.fridgeboard.shared.board.BoardRules
import com.fridgeboard.shared.protocol.ClientMessage
import com.fridgeboard.shared.protocol.SequencedOperation
import com.fridgeboard.shared.protocol.ServerMessage
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.SendChannel
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

private const val MAX_CATCH_UP_OPERATIONS = 500

class HouseRoom private constructor(
    private val houseId: String,
    private val boardRepository: BoardRepository,
    savedBoard: SavedBoard,
) {
    private val mutex = Mutex()
    private var board = savedBoard.board
    private var lastSequenceNumber = savedBoard.lastSequenceNumber
    private val lastMutationIdByClient = savedBoard.lastMutationIdByClient.toMutableMap()
    private class Connection(val outbox: SendChannel<ServerMessage>, val disconnect: () -> Unit)

    private val connectionByClient = mutableMapOf<String, Connection>()

    suspend fun join(
        clientId: String,
        lastKnownSequenceNumber: Long,
        outbox: SendChannel<ServerMessage>,
        disconnect: () -> Unit,
    ) {
        mutex.withLock {
            val catchUpMessage = catchUpMessageFor(clientId, lastKnownSequenceNumber)
            disconnectClient(clientId)
            connectionByClient[clientId] = Connection(outbox, disconnect)
            sendTo(clientId, catchUpMessage)
        }
    }

    suspend fun receive(clientId: String, mutation: ClientMessage.Mutation) {
        mutex.withLock {
            if (clientId !in connectionByClient) return

            val lastMutationId = lastMutationIdByClient[clientId] ?: 0
            if (mutation.mutationId <= lastMutationId) return

            val rejectionReason = BoardRules.validate(board, mutation.operation)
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

    private suspend fun catchUpMessageFor(clientId: String, lastKnownSequenceNumber: Long): ServerMessage {
        val lastMutationId = lastMutationIdByClient[clientId] ?: 0
        val missedCount = lastSequenceNumber - lastKnownSequenceNumber
        val isNewPhone = lastKnownSequenceNumber == 0L
        val isAheadOfServer = missedCount < 0
        if (isNewPhone || isAheadOfServer || missedCount > MAX_CATCH_UP_OPERATIONS) {
            return ServerMessage.Snapshot(lastSequenceNumber, board, lastMutationId)
        }

        val missedOperations = boardRepository.loadOperationsAfter(houseId, lastKnownSequenceNumber)
        val missedSequencedOperations = missedOperations.map { loggedOperation ->
            SequencedOperation(loggedOperation.sequenceNumber, loggedOperation.operation)
        }
        return ServerMessage.CatchUp(missedSequencedOperations, lastMutationId)
    }

    private fun sendToEveryone(message: ServerMessage) {
        for (clientId in connectionByClient.keys.toList()) {
            sendTo(clientId, message)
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
    }

    companion object {
        suspend fun load(houseId: String, boardRepository: BoardRepository): HouseRoom {
            val savedBoard = boardRepository.loadBoard(houseId)
            return HouseRoom(houseId, boardRepository, savedBoard)
        }
    }
}
