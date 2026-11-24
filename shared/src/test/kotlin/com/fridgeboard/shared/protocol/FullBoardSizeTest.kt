package com.fridgeboard.shared.protocol

import com.fridgeboard.shared.board.BoardRules
import com.fridgeboard.shared.board.BoardState
import com.fridgeboard.shared.board.Card
import com.fridgeboard.shared.board.CardColor
import com.fridgeboard.shared.board.CardType
import com.fridgeboard.shared.board.Stroke
import com.fridgeboard.shared.board.StrokeColor
import com.fridgeboard.shared.board.StrokePoint
import kotlin.test.Test
import kotlin.test.assertTrue
import kotlin.time.measureTimedValue
import kotlinx.serialization.json.Json

// Checks the worst case from D50: a board holding the most strokes, each with the most points.
class FullBoardSizeTest {
    @Test
    fun `snapshot of a board with the most strokes stays small`() {
        val snapshot = ServerMessage.Snapshot(sequenceNumber = 1, board = fullBoard(), lastMutationId = 0)

        val (json, writingTime) = measureTimedValue { Json.encodeToString<ServerMessage>(snapshot) }
        val sizeInBytes = json.encodeToByteArray().size

        println("Full board snapshot: $sizeInBytes bytes, written in $writingTime")
        // The time depends on the machine, so it is only reported; D50 records the measured values.
        assertTrue(sizeInBytes < 4_000_000, "The snapshot has $sizeInBytes bytes")
    }

    @Test
    fun `full drawing card fits in one row on the phone`() {
        val fullCard = drawingCard(cardNumber = 1)

        val sizeInBytes = Json.encodeToString(fullCard).encodeToByteArray().size

        // Android cannot read a database row much bigger than about 2 MB.
        assertTrue(sizeInBytes < 1_000_000, "The card has $sizeInBytes bytes")
    }

    private fun fullBoard(): BoardState {
        val drawingCount = BoardRules.MAX_STROKES_PER_BOARD / BoardRules.MAX_STROKES_PER_CARD
        val cards = (1..drawingCount).map { cardNumber -> drawingCard(cardNumber) }
        return BoardState(cards)
    }

    // Every coordinate has three digits, which gives the longest JSON a stroke can have.
    private fun drawingCard(cardNumber: Int): Card {
        val strokes = (1..BoardRules.MAX_STROKES_PER_CARD).map { strokeNumber ->
            Stroke(
                id = "card-$cardNumber-stroke-$strokeNumber-with-a-long-uuid-like-id",
                points = List(BoardRules.MAX_POINTS_PER_STROKE) { StrokePoint(x = 199, y = 188) },
                color = StrokeColor.BLACK,
                width = 4f,
                z = strokeNumber.toLong(),
            )
        }
        return Card(
            id = "card-$cardNumber",
            type = CardType.DRAWING,
            x = 0f,
            y = 0f,
            z = cardNumber.toLong(),
            color = CardColor.YELLOW,
            strokes = strokes,
        )
    }
}
