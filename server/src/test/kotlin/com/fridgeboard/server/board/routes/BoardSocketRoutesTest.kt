package com.fridgeboard.server.board.routes

import com.fridgeboard.server.TestDatabase
import com.fridgeboard.server.module
import com.fridgeboard.shared.board.BoardOperation
import com.fridgeboard.shared.board.CardColor
import com.fridgeboard.shared.board.CardType
import com.fridgeboard.shared.board.RejectionReason
import com.fridgeboard.shared.board.StrokeColor
import com.fridgeboard.shared.board.StrokePoint
import com.fridgeboard.shared.protocol.ClientMessage
import com.fridgeboard.shared.protocol.CreateHouseRequest
import com.fridgeboard.shared.protocol.CreateHouseResponse
import com.fridgeboard.shared.protocol.JoinHouseRequest
import com.fridgeboard.shared.protocol.JoinHouseResponse
import com.fridgeboard.shared.protocol.LockPurpose
import com.fridgeboard.shared.protocol.PROTOCOL_VERSION
import com.fridgeboard.shared.protocol.ProtocolErrorCode
import com.fridgeboard.shared.protocol.ServerMessage
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.websocket.DefaultClientWebSocketSession
import io.ktor.client.plugins.websocket.WebSockets
import io.ktor.client.plugins.websocket.webSocket
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import io.ktor.websocket.CloseReason
import io.ktor.websocket.Frame
import io.ktor.websocket.readText
import io.ktor.websocket.send
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.uuid.Uuid
import kotlinx.serialization.json.Json

class BoardSocketRoutesTest {
    @Test
    fun `change from one phone reaches the other phone of the house`() = testApplication {
        val client = startServer()
        val house = createHouse(client)
        val benToken = joinHouse(client, house.inviteCode)
        val cardId = Uuid.random().toString()

        client.webSocket("/ws", request = { bearerAuth(house.token) }) {
            sayHello()
            assertIs<ServerMessage.Snapshot>(receiveMessage())

            client.webSocket("/ws", request = { bearerAuth(benToken) }) {
                sayHello()
                assertIs<ServerMessage.Snapshot>(receiveMessage())

                sendMessage(addCard(cardId))

                val accepted = assertIs<ServerMessage.OperationAccepted>(receiveMessage())
                assertEquals(cardId, accepted.operation.cardId)
            }

            val presence = assertIs<ServerMessage.Presence>(receiveMessage())
            assertEquals(listOf("Anna", "Ben"), presence.members.map { member -> member.displayName })
            val accepted = assertIs<ServerMessage.OperationAccepted>(receiveMessage())
            assertEquals(cardId, accepted.operation.cardId)
        }
    }

    @Test
    fun `card edited on one phone cannot be moved from another phone`() = testApplication {
        val client = startServer()
        val house = createHouse(client)
        val benToken = joinHouse(client, house.inviteCode)
        val cardId = Uuid.random().toString()

        client.webSocket("/ws", request = { bearerAuth(house.token) }) {
            sayHello()
            receiveMessage()
            sendMessage(addCard(cardId))
            receiveMessage()
            sendMessage(ClientMessage.AcquireLock(cardId, LockPurpose.EDIT_TEXT))
            assertIs<ServerMessage.LockGranted>(receiveMessage())

            client.webSocket("/ws", request = { bearerAuth(benToken) }) {
                sayHello()
                receiveMessage()

                sendMessage(ClientMessage.AcquireLock(cardId, LockPurpose.MOVE))
                sendMessage(ClientMessage.Mutation(1, BoardOperation.MoveCard(cardId, x = 10f, y = 10f)))

                assertEquals(ServerMessage.LockDenied(cardId, holderName = "Anna"), receiveMessage())
                val rejection = assertIs<ServerMessage.MutationRejected>(receiveMessage())
                assertEquals(RejectionReason.LOCKED, rejection.reason)
            }
        }
    }

