package com.fridgeboard.server.board.data

import com.fridgeboard.shared.board.BoardOperation
import com.fridgeboard.shared.board.BoardState
import com.fridgeboard.shared.board.Card
import kotlinx.coroutines.CompletableDeferred

class FakeBoardRepository : BoardRepository {
    private val savedBoardByHouse = mutableMapOf<String, SavedBoard>()
    private val operationsByHouse = mutableMapOf<String, MutableList<LoggedOperation>>()
    private val deletedCardsByHouse = mutableMapOf<String, MutableMap<String, Card>>()
    var isSaveFailing = false
    var isChangeRefused = false
    var pauseAfterSaving: CompletableDeferred<Unit>? = null
    val pauseLoadingByHouse = mutableMapOf<String, CompletableDeferred<Unit>>()

    override suspend fun loadBoard(houseId: String): SavedBoard {
        pauseLoadingByHouse[houseId]?.await()
        return savedBoardByHouse[houseId] ?: SavedBoard()
    }

    override suspend fun save(houseId: String, loggedOperation: LoggedOperation, updatedBoard: BoardState) {
        if (isSaveFailing) error("Saving failed")
        if (isChangeRefused) throw ChangeRefusedException(errorCode = "22001")

        val savedBoard = savedBoardByHouse[houseId] ?: SavedBoard()
        rememberDeletedCard(houseId, loggedOperation.operation, savedBoard.board)
        val updatedMutationIds = savedBoard.lastMutationIdByClient.toMutableMap()
        updatedMutationIds[loggedOperation.clientId] = loggedOperation.mutationId
        savedBoardByHouse[houseId] = SavedBoard(updatedBoard, loggedOperation.sequenceNumber, updatedMutationIds)

        val houseOperations = operationsByHouse.getOrPut(houseId) { mutableListOf() }
        houseOperations.add(loggedOperation)

        pauseAfterSaving?.await()
    }

    override suspend fun loadOperationsAfter(houseId: String, sequenceNumber: Long): List<LoggedOperation> {
        val houseOperations = operationsByHouse[houseId].orEmpty()
        return houseOperations.filter { loggedOperation -> loggedOperation.sequenceNumber > sequenceNumber }
    }

    override suspend fun loadDeletedCard(houseId: String, cardId: String): Card? =
        deletedCardsByHouse[houseId]?.get(cardId)

    // Like the database, which only marks a deleted card, so it can be restored later.
    private fun rememberDeletedCard(houseId: String, operation: BoardOperation, boardBefore: BoardState) {
        if (operation !is BoardOperation.DeleteCard) return
        val deletedCard = boardBefore.cards.find { card -> card.id == operation.cardId } ?: return
        val deletedCards = deletedCardsByHouse.getOrPut(houseId) { mutableMapOf() }
        deletedCards[deletedCard.id] = deletedCard
    }
}
