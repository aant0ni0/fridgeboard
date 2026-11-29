package com.fridgeboard.shared.board

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class BoardRulesTest {
    @Test
    fun `added card lands on the board on top of the others`() {
        val board = BoardRules.applyOperation(BoardState(), addCard("milk", x = 100f, y = 200f), sequenceNumber = 7)

        val card = board.cards.single()
        assertEquals("milk", card.id)
        assertEquals(100f, card.x)
        assertEquals(200f, card.y)
        assertEquals(7, card.z)
        assertEquals("", card.text)
    }

    @Test
    fun `card cannot be added to a full board`() {
        val fullBoard = boardWithCards(count = BoardRules.MAX_CARDS)

        val reason = BoardRules.validate(fullBoard, addCard("one-too-many"))

        assertEquals(RejectionReason.CARD_LIMIT, reason)
    }

    @Test
    fun `last free place on the board can be used`() {
        val almostFullBoard = boardWithCards(count = BoardRules.MAX_CARDS - 1)

        assertNull(BoardRules.validate(almostFullBoard, addCard("last-one")))
    }

    @Test
    fun `card with an existing id cannot be added again`() {
        val board = boardWithCards(count = 1)

        val reason = BoardRules.validate(board, addCard(board.cards.single().id))

        assertEquals(RejectionReason.INVALID, reason)
    }

    @Test
    fun `changes to a missing card are rejected`() {
        val board = boardWithCards(count = 1)
        val changesToMissingCard = listOf(
            BoardOperation.MoveCard(cardId = "missing", x = 0f, y = 0f),
            BoardOperation.SetCardText(cardId = "missing", text = "Hello"),
            BoardOperation.SetCardColor(cardId = "missing", color = CardColor.PINK),
            BoardOperation.DeleteCard(cardId = "missing"),
        )

        for (change in changesToMissingCard) {
            assertEquals(RejectionReason.NOT_FOUND, BoardRules.validate(board, change))
        }
    }

    @Test
    fun `text longer than the limit is rejected`() {
        val board = boardWithCards(count = 1)
        val cardId = board.cards.single().id

        val tooLongText = BoardOperation.SetCardText(cardId, text = "a".repeat(BoardRules.MAX_TEXT_LENGTH + 1))
        val longestText = BoardOperation.SetCardText(cardId, text = "a".repeat(BoardRules.MAX_TEXT_LENGTH))

        assertEquals(RejectionReason.INVALID, BoardRules.validate(board, tooLongText))
        assertNull(BoardRules.validate(board, longestText))
    }

    @Test
    fun `text with a null character is rejected`() {
        val board = boardWithCards(count = 1)
        val cardId = board.cards.single().id

        val textWithNullCharacter = BoardOperation.SetCardText(cardId, text = "milk\u0000")

        assertEquals(RejectionReason.INVALID, BoardRules.validate(board, textWithNullCharacter))
    }

    @Test
    fun `card added outside the board stops at its edge`() {
        val board = BoardRules.applyOperation(BoardState(), addCard("far", x = 5000f, y = -50f), sequenceNumber = 1)

        val card = board.cards.single()
        assertEquals(BoardRules.BOARD_WIDTH - BoardRules.CARD_SIZE, card.x)
        assertEquals(0f, card.y)
    }

    @Test
    fun `card moved outside the board stops at its edge`() {
        val board = boardWithCards(count = 1)
        val cardId = board.cards.single().id

        val movedPastBottomRight = BoardRules.applyOperation(
            board,
            BoardOperation.MoveCard(cardId, x = 5000f, y = 5000f),
            sequenceNumber = 2,
        )
        val movedPastTopLeft = BoardRules.applyOperation(
            board,
            BoardOperation.MoveCard(cardId, x = -50f, y = -50f),
            sequenceNumber = 2,
        )

        val bottomRightCard = movedPastBottomRight.cards.single()
        assertEquals(BoardRules.BOARD_WIDTH - BoardRules.CARD_SIZE, bottomRightCard.x)
        assertEquals(BoardRules.BOARD_HEIGHT - BoardRules.CARD_SIZE, bottomRightCard.y)
        val topLeftCard = movedPastTopLeft.cards.single()
        assertEquals(0f, topLeftCard.x)
        assertEquals(0f, topLeftCard.y)
    }

    @Test
    fun `moved card comes to the front`() {
        val board = boardWithCards(count = 2)
        val bottomCard = board.cards.minBy { card -> card.z }

        val afterMove = BoardRules.applyOperation(
            board,
            BoardOperation.MoveCard(bottomCard.id, x = 0f, y = 0f),
            sequenceNumber = 100,
        )

        val topCard = afterMove.cards.maxBy { card -> card.z }
        assertEquals(bottomCard.id, topCard.id)
    }

    @Test
    fun `moved card goes to the end of the list, so the list stays from the bottom to the top`() {
        val board = boardWithCards(count = 3)
        val bottomCard = board.cards.first()

        val afterMove = BoardRules.applyOperation(
            board,
            BoardOperation.MoveCard(bottomCard.id, x = 0f, y = 0f),
            sequenceNumber = 100,
        )

        assertEquals(bottomCard.id, afterMove.cards.last().id)
        assertEquals(afterMove.cards.sortedBy { card -> card.z }, afterMove.cards)
    }

    @Test
    fun `restored card comes back with its content on top of the others`() {
        val board = boardWithCards(count = 2)
        val deletedCard = Card(
            id = "milk",
            type = CardType.TEXT,
            x = 100f,
            y = 200f,
            z = 1,
            color = CardColor.BLUE,
            text = "Buy milk",
        )

        val afterRestore = BoardRules.applyOperation(
            board,
            BoardOperation.RestoreCard("milk", deletedCard),
            sequenceNumber = 100,
        )

        assertEquals(deletedCard.copy(z = 100), afterRestore.cards.last())
    }

    @Test
    fun `restore without the card waits for the server and changes nothing yet`() {
        val board = boardWithCards(count = 2)

        val reason = BoardRules.validate(board, BoardOperation.RestoreCard("milk"))
        val afterRestore = BoardRules.applyOperation(board, BoardOperation.RestoreCard("milk"), sequenceNumber = 100)

        assertNull(reason)
        assertEquals(board, afterRestore)
    }

    @Test
    fun `card that is still on the board cannot be restored`() {
        val board = boardWithCards(count = 2)
        val cardOnBoard = board.cards.first()

        val reason = BoardRules.validate(board, BoardOperation.RestoreCard(cardOnBoard.id, cardOnBoard))

        assertEquals(RejectionReason.INVALID, reason)
    }

    @Test
    fun `card cannot be restored on a full board`() {
        val fullBoard = boardWithCards(count = BoardRules.MAX_CARDS)

        val reason = BoardRules.validate(fullBoard, BoardOperation.RestoreCard("one-too-many"))

        assertEquals(RejectionReason.CARD_LIMIT, reason)
    }

    @Test
    fun `new text changes only the chosen card`() {
        val board = boardWithCards(count = 2)
        val chosenCard = board.cards.first()
        val otherCard = board.cards.last()

        val afterEdit = BoardRules.applyOperation(
            board,
            BoardOperation.SetCardText(chosenCard.id, text = "Buy milk"),
            sequenceNumber = 3,
        )

        assertEquals("Buy milk", afterEdit.cards.first { card -> card.id == chosenCard.id }.text)
        assertEquals(otherCard, afterEdit.cards.first { card -> card.id == otherCard.id })
    }

    @Test
    fun `new color changes only the chosen card and keeps it in place`() {
        val board = boardWithCards(count = 2)
        val chosenCard = board.cards.first()
        val otherCard = board.cards.last()

        val afterColorChange = BoardRules.applyOperation(
            board,
            BoardOperation.SetCardColor(chosenCard.id, color = CardColor.GREEN),
            sequenceNumber = 3,
        )

        val changedCard = afterColorChange.cards.first { card -> card.id == chosenCard.id }

        assertEquals(chosenCard.copy(color = CardColor.GREEN), changedCard)
        assertEquals(otherCard, afterColorChange.cards.first { card -> card.id == otherCard.id })
    }

    @Test
    fun `deleted card disappears from the board`() {
        val board = boardWithCards(count = 2)
        val deletedCard = board.cards.first()

        val afterDelete = BoardRules.applyOperation(
            board,
            BoardOperation.DeleteCard(deletedCard.id),
            sequenceNumber = 3,
        )

        assertEquals(board.cards - deletedCard, afterDelete.cards)
    }

    private fun addCard(cardId: String, x: Float = 0f, y: Float = 0f) = BoardOperation.AddCard(
        cardId = cardId,
        cardType = CardType.TEXT,
        x = x,
        y = y,
        color = CardColor.YELLOW,
    )

    private fun boardWithCards(count: Int): BoardState = (1..count).fold(BoardState()) { board, number ->
        BoardRules.applyOperation(board, addCard("card-$number"), sequenceNumber = number.toLong())
    }
}
