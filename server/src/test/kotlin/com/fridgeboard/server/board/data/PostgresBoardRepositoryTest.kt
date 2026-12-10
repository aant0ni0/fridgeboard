package com.fridgeboard.server.board.data

import com.fridgeboard.server.TestDatabase
import com.fridgeboard.server.database.BoardTable
import com.fridgeboard.server.database.HouseTable
import com.fridgeboard.shared.board.BoardOperation
import com.fridgeboard.shared.board.BoardRules
import com.fridgeboard.shared.board.BoardState
import com.fridgeboard.shared.board.Card
import com.fridgeboard.shared.board.CardColor
import com.fridgeboard.shared.board.CardType
import com.fridgeboard.shared.board.StrokeColor
import com.fridgeboard.shared.board.StrokePoint
import com.fridgeboard.shared.board.sortKeyAfter
import com.fridgeboard.shared.board.sortKeyBetween
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFailsWith
import kotlin.test.assertIsNot
import kotlin.test.assertNull
import kotlin.uuid.Uuid
import kotlinx.coroutines.test.runTest
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.transactions.transaction

class PostgresBoardRepositoryTest {
    private val repository = PostgresBoardRepository(TestDatabase.migratedDatabase)
    private val houseId = createHouseWithBoard()
    private val annaId = Uuid.random().toString()
    private val benId = Uuid.random().toString()
    private val milkId = Uuid.random().toString()
    private val eggsId = Uuid.random().toString()
    private var board = BoardState()

    @Test
    fun `saved changes come back after loading`() = runTest {
        save(sequenceNumber = 1, annaId, mutationId = 1, addCard(milkId))
        save(sequenceNumber = 2, benId, mutationId = 7, BoardOperation.MoveCard(milkId, x = 300f, y = 400f))

        val savedBoard = repository.loadBoard(houseId)

        assertEquals(board, savedBoard.board)
        assertEquals(2, savedBoard.lastSequenceNumber)
        assertEquals(mapOf(annaId to 1L, benId to 7L), savedBoard.lastMutationIdByClient)
    }

    @Test
    fun `title of a list card comes back after loading`() = runTest {
        val listCard = Card(milkId, CardType.LIST, x = 100f, y = 200f, z = 1, CardColor.YELLOW, title = "Shopping")
        val addList = BoardOperation.AddCard(milkId, CardType.LIST, x = 100f, y = 200f, color = CardColor.YELLOW)

        repository.save(houseId, LoggedOperation(1, annaId, 1, addList), BoardState(listOf(listCard)))

        assertEquals(listOf(listCard), repository.loadBoard(houseId).board.cards)
    }

    // Fractional keys must be compared byte by byte, where uppercase letters come before lowercase ones.
    @Test
    fun `list items are ordered by their keys byte by byte`() = runTest {
        save(sequenceNumber = 1, annaId, mutationId = 1, addCard(milkId))

        val sortKeys = transaction(TestDatabase.migratedDatabase) {
            for (sortKey in listOf("a", "B")) {
                exec(
                    "INSERT INTO list_item (id, board_id, card_id, sort_key) " +
                        "SELECT '${Uuid.random()}', board_id, id, '$sortKey' FROM card WHERE id = '$milkId'",
                )
            }
            val loadedKeys = mutableListOf<String>()
            exec("SELECT sort_key FROM list_item WHERE card_id = '$milkId' ORDER BY sort_key") { resultSet ->
                while (resultSet.next()) {
                    loadedKeys.add(resultSet.getString("sort_key"))
                }
            }
            loadedKeys
        }

        assertEquals(listOf("B", "a"), sortKeys)
    }

