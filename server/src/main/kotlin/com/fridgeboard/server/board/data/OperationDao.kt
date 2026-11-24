package com.fridgeboard.server.board.data

import com.fridgeboard.server.database.OperationTable
import kotlin.uuid.Uuid
import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.greater
import org.jetbrains.exposed.v1.core.max
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.select
import org.jetbrains.exposed.v1.jdbc.selectAll

// Queries on the operation log. They run inside the transaction of PostgresBoardRepository.
object OperationDao {
    fun insertOperation(houseId: Uuid, loggedOperation: LoggedOperation) {
        OperationTable.insert { row ->
            row[OperationTable.houseId] = houseId
            row[OperationTable.sequenceNumber] = loggedOperation.sequenceNumber
            row[OperationTable.clientId] = Uuid.parse(loggedOperation.clientId)
            row[OperationTable.mutationId] = loggedOperation.mutationId
            row[OperationTable.operation] = loggedOperation.operation
        }
    }

    fun loadOperationsAfter(houseId: Uuid, sequenceNumber: Long): List<LoggedOperation> = OperationTable
        .selectAll()
        .where { (OperationTable.houseId eq houseId) and (OperationTable.sequenceNumber greater sequenceNumber) }
        .orderBy(OperationTable.sequenceNumber)
        .map { row -> row.toLoggedOperation() }

    fun loadLastSequenceNumber(houseId: Uuid): Long {
        val highestSequenceNumber = OperationTable.sequenceNumber.max()
        val row = OperationTable
            .select(highestSequenceNumber)
            .where { OperationTable.houseId eq houseId }
            .single()
        return row[highestSequenceNumber] ?: 0
    }

    fun loadLastMutationIdByClient(houseId: Uuid): Map<String, Long> {
        val highestMutationId = OperationTable.mutationId.max()
        val rows = OperationTable
            .select(OperationTable.clientId, highestMutationId)
            .where { OperationTable.houseId eq houseId }
            .groupBy(OperationTable.clientId)
        val lastMutationIdByClient = mutableMapOf<String, Long>()
        for (row in rows) {
            lastMutationIdByClient[row[OperationTable.clientId].toString()] = row[highestMutationId] ?: 0
        }
        return lastMutationIdByClient
    }

    private fun ResultRow.toLoggedOperation(): LoggedOperation = LoggedOperation(
        sequenceNumber = this[OperationTable.sequenceNumber],
        clientId = this[OperationTable.clientId].toString(),
        mutationId = this[OperationTable.mutationId],
        operation = this[OperationTable.operation],
    )
}