    @Test
    fun `phone of another house does not see the change`() = testApplication {
        val client = startServer()
        val annaHouse = createHouse(client)
        val carlHouse = createHouse(client)

        client.webSocket("/ws", request = { bearerAuth(annaHouse.token) }) {
            sayHello()
            receiveMessage()
            sendMessage(addCard(Uuid.random().toString()))
            assertIs<ServerMessage.OperationAccepted>(receiveMessage())
        }

        client.webSocket("/ws", request = { bearerAuth(carlHouse.token) }) {
            sayHello()
            val snapshot = assertIs<ServerMessage.Snapshot>(receiveMessage())
            assertEquals(emptyList(), snapshot.board.cards)
        }
    }

    @Test
    fun `only a known token can open the connection`() = testApplication {
        val client = startServer()
        val house = createHouse(client)

        assertFails {
            client.webSocket("/ws", request = { bearerAuth("unknown-token") }) {}
        }
        client.webSocket("/ws", request = { bearerAuth(house.token) }) {
            sayHello()
            assertIs<ServerMessage.Snapshot>(receiveMessage())
        }
    }

    @Test
    fun `phone that comes back gets only the changes it missed`() = testApplication {
        val client = startServer()
        val house = createHouse(client)
        val clientId = Uuid.random().toString()
        val missedCardId = Uuid.random().toString()

        client.webSocket("/ws", request = { bearerAuth(house.token) }) {
            sayHello(clientId)
            receiveMessage()
            sendMessage(addCard(Uuid.random().toString(), mutationId = 1))
            receiveMessage()
            sendMessage(addCard(missedCardId, mutationId = 2))
            receiveMessage()
        }

        client.webSocket("/ws", request = { bearerAuth(house.token) }) {
            sayHello(clientId, lastSequenceNumber = 1)

            val catchUp = assertIs<ServerMessage.CatchUp>(receiveMessage())
            assertEquals(listOf(missedCardId), catchUp.operations.map { operation -> operation.operation.cardId })
            assertEquals(2, catchUp.lastMutationId)
        }
    }

    @Test
    fun `client id that is not a UUID gets an error and the connection closes`() = testApplication {
        val client = startServer()
        val house = createHouse(client)

        client.webSocket("/ws", request = { bearerAuth(house.token) }) {
            sendMessage(ClientMessage.Hello(clientId = "phone-1", lastSequenceNumber = 0, PROTOCOL_VERSION))

            val error = assertIs<ServerMessage.Error>(receiveMessage())
            assertEquals(ProtocolErrorCode.INVALID_MESSAGE, error.code)
            assertTrue(incoming.receiveCatching().isClosed)
        }
    }

    @Test
    fun `app older than the oldest supported protocol version is told to update`() = testApplication {
        val client = startServer()
        val house = createHouse(client)

        client.webSocket("/ws", request = { bearerAuth(house.token) }) {
            sendMessage(ClientMessage.Hello(clientId = Uuid.random().toString(), lastSequenceNumber = 0))

            val error = assertIs<ServerMessage.Error>(receiveMessage())
            assertEquals(ProtocolErrorCode.UPDATE_REQUIRED, error.code)
            assertTrue(incoming.receiveCatching().isClosed)
        }
    }

    @Test
    fun `too large message closes the connection`() = testApplication {
        val client = startServer()
        val house = createHouse(client)

        client.webSocket("/ws", request = { bearerAuth(house.token) }) {
            sayHello()
            receiveMessage()

            send("a".repeat(20_000))

            assertTrue(incoming.receiveCatching().isClosed)
            assertEquals(CloseReason.Codes.TOO_BIG, closeReason.await()?.knownReason)
        }
    }

    @Test
    fun `card id that is not a UUID gets an error and the connection closes`() = testApplication {
        val client = startServer()
        val house = createHouse(client)

        client.webSocket("/ws", request = { bearerAuth(house.token) }) {
            sayHello()
            receiveMessage()

            sendMessage(addCard(cardId = "milk"))

            val error = assertIs<ServerMessage.Error>(receiveMessage())
            assertEquals(ProtocolErrorCode.INVALID_MESSAGE, error.code)
            assertTrue(incoming.receiveCatching().isClosed)
        }
    }