    @Test
    fun `list items come back with their changes, without the deleted ones`() = runTest {
        val breadId = Uuid.random().toString()
        val butterId = Uuid.random().toString()
        val firstKey = sortKeyAfter(null)
        save(sequenceNumber = 1, annaId, mutationId = 1, addCard(milkId, CardType.LIST))
        save(sequenceNumber = 2, annaId, mutationId = 2, BoardOperation.SetCardTitle(milkId, "Shopping"))
        save(sequenceNumber = 3, annaId, mutationId = 3, BoardOperation.AddListItem(milkId, breadId, "bread", firstKey))
        save(
            sequenceNumber = 4,
            benId,
            mutationId = 1,
            BoardOperation.AddListItem(milkId, butterId, "butter", sortKeyAfter(firstKey)),
        )
        save(sequenceNumber = 5, benId, mutationId = 2, BoardOperation.SetListItemText(milkId, breadId, "rye bread"))
        save(sequenceNumber = 6, annaId, mutationId = 4, BoardOperation.CheckListItem(milkId, breadId, checked = true))
        save(sequenceNumber = 7, annaId, mutationId = 5, BoardOperation.DeleteListItem(milkId, butterId))

        val savedBoard = repository.loadBoard(houseId)

        assertEquals(board, savedBoard.board)
        assertEquals(listOf(breadId), savedBoard.board.cards.single().items.map { item -> item.id })
    }

    @Test
    fun `moved list item comes back in its new place`() = runTest {
        val breadId = Uuid.random().toString()
        val butterId = Uuid.random().toString()
        val breadKey = sortKeyAfter(null)
        save(sequenceNumber = 1, annaId, mutationId = 1, addCard(milkId, CardType.LIST))
        save(sequenceNumber = 2, annaId, mutationId = 2, BoardOperation.AddListItem(milkId, breadId, "bread", breadKey))
        save(
            sequenceNumber = 3,
            annaId,
            mutationId = 3,
            BoardOperation.AddListItem(milkId, butterId, "butter", sortKeyAfter(breadKey)),
        )
        val moveButter = BoardOperation.MoveListItem(milkId, butterId, sortKeyBetween(null, breadKey))
        save(sequenceNumber = 4, benId, mutationId = 1, moveButter)

        val savedBoard = repository.loadBoard(houseId)

        assertEquals(board, savedBoard.board)
        assertEquals(listOf(butterId, breadId), savedBoard.board.cards.single().items.map { item -> item.id })
    }

    @Test
    fun `change to a deleted list item does not bring it back`() = runTest {
        val breadId = Uuid.random().toString()
        save(sequenceNumber = 1, annaId, mutationId = 1, addCard(milkId, CardType.LIST))
        save(
            sequenceNumber = 2,
            annaId,
            mutationId = 2,
            BoardOperation.AddListItem(milkId, breadId, "bread", sortKeyAfter(null)),
        )
        save(sequenceNumber = 3, benId, mutationId = 1, BoardOperation.DeleteListItem(milkId, breadId))
        save(sequenceNumber = 4, annaId, mutationId = 3, BoardOperation.SetListItemText(milkId, breadId, "rye bread"))

        val savedBoard = repository.loadBoard(houseId)

        assertEquals(emptyList(), savedBoard.board.cards.single().items)
    }

    @Test
    fun `strokes come back with their drawing card, from the bottom one to the top one`() = runTest {
        val drawingId = Uuid.random().toString()
        save(sequenceNumber = 1, annaId, mutationId = 1, addCard(drawingId, CardType.DRAWING))
        save(sequenceNumber = 2, annaId, mutationId = 2, addStroke(drawingId))
        save(sequenceNumber = 3, benId, mutationId = 1, addStroke(drawingId))

        val savedBoard = repository.loadBoard(houseId)

        assertEquals(board, savedBoard.board)
        assertEquals(listOf(2L, 3L), savedBoard.board.cards.single().strokes.map { stroke -> stroke.z })
    }

