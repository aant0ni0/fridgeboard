package com.fridgeboard.shared.board

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlinx.serialization.json.Json

class StrokeRulesTest {
    @Test
    fun `stroke is added to a drawing card on top of its other strokes`() {
        val board = boardWithDrawing()

        val afterStroke = BoardRules.applyOperation(board, addStroke("first"), sequenceNumber = 9)

        val stroke = afterStroke.cards.single().strokes.single()
        assertEquals("first", stroke.id)
        assertEquals(9, stroke.z)
    }

    @Test
    fun `stroke on a text card is refused`() {
        val board = BoardRules.applyOperation(BoardState(), addCard("note", CardType.TEXT), sequenceNumber = 1)

        assertEquals(RejectionReason.INVALID, BoardRules.validate(board, addStroke("first", cardId = "note")))
    }

    @Test
    fun `stroke on a missing card is refused`() {
        assertEquals(RejectionReason.NOT_FOUND, BoardRules.validate(BoardState(), addStroke("first")))
    }

    @Test
    fun `stroke with a point outside the card is refused`() {
        val outside = StrokePoint(x = 201, y = 10)

        val reason = BoardRules.validate(boardWithDrawing(), addStroke("first", points = listOf(outside)))

        assertEquals(RejectionReason.INVALID, reason)
    }

    @Test
    fun `stroke with no points or too many points is refused`() {
        val board = boardWithDrawing()
        val tooManyPoints = List(BoardRules.MAX_POINTS_PER_STROKE + 1) { StrokePoint(x = 10, y = 10) }

        assertEquals(RejectionReason.INVALID, BoardRules.validate(board, addStroke("a", points = emptyList())))
        assertEquals(RejectionReason.INVALID, BoardRules.validate(board, addStroke("b", points = tooManyPoints)))
    }

    @Test
    fun `stroke with an id already on the board is refused`() {
        val board = BoardRules.applyOperation(boardWithDrawing(), addStroke("first"), sequenceNumber = 2)

        assertEquals(RejectionReason.INVALID, BoardRules.validate(board, addStroke("first")))
    }

    @Test
    fun `full drawing card refuses another stroke`() {
        val board = boardWithStrokes(drawingCount = 1, strokesPerDrawing = BoardRules.MAX_STROKES_PER_CARD)

        assertEquals(
            RejectionReason.CARD_STROKE_LIMIT,
            BoardRules.validate(board, addStroke("one-too-many", "drawing-1")),
        )
    }

    @Test
    fun `board with the most strokes refuses another one even on an empty drawing`() {
        val drawingCount = BoardRules.MAX_STROKES_PER_BOARD / BoardRules.MAX_STROKES_PER_CARD
        val fullBoard = boardWithStrokes(drawingCount, strokesPerDrawing = BoardRules.MAX_STROKES_PER_CARD)
        val withEmptyDrawing = BoardRules.applyOperation(fullBoard, addCard("empty", CardType.DRAWING), 9_999)

        assertEquals(
            RejectionReason.BOARD_STROKE_LIMIT,
            BoardRules.validate(withEmptyDrawing, addStroke("extra", "empty")),
        )
    }

    @Test
    fun `last free place for a stroke can be used`() {
        val board = boardWithStrokes(drawingCount = 1, strokesPerDrawing = BoardRules.MAX_STROKES_PER_CARD - 1)

        assertNull(BoardRules.validate(board, addStroke("last-one", "drawing-1")))
    }

    @Test
    fun `erased stroke disappears and the others stay`() {
        val withFirst = BoardRules.applyOperation(boardWithDrawing(), addStroke("first"), sequenceNumber = 2)
        val withBoth = BoardRules.applyOperation(withFirst, addStroke("second"), sequenceNumber = 3)
        val eraseFirst = BoardOperation.DeleteStroke(cardId = "drawing", strokeId = "first")

        assertNull(BoardRules.validate(withBoth, eraseFirst))
        val afterErase = BoardRules.applyOperation(withBoth, eraseFirst, sequenceNumber = 4)

        assertEquals(listOf("second"), afterErase.cards.single().strokes.map { stroke -> stroke.id })
    }

    @Test
    fun `erasing a stroke that is already gone is accepted and changes nothing`() {
        val board = boardWithDrawing()
        val eraseMissing = BoardOperation.DeleteStroke(cardId = "drawing", strokeId = "gone")

        assertNull(BoardRules.validate(board, eraseMissing))
        assertEquals(board, BoardRules.applyOperation(board, eraseMissing, sequenceNumber = 2))
    }

    @Test
    fun `erasing on a text card or a missing card is refused`() {
        val board = BoardRules.applyOperation(BoardState(), addCard("note", CardType.TEXT), sequenceNumber = 1)

        val onTextCard = BoardOperation.DeleteStroke(cardId = "note", strokeId = "first")
        val onMissingCard = BoardOperation.DeleteStroke(cardId = "missing", strokeId = "first")

        assertEquals(RejectionReason.INVALID, BoardRules.validate(board, onTextCard))
        assertEquals(RejectionReason.NOT_FOUND, BoardRules.validate(board, onMissingCard))
    }

    @Test
    fun `stroke point is written as a pair of numbers`() {
        val json = Json.encodeToString(StrokePoint(x = 12, y = 30))

        assertEquals("[12,30]", json)
        assertEquals(StrokePoint(x = 12, y = 30), Json.decodeFromString<StrokePoint>(json))
    }

    private fun boardWithDrawing(): BoardState =
        BoardRules.applyOperation(BoardState(), addCard("drawing", CardType.DRAWING), sequenceNumber = 1)

    private fun boardWithStrokes(drawingCount: Int, strokesPerDrawing: Int): BoardState {
        var board = BoardState()
        var sequenceNumber = 0L
        for (drawingNumber in 1..drawingCount) {
            val cardId = "drawing-$drawingNumber"
            board = BoardRules.applyOperation(board, addCard(cardId, CardType.DRAWING), ++sequenceNumber)
            repeat(strokesPerDrawing) { strokeNumber ->
                val strokeId = "$cardId-stroke-$strokeNumber"
                board = BoardRules.applyOperation(board, addStroke(strokeId, cardId), ++sequenceNumber)
            }
        }
        return board
    }

    private fun addCard(cardId: String, cardType: CardType) = BoardOperation.AddCard(
        cardId = cardId,
        cardType = cardType,
        x = 0f,
        y = 0f,
        color = CardColor.YELLOW,
    )

    private fun addStroke(
        strokeId: String,
        cardId: String = "drawing",
        points: List<StrokePoint> = listOf(StrokePoint(x = 10, y = 20), StrokePoint(x = 30, y = 40)),
    ) = BoardOperation.AddStroke(cardId, strokeId, points, color = StrokeColor.BLACK, width = 4f)
}
