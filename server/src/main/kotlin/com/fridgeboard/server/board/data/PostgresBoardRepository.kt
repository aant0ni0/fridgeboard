package com.fridgeboard.server.board.data

import com.fridgeboard.server.database.BoardTable
import com.fridgeboard.server.database.inTransaction
import com.fridgeboard.shared.board.BoardOperation
import com.fridgeboard.shared.board.BoardState
import com.fridgeboard.shared.board.Card
import java.sql.SQLException
import kotlin.uuid.Uuid
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.Database
import org.jetbrains.exposed.v1.jdbc.selectAll

// Owns the transactions; the queries on each table are in its DAO (D33).
class PostgresBoardRepository(private val database: Database) : BoardRepository {
    override suspend fun loadBoard(houseId: String): SavedBoard {
        val houseUuid = Uuid.parse(houseId)
        return database.inTransaction {
            val cards = loadCardsWithContent(houseUuid)
            val lastSequenceNumber = OperationDao.loadLastSequenceNumber(houseUuid)
            val lastMutationIdByClient = OperationDao.loadLastMutationIdByClient(houseUuid)
            SavedBoard(BoardState(cards), lastSequenceNumber, lastMutationIdByClient)
        }
    }

    override suspend fun save(houseId: String, loggedOperation: LoggedOperation, updatedBoard: BoardState) {
        val houseUuid = Uuid.parse(houseId)
        try {
            database.inTransaction {
                OperationDao.insertOperation(houseUuid, loggedOperation)
                val boardId = findBoardId(houseUuid) ?: error("House $houseUuid has no board")
                saveChange(boardId, loggedOperation.operation, updatedBoard)
            }
        } catch (exception: SQLException) {
            if (!isRefusedData(exception)) throw exception
            throw ChangeRefusedException(exception.sqlState)
        }
    }

    override suspend fun loadOperationsAfter(houseId: String, sequenceNumber: Long): List<LoggedOperation> {
        val houseUuid = Uuid.parse(houseId)
        return database.inTransaction {
            OperationDao.loadOperationsAfter(houseUuid, sequenceNumber)
        }
    }

    // The strokes and items of a deleted card stay in their tables, so the card comes back whole.
    override suspend fun loadDeletedCard(houseId: String, cardId: String): Card? {
        val houseUuid = Uuid.parse(houseId)
        return database.inTransaction {
            val boardId = findBoardId(houseUuid) ?: return@inTransaction null
            val card = CardDao.loadDeletedCard(boardId, cardId) ?: return@inTransaction null
            val strokes = StrokeDao.loadStrokesByCardId(boardId)[cardId] ?: emptyList()
            val items = ListItemDao.loadItemsByCardId(boardId)[cardId] ?: emptyList()
            card.copy(strokes = strokes, items = items)
        }
    }

    // SQLSTATE class 22 means data the database cannot take and 23 a broken table rule. Other classes,
    // such as 08 for a lost connection, may pass on a retry.
    private fun isRefusedData(exception: SQLException): Boolean {
        val errorClass = exception.sqlState?.take(2)
        return errorClass == "22" || errorClass == "23"
    }

    private fun loadCardsWithContent(houseUuid: Uuid): List<Card> {
        val boardId = findBoardId(houseUuid) ?: return emptyList()
        val cards = CardDao.loadCards(boardId)
        val strokesByCardId = StrokeDao.loadStrokesByCardId(boardId)
        val itemsByCardId = ListItemDao.loadItemsByCardId(boardId)
        return cards.map { card ->
            val strokes = strokesByCardId[card.id] ?: emptyList()
            val items = itemsByCardId[card.id] ?: emptyList()
            card.copy(strokes = strokes, items = items)
        }
    }

    // Each change writes only the row it changes (D13).
    private fun saveChange(boardId: Uuid, operation: BoardOperation, updatedBoard: BoardState) {
        when (operation) {
            is BoardOperation.AddStroke -> saveNewStroke(boardId, operation, updatedBoard)

            is BoardOperation.DeleteStroke -> StrokeDao.markStrokeDeleted(boardId, operation.cardId, operation.strokeId)

            is BoardOperation.AddListItem ->
                saveChangedItem(boardId, operation.cardId, operation.itemId, updatedBoard)

            is BoardOperation.SetListItemText ->
                saveChangedItem(boardId, operation.cardId, operation.itemId, updatedBoard)

            is BoardOperation.CheckListItem ->
                saveChangedItem(boardId, operation.cardId, operation.itemId, updatedBoard)

            is BoardOperation.MoveListItem ->
                saveChangedItem(boardId, operation.cardId, operation.itemId, updatedBoard)

            is BoardOperation.DeleteListItem -> ListItemDao.markItemDeleted(boardId, operation.cardId, operation.itemId)

            is BoardOperation.AddCard,
            is BoardOperation.MoveCard,
            is BoardOperation.SetCardText,
            is BoardOperation.SetCardColor,
            is BoardOperation.SetCardTitle,
            is BoardOperation.DeleteCard,
            is BoardOperation.RestoreCard,
            -> saveChangedCard(boardId, operation.cardId, updatedBoard)
        }
    }

    // An item someone has just deleted stays deleted: the change to it was accepted, but changed nothing (S5).
    private fun saveChangedItem(boardId: Uuid, cardId: String, itemId: String, updatedBoard: BoardState) {
        val card = updatedBoard.cards.single { boardCard -> boardCard.id == cardId }
        val changedItem = card.items.find { item -> item.id == itemId } ?: return
        ListItemDao.upsertItem(boardId, cardId, changedItem)
    }

    private fun saveNewStroke(boardId: Uuid, operation: BoardOperation.AddStroke, updatedBoard: BoardState) {
        val card = updatedBoard.cards.single { boardCard -> boardCard.id == operation.cardId }
        val newStroke = card.strokes.single { stroke -> stroke.id == operation.strokeId }
        StrokeDao.insertStroke(boardId, operation.cardId, newStroke)
    }

    private fun saveChangedCard(boardId: Uuid, cardId: String, updatedBoard: BoardState) {
        val changedCard = updatedBoard.cards.find { card -> card.id == cardId }
        if (changedCard == null) {
            CardDao.markCardDeleted(boardId, cardId)
            return
        }
        CardDao.upsertCard(boardId, changedCard)
    }

    // The board of a house is looked up here, because every DAO works on one board.
    private fun findBoardId(houseUuid: Uuid): Uuid? {
        val row = BoardTable
            .selectAll()
            .where { BoardTable.houseId eq houseUuid }
            .singleOrNull()
        return row?.get(BoardTable.id)
    }
}