    @Test
    fun `erased stroke is not loaded`() = runTest {
        val drawingId = Uuid.random().toString()
        val erasedStroke = addStroke(drawingId)
        val keptStroke = addStroke(drawingId)
        save(sequenceNumber = 1, annaId, mutationId = 1, addCard(drawingId, CardType.DRAWING))
        save(sequenceNumber = 2, annaId, mutationId = 2, erasedStroke)
        save(sequenceNumber = 3, annaId, mutationId = 3, keptStroke)
        save(sequenceNumber = 4, benId, mutationId = 1, BoardOperation.DeleteStroke(drawingId, erasedStroke.strokeId))

        val savedBoard = repository.loadBoard(houseId)

        assertEquals(board, savedBoard.board)
        assertEquals(listOf(keptStroke.strokeId), savedBoard.board.cards.single().strokes.map { stroke -> stroke.id })
    }

    @Test
    fun `deleted card is not loaded`() = runTest {
        save(sequenceNumber = 1, annaId, mutationId = 1, addCard(milkId))
        save(sequenceNumber = 2, annaId, mutationId = 2, BoardOperation.DeleteCard(milkId))

        val savedBoard = repository.loadBoard(houseId)

        assertEquals(emptyList(), savedBoard.board.cards)
    }

    @Test
    fun `card added again after being deleted is loaded`() = runTest {
        save(sequenceNumber = 1, annaId, mutationId = 1, addCard(milkId))
        save(sequenceNumber = 2, annaId, mutationId = 2, BoardOperation.DeleteCard(milkId))
        save(sequenceNumber = 3, annaId, mutationId = 3, addCard(milkId))

        val savedBoard = repository.loadBoard(houseId)

        assertEquals(board, savedBoard.board)
    }

    @Test
    fun `restored drawing comes back with its strokes`() = runTest {
        val drawingId = Uuid.random().toString()
        save(sequenceNumber = 1, annaId, mutationId = 1, addCard(drawingId, CardType.DRAWING))
        save(sequenceNumber = 2, annaId, mutationId = 2, addStroke(drawingId))
        val drawingBeforeDeleting = board.cards.single()
        save(sequenceNumber = 3, annaId, mutationId = 3, BoardOperation.DeleteCard(drawingId))

        val deletedCard = repository.loadDeletedCard(houseId, drawingId)
        save(sequenceNumber = 4, annaId, mutationId = 4, BoardOperation.RestoreCard(drawingId, deletedCard))

        assertEquals(drawingBeforeDeleting, deletedCard)
        assertEquals(board, repository.loadBoard(houseId).board)
    }

    @Test
    fun `card on the board is not a deleted card`() = runTest {
        save(sequenceNumber = 1, annaId, mutationId = 1, addCard(milkId))

        assertNull(repository.loadDeletedCard(houseId, milkId))
    }

    @Test
    fun `same card id in another house does not change this house`() = runTest {
        save(sequenceNumber = 1, annaId, mutationId = 1, addCard(milkId))
        val otherHouseId = createHouseWithBoard()
        val otherCard = BoardOperation.AddCard(milkId, CardType.TEXT, x = 700f, y = 900f, color = CardColor.BLUE)
        val otherBoard = BoardRules.applyOperation(BoardState(), otherCard, sequenceNumber = 1)

        repository.save(otherHouseId, LoggedOperation(sequenceNumber = 1, benId, mutationId = 1, otherCard), otherBoard)

        assertEquals(board, repository.loadBoard(houseId).board)
        assertEquals(otherBoard, repository.loadBoard(otherHouseId).board)
    }

    @Test
    fun `operations after a sequence number come back in order`() = runTest {
        save(sequenceNumber = 1, annaId, mutationId = 1, addCard(milkId))
        save(sequenceNumber = 2, annaId, mutationId = 2, addCard(eggsId))
        save(sequenceNumber = 3, annaId, mutationId = 3, BoardOperation.DeleteCard(milkId))

        val missedOperations = repository.loadOperationsAfter(houseId, sequenceNumber = 1)

        val missedSequenceNumbers = missedOperations.map { loggedOperation -> loggedOperation.sequenceNumber }
        assertEquals(listOf(2L, 3L), missedSequenceNumbers)
        assertEquals(BoardOperation.DeleteCard(milkId), missedOperations.last().operation)
    }

