package com.fridgeboard.server.board.data

import com.fridgeboard.shared.board.BoardOperation

data class LoggedOperation(
    val sequenceNumber: Long,
    val clientId: String,
    val mutationId: Long,
    val operation: BoardOperation,
)

interface OperationRepository {
    suspend fun append(houseId: String, loggedOperation: LoggedOperation)

    suspend fun loadAll(houseId: String): List<LoggedOperation>

    suspend fun loadAfter(houseId: String, sequenceNumber: Long): List<LoggedOperation>
}
