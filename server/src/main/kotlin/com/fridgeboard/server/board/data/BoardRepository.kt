package com.fridgeboard.server.board.data

import com.fridgeboard.shared.board.BoardOperation
import com.fridgeboard.shared.board.BoardState
import com.fridgeboard.shared.board.Card

data class LoggedOperation(
    val sequenceNumber: Long,
    val clientId: String,
    val mutationId: Long,
    val operation: BoardOperation,
)

data class SavedBoard(
    val board: BoardState = BoardState(),
    val lastSequenceNumber: Long = 0,
    val lastMutationIdByClient: Map<String, Long> = emptyMap(),
)

interface BoardRepository {
    suspend fun loadBoard(houseId: String): SavedBoard

    suspend fun save(houseId: String, loggedOperation: LoggedOperation, updatedBoard: BoardState)

    suspend fun loadOperationsAfter(houseId: String, sequenceNumber: Long): List<LoggedOperation>

    // A deleted card is only marked as deleted, so it can be restored with its strokes and items (S4, D59).
    suspend fun loadDeletedCard(houseId: String, cardId: String): Card?
}