    @Test
    fun `failed card save also undoes the log entry`() = runTest {
        val houseWithoutBoardId = createHouse()
        val operation = addCard(milkId)
        val loggedOperation = LoggedOperation(sequenceNumber = 1, annaId, mutationId = 1, operation)
        val updatedBoard = BoardRules.applyOperation(BoardState(), operation, sequenceNumber = 1)

        assertFails {
            repository.save(houseWithoutBoardId, loggedOperation, updatedBoard)
        }

        assertEquals(emptyList(), repository.loadOperationsAfter(houseWithoutBoardId, sequenceNumber = 0))
    }

    @Test
    fun `change that breaks a table rule is refused`() = runTest {
        save(sequenceNumber = 1, annaId, mutationId = 1, addCard(milkId))

        assertFailsWith<ChangeRefusedException> {
            save(sequenceNumber = 1, benId, mutationId = 1, addCard(eggsId))
        }
    }

    // PostgreSQL text cannot hold the zero character, so it refuses such data with an error of class 22.
    @Test
    fun `change with data the database cannot take is refused`() = runTest {
        save(sequenceNumber = 1, annaId, mutationId = 1, addCard(milkId))

        assertFailsWith<ChangeRefusedException> {
            save(sequenceNumber = 2, annaId, mutationId = 2, BoardOperation.SetCardText(milkId, "Milk\u0000"))
        }
    }

    @Test
    fun `failed save that the database did not refuse is not called refused`() = runTest {
        val houseWithoutBoardId = createHouse()
        val operation = addCard(milkId)
        val loggedOperation = LoggedOperation(sequenceNumber = 1, annaId, mutationId = 1, operation)
        val updatedBoard = BoardRules.applyOperation(BoardState(), operation, sequenceNumber = 1)

        val failure = assertFails {
            repository.save(houseWithoutBoardId, loggedOperation, updatedBoard)
        }

        assertIsNot<ChangeRefusedException>(failure)
    }

    @Test
    fun `unknown house loads an empty board`() = runTest {
        val savedBoard = repository.loadBoard(Uuid.random().toString())

        assertEquals(SavedBoard(), savedBoard)
    }

    private suspend fun save(sequenceNumber: Long, clientId: String, mutationId: Long, operation: BoardOperation) {
        val updatedBoard = BoardRules.applyOperation(board, operation, sequenceNumber)
        val loggedOperation = LoggedOperation(sequenceNumber, clientId, mutationId, operation)
        repository.save(houseId, loggedOperation, updatedBoard)
        board = updatedBoard
    }

    private fun addStroke(cardId: String) = BoardOperation.AddStroke(
        cardId = cardId,
        strokeId = Uuid.random().toString(),
        points = listOf(StrokePoint(x = 10, y = 20), StrokePoint(x = 30, y = 40)),
        color = StrokeColor.RED,
        width = 4f,
    )

    private fun addCard(cardId: String, cardType: CardType = CardType.TEXT) = BoardOperation.AddCard(
        cardId = cardId,
        cardType = cardType,
        x = 100f,
        y = 200f,
        color = CardColor.YELLOW,
    )

    private fun createHouseWithBoard(): String {
        val newHouseId = createHouse()
        transaction(TestDatabase.migratedDatabase) {
            BoardTable.insert { row ->
                row[id] = Uuid.random()
                row[houseId] = Uuid.parse(newHouseId)
                row[kind] = "main"
            }
        }
        return newHouseId
    }

    private fun createHouse(): String {
        val newHouseId = Uuid.random()
        transaction(TestDatabase.migratedDatabase) {
            HouseTable.insert { row ->
                row[id] = newHouseId
                row[name] = "Test house"
                row[inviteCode] = newHouseId.toString()
            }
        }
        return newHouseId.toString()
    }
}
