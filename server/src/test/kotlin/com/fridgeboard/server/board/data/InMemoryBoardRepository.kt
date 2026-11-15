package com.fridgeboard.server.board.data

import com.fridgeboard.shared.board.BoardRules

class InMemoryBoardRepository : BoardRepository {
    private val savedBoardByHouse = mutableMapOf<String, SavedBoard>()
    private val operationsByHouse = mutableMapOf<String, MutableList<LoggedOperation>>()

    override suspend fun loadBoard(houseId: String): SavedBoard = savedBoardByHouse[houseId] ?: SavedBoard()

    override suspend fun save(houseId: String, loggedOperation: LoggedOperation) {
        val savedBoard = loadBoard(houseId)
        val updatedBoard = BoardRules.applyOperation(
            savedBoard.board,
            loggedOperation.operation,
            loggedOperation.sequenceNumber,
        )
        val updatedMutationIds = savedBoard.lastMutationIdByClient.toMutableMap()
        updatedMutationIds[loggedOperation.clientId] = loggedOperation.mutationId
        savedBoardByHouse[houseId] = SavedBoard(updatedBoard, loggedOperation.sequenceNumber, updatedMutationIds)

        val houseOperations = operationsByHouse.getOrPut(houseId) { mutableListOf() }
        houseOperations.add(loggedOperation)
    }

    override suspend fun loadOperationsAfter(houseId: String, sequenceNumber: Long): List<LoggedOperation> {
        val houseOperations = operationsByHouse[houseId].orEmpty()
        return houseOperations.filter { loggedOperation -> loggedOperation.sequenceNumber > sequenceNumber }
    }
}
