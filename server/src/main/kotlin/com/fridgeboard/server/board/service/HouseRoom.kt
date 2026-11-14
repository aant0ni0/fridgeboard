package com.fridgeboard.server.board.service

import com.fridgeboard.server.board.data.LoggedOperation
import com.fridgeboard.server.board.data.OperationRepository
import com.fridgeboard.shared.board.BoardRules
import com.fridgeboard.shared.board.BoardState
import com.fridgeboard.shared.protocol.ClientMessage
import com.fridgeboard.shared.protocol.SequencedOperation
import com.fridgeboard.shared.protocol.ServerMessage
import kotlinx.coroutines.channels.SendChannel
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

private const val MAX_CATCH_UP_OPERATIONS = 500

class HouseRoom private constructor(
    private val houseId: String,
    private val operationRepository: OperationRepository,
) {
    private val mutex = Mutex()
    private var board = BoardState()
    private var lastSequenceNumber = 0L
    private val lastMutationIdByClient = mutableMapOf<String, Long>()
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
            // Saved before anyone is told, so no phone ever sees a change that could be lost.
            operationRepository.append(houseId, loggedOperation)
            remember(loggedOperation)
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

    suspend fun leave(clientId: String, outbox: SendChannel<ServerMessage>) {
        mutex.withLock {
            val connection = connectionByClient[clientId] ?: return
            if (connection.outbox !== outbox) return
            disconnectClient(clientId)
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

        val missedOperations = operationRepository.loadAfter(houseId, lastKnownSequenceNumber)
        val missedSequencedOperations = missedOperations.map { loggedOperation ->
            SequencedOperation(loggedOperation.sequenceNumber, loggedOperation.operation)
        }
        return ServerMessage.CatchUp(missedSequencedOperations, lastMutationId)
    }

    private fun remember(loggedOperation: LoggedOperation) {
        board = BoardRules.applyOperation(board, loggedOperation.operation, loggedOperation.sequenceNumber)
        lastSequenceNumber = loggedOperation.sequenceNumber
        lastMutationIdByClient[loggedOperation.clientId] = loggedOperation.mutationId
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
        suspend fun load(houseId: String, operationRepository: OperationRepository): HouseRoom {
            val room = HouseRoom(houseId, operationRepository)
            for (loggedOperation in operationRepository.loadAll(houseId)) {
                room.remember(loggedOperation)
            }
            return room
        }
    }
}