    @Test
    fun `stroke id that is not a UUID gets an error and the connection closes`() = testApplication {
        val client = startServer()
        val house = createHouse(client)

        client.webSocket("/ws", request = { bearerAuth(house.token) }) {
            sayHello()
            receiveMessage()

            val stroke = BoardOperation.AddStroke(
                cardId = Uuid.random().toString(),
                strokeId = "abc",
                points = listOf(StrokePoint(x = 10, y = 20)),
                color = StrokeColor.BLACK,
                width = 4f,
            )
            sendMessage(ClientMessage.Mutation(1, stroke))

            val error = assertIs<ServerMessage.Error>(receiveMessage())
            assertEquals(ProtocolErrorCode.INVALID_MESSAGE, error.code)
            assertTrue(incoming.receiveCatching().isClosed)
        }
    }

    @Test
    fun `erased stroke id that is not a UUID gets an error and the connection closes`() = testApplication {
        val client = startServer()
        val house = createHouse(client)

        client.webSocket("/ws", request = { bearerAuth(house.token) }) {
            sayHello()
            receiveMessage()

            val erase = BoardOperation.DeleteStroke(cardId = Uuid.random().toString(), strokeId = "abc")
            sendMessage(ClientMessage.Mutation(1, erase))

            val error = assertIs<ServerMessage.Error>(receiveMessage())
            assertEquals(ProtocolErrorCode.INVALID_MESSAGE, error.code)
            assertTrue(incoming.receiveCatching().isClosed)
        }
    }

    @Test
    fun `list item id that is not a UUID gets an error and the connection closes`() = testApplication {
        val client = startServer()
        val house = createHouse(client)

        client.webSocket("/ws", request = { bearerAuth(house.token) }) {
            sayHello()
            receiveMessage()

            val check = BoardOperation.CheckListItem(cardId = Uuid.random().toString(), itemId = "abc", checked = true)
            sendMessage(ClientMessage.Mutation(1, check))

            val error = assertIs<ServerMessage.Error>(receiveMessage())
            assertEquals(ProtocolErrorCode.INVALID_MESSAGE, error.code)
            assertTrue(incoming.receiveCatching().isClosed)
        }
    }

    @Test
    fun `card id in uppercase gets an error and the connection closes`() = testApplication {
        val client = startServer()
        val house = createHouse(client)

        client.webSocket("/ws", request = { bearerAuth(house.token) }) {
            sayHello()
            receiveMessage()

            sendMessage(addCard(cardId = Uuid.random().toString().uppercase()))

            val error = assertIs<ServerMessage.Error>(receiveMessage())
            assertEquals(ProtocolErrorCode.INVALID_MESSAGE, error.code)
            assertTrue(incoming.receiveCatching().isClosed)
        }
    }

    private fun ApplicationTestBuilder.startServer(): HttpClient {
        application { module(TestDatabase.settings) }
        return createClient {
            install(ContentNegotiation) {
                json()
            }
            install(WebSockets)
        }
    }

    private suspend fun createHouse(client: HttpClient): CreateHouseResponse {
        val response = client.post("/api/houses") {
            contentType(ContentType.Application.Json)
            setBody(CreateHouseRequest(houseName = "Flat", displayName = "Anna"))
        }
        return response.body()
    }

    private suspend fun joinHouse(client: HttpClient, inviteCode: String): String {
        val response = client.post("/api/houses/join") {
            contentType(ContentType.Application.Json)
            setBody(JoinHouseRequest(inviteCode = inviteCode, displayName = "Ben"))
        }
        return response.body<JoinHouseResponse>().token
    }

    private fun addCard(cardId: String, mutationId: Long = 1) = ClientMessage.Mutation(
        mutationId = mutationId,
        operation = BoardOperation.AddCard(cardId, CardType.TEXT, x = 0f, y = 0f, color = CardColor.YELLOW),
    )
}

private suspend fun DefaultClientWebSocketSession.sayHello(
    clientId: String = Uuid.random().toString(),
    lastSequenceNumber: Long = 0,
) {
    val hello = ClientMessage.Hello(clientId, lastSequenceNumber, PROTOCOL_VERSION)
    sendMessage(hello)
}

private suspend fun DefaultClientWebSocketSession.sendMessage(message: ClientMessage) {
    val text = Json.encodeToString<ClientMessage>(message)
    send(text)
}

private suspend fun DefaultClientWebSocketSession.receiveMessage(): ServerMessage {
    val frame = assertIs<Frame.Text>(incoming.receive())
    return Json.decodeFromString<ServerMessage>(frame.readText())
}
