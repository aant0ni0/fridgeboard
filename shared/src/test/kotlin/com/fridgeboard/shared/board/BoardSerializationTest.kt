package com.fridgeboard.shared.board

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.serialization.json.Json

class BoardSerializationTest {
    @Test
    fun `operation is encoded as in the protocol`() {
        val addCard = BoardOperation.AddCard(
            cardId = "9a8b",
            cardType = CardType.TEXT,
            x = 400f,
            y = 700f,
            color = CardColor.YELLOW,
        )

        val json = Json.encodeToString<BoardOperation>(addCard)

        assertEquals(
            """{"type":"card.add","cardId":"9a8b","cardType":"TEXT","x":400.0,"y":700.0,"color":"YELLOW"}""",
            json,
        )
    }

    @Test
    fun `every operation survives encoding and decoding`() {
        val operations: List<BoardOperation> = listOf(
            BoardOperation.AddCard(
                cardId = "9a8b",
                cardType = CardType.TEXT,
                x = 400f,
                y = 700f,
                color = CardColor.BLUE,
            ),
            BoardOperation.MoveCard(cardId = "9a8b", x = 300f, y = 650f),
            BoardOperation.SetCardText(cardId = "9a8b", text = "Buy milk"),
            BoardOperation.SetCardColor(cardId = "9a8b", color = CardColor.PINK),
            BoardOperation.DeleteCard(cardId = "9a8b"),
        )

        for (operation in operations) {
            val decoded = Json.decodeFromString<BoardOperation>(Json.encodeToString(operation))
            assertEquals(operation, decoded)
        }
    }

    @Test
    fun `board from the protocol is decoded`() {
        val json = """
            {"cards": [
                {"id": "9a8b", "type": "TEXT", "x": 300.0, "y": 650.0, "z": 948, "color": "YELLOW", "text": "Buy milk"}
            ]}
        """

        val board = Json.decodeFromString<BoardState>(json)

        val expectedCard = Card(
            id = "9a8b",
            type = CardType.TEXT,
            x = 300f,
            y = 650f,
            z = 948,
            color = CardColor.YELLOW,
            text = "Buy milk",
        )
        assertEquals(BoardState(cards = listOf(expectedCard)), board)
    }
}
