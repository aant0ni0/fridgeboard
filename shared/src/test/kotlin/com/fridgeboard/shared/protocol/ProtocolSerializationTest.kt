package com.fridgeboard.shared.protocol

import com.fridgeboard.shared.board.BoardOperation
import com.fridgeboard.shared.board.RejectionReason
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.serialization.json.Json

class ProtocolSerializationTest {
    @Test
    fun `mutation from the protocol is decoded`() {
        val json = """{"type":"mutation","mutationId":7,"op":{"type":"card.delete","cardId":"9a8b"}}"""

        val message = Json.decodeFromString<ClientMessage>(json)

        assertEquals(ClientMessage.Mutation(mutationId = 7, operation = BoardOperation.DeleteCard("9a8b")), message)
    }

    @Test
    fun `accepted operation is encoded as in the protocol`() {
        val message = ServerMessage.OperationAccepted(
            sequenceNumber = 121,
            clientId = "e5f6",
            mutationId = 7,
            operation = BoardOperation.DeleteCard("9a8b"),
        )

        val json = Json.encodeToString<ServerMessage>(message)

        assertEquals(
            """{"type":"op","seq":121,"clientId":"e5f6","mutationId":7,"op":{"type":"card.delete","cardId":"9a8b"}}""",
            json,
        )
    }

    @Test
    fun `every server message survives encoding and decoding`() {
        val messages: List<ServerMessage> = listOf(
            ServerMessage.MutationRejected(mutationId = 8, reason = RejectionReason.CARD_LIMIT),
            ServerMessage.CatchUp(
                operations = listOf(SequencedOperation(sequenceNumber = 3, operation = BoardOperation.DeleteCard("a"))),
                lastMutationId = 2,
            ),
        )

        for (message in messages) {
            val decoded = Json.decodeFromString<ServerMessage>(Json.encodeToString(message))
            assertEquals(message, decoded)
        }
    }
}
