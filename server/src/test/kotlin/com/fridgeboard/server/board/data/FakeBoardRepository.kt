package com.fridgeboard.server.board.data

import com.fridgeboard.shared.board.BoardState
import kotlinx.coroutines.CompletableDeferred

class FakeBoardRepository : BoardRepository {
    private val savedBoardByHouse = mutableMapOf<String, SavedBoard>()
    private val operationsByHouse = mutableMapOf<String, MutableList<LoggedOperation>>()
    var isSaveFailing = false
    var pauseAfterSaving: CompletableDeferred<Unit>? = null

    override suspend fun loadBoard(houseId: String): SavedBoard = savedBoardByHouse[houseId] ?: SavedBoard()

    override suspend fun save(houseId: String, loggedOperation: LoggedOperation, updatedBoard: BoardState) {
        if (isSaveFailing) error("Saving failed")

        val savedBoard = loadBoard(houseId)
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
}
