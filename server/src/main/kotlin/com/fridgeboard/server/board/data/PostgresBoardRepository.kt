package com.fridgeboard.server.board.data

import com.fridgeboard.server.database.BoardTable
import com.fridgeboard.server.database.CardTable
import com.fridgeboard.server.database.OperationTable
import com.fridgeboard.shared.board.BoardState
import com.fridgeboard.shared.board.Card
import kotlin.uuid.Uuid
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.greater
import org.jetbrains.exposed.v1.core.max
import org.jetbrains.exposed.v1.jdbc.Database
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.select
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.transactions.suspendTransaction
import org.jetbrains.exposed.v1.jdbc.update
import org.jetbrains.exposed.v1.jdbc.upsert

class PostgresBoardRepository(private val database: Database) : BoardRepository {
    override suspend fun loadBoard(houseId: String): SavedBoard {
        val houseUuid = Uuid.parse(houseId)
        return inTransaction {
            val cards = loadCards(houseUuid)
            val lastSequenceNumber = loadLastSequenceNumber(houseUuid)
            val lastMutationIdByClient = loadLastMutationIdByClient(houseUuid)
            SavedBoard(BoardState(cards), lastSequenceNumber, lastMutationIdByClient)
        }
    }

    override suspend fun save(houseId: String, loggedOperation: LoggedOperation, updatedBoard: BoardState) {
        val houseUuid = Uuid.parse(houseId)
        inTransaction {
            insertOperation(houseUuid, loggedOperation)
            saveChangedCard(houseUuid, loggedOperation.operation.cardId, updatedBoard)
        }
    }

    override suspend fun loadOperationsAfter(houseId: String, sequenceNumber: Long): List<LoggedOperation> {
        val houseUuid = Uuid.parse(houseId)
        return inTransaction {
            selectOperationsAfter(houseUuid, sequenceNumber)
        }
    }

    private suspend fun <T> inTransaction(statements: () -> T): T = withContext(Dispatchers.IO) {
        suspendTransaction(database) { statements() }
    }

    private fun selectOperationsAfter(houseUuid: Uuid, sequenceNumber: Long): List<LoggedOperation> = OperationTable
        .selectAll()
        .where { (OperationTable.houseId eq houseUuid) and (OperationTable.sequenceNumber greater sequenceNumber) }
        .orderBy(OperationTable.sequenceNumber)
        .map { row -> row.toLoggedOperation() }

    private fun loadCards(houseUuid: Uuid): List<Card> {
        val boardId = findBoardId(houseUuid) ?: return emptyList()
        return CardTable
            .selectAll()
            .where { (CardTable.boardId eq boardId) and (CardTable.deleted eq false) }
            .orderBy(CardTable.z)
            .map { row -> row.toCard() }
    }

    private fun loadLastSequenceNumber(houseUuid: Uuid): Long {
        val highestSequenceNumber = OperationTable.sequenceNumber.max()
        val row = OperationTable
            .select(highestSequenceNumber)
            .where { OperationTable.houseId eq houseUuid }
            .single()
        return row[highestSequenceNumber] ?: 0
    }

    private fun loadLastMutationIdByClient(houseUuid: Uuid): Map<String, Long> {
        val highestMutationId = OperationTable.mutationId.max()
        val rows = OperationTable
            .select(OperationTable.clientId, highestMutationId)
            .where { OperationTable.houseId eq houseUuid }
            .groupBy(OperationTable.clientId)
        val lastMutationIdByClient = mutableMapOf<String, Long>()
        for (row in rows) {
            lastMutationIdByClient[row[OperationTable.clientId].toString()] = row[highestMutationId] ?: 0
        }
        return lastMutationIdByClient
    }

    private fun insertOperation(houseUuid: Uuid, loggedOperation: LoggedOperation) {
        OperationTable.insert { row ->
            row[OperationTable.houseId] = houseUuid
            row[OperationTable.sequenceNumber] = loggedOperation.sequenceNumber
            row[OperationTable.clientId] = Uuid.parse(loggedOperation.clientId)
            row[OperationTable.mutationId] = loggedOperation.mutationId
            row[OperationTable.operation] = loggedOperation.operation
        }
    }

    private fun saveChangedCard(houseUuid: Uuid, cardId: String, updatedBoard: BoardState) {
        val boardId = findBoardId(houseUuid) ?: error("House $houseUuid has no board")
        val changedCard = updatedBoard.cards.find { card -> card.id == cardId }
        if (changedCard == null) {
            markCardDeleted(boardId, cardId)
            return
        }

        upsertCard(boardId, changedCard)
    }

    private fun upsertCard(boardId: Uuid, card: Card) {
        CardTable.upsert { row ->
            row[CardTable.id] = Uuid.parse(card.id)
            row[CardTable.boardId] = boardId
            row[CardTable.type] = card.type
            row[CardTable.x] = card.x
            row[CardTable.y] = card.y
            row[CardTable.z] = card.z
            row[CardTable.color] = card.color
            row[CardTable.text] = card.text
            row[CardTable.deleted] = false
        }
    }

    private fun markCardDeleted(boardId: Uuid, cardId: String) {
        CardTable.update(where = { (CardTable.boardId eq boardId) and (CardTable.id eq Uuid.parse(cardId)) }) { row ->
            row[CardTable.deleted] = true
        }
    }

    private fun findBoardId(houseUuid: Uuid): Uuid? {
        val row = BoardTable
            .selectAll()
            .where { BoardTable.houseId eq houseUuid }
            .singleOrNull()
        return row?.get(BoardTable.id)
    }

    private fun ResultRow.toCard(): Card = Card(
        id = this[CardTable.id].toString(),
        type = this[CardTable.type],
        x = this[CardTable.x],
        y = this[CardTable.y],
        z = this[CardTable.z],
        color = this[CardTable.color],
        text = this[CardTable.text],
    )

    private fun ResultRow.toLoggedOperation(): LoggedOperation = LoggedOperation(
        sequenceNumber = this[OperationTable.sequenceNumber],
        clientId = this[OperationTable.clientId].toString(),
        mutationId = this[OperationTable.mutationId],
        operation = this[OperationTable.operation],
    )
}
