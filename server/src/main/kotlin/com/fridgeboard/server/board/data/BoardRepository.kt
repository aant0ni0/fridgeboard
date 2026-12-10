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

// The database refused the change itself, so saving the same change again would fail the same way (D87).
// It keeps only the error code: the database error may quote the card text, which must not reach the logs.
class ChangeRefusedException(errorCode: String) : Exception("The database refused the change (SQLSTATE $errorCode)")

interface BoardRepository {
    suspend fun loadBoard(houseId: String): SavedBoard

    // Throws ChangeRefusedException when the database refuses the change; other errors may pass on a retry.
    suspend fun save(houseId: String, loggedOperation: LoggedOperation, updatedBoard: BoardState)

    suspend fun loadOperationsAfter(houseId: String, sequenceNumber: Long): List<LoggedOperation>

    // A deleted card is only marked as deleted, so it can be restored with its strokes and items (S4, D59).
    suspend fun loadDeletedCard(houseId: String, cardId: String): Card?
}
