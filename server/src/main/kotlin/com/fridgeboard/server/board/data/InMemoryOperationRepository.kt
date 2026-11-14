package com.fridgeboard.server.board.data

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class InMemoryOperationRepository : OperationRepository {
    private val mutex = Mutex()
    private val operationsByHouse = mutableMapOf<String, MutableList<LoggedOperation>>()

    override suspend fun append(houseId: String, loggedOperation: LoggedOperation) {
        mutex.withLock {
            val houseOperations = operationsByHouse.getOrPut(houseId) { mutableListOf() }
            houseOperations.add(loggedOperation)
        }
    }

    override suspend fun loadAll(houseId: String): List<LoggedOperation> = mutex.withLock {
        operationsByHouse[houseId].orEmpty().toList()
    }

    override suspend fun loadAfter(houseId: String, sequenceNumber: Long): List<LoggedOperation> = mutex.withLock {
        val houseOperations = operationsByHouse[houseId].orEmpty()
        houseOperations.filter { loggedOperation -> loggedOperation.sequenceNumber > sequenceNumber }
    }
}
