package com.fridgeboard.board.data

import com.fridgeboard.shared.board.BoardOperation
import com.fridgeboard.shared.board.BoardState
import com.fridgeboard.shared.protocol.ClientMessage
import com.fridgeboard.shared.protocol.ServerMessage
import io.ktor.client.plugins.websocket.WebSockets
import io.ktor.server.routing.routing
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import io.ktor.server.websocket.DefaultWebSocketServerSession
import io.ktor.server.websocket.WebSockets as ServerWebSockets
import io.ktor.server.websocket.webSocket
import io.ktor.websocket.Frame
import io.ktor.websocket.readText
import io.ktor.websocket.send
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlinx.serialization.json.Json

class WebSocketTransportTest {
    private val hello = ClientMessage.Hello(clientId = "phone", lastSequenceNumber = 0)
    private val snapshot = ServerMessage.Snapshot(sequenceNumber = 7, board = BoardState(), lastMutationId = 0)

    @Test
    fun `phone shows its token, sends hello and gets the board`() = testApplication {
        install(ServerWebSockets)
        var authorization: String? = null
        var firstMessage: ClientMessage? = null
        routing {
            webSocket("/ws") {
                authorization = call.request.headers["Authorization"]
                firstMessage = receiveClientMessage()
                send(Json.encodeToString<ServerMessage>(snapshot))
            }
        }
        val transport = newTransport()
        val receivedMessages = mutableListOf<ServerMessage>()

        transport.connectAndWaitUntilClosed(
            token = "secret",
            onConnected = { transport.send(hello) },
            onMessage = { message -> receivedMessages.add(message) },
        )

        assertEquals("Bearer secret", authorization)
        assertEquals(hello, firstMessage)
        assertEquals(listOf<ServerMessage>(snapshot), receivedMessages)
        assertEquals(ConnectionState.DISCONNECTED, transport.connectionState.value)
    }

    @Test
    fun `message sent while disconnected is dropped, so hello always comes first`() = testApplication {
        install(ServerWebSockets)
        var firstMessage: ClientMessage? = null
        routing {
            webSocket("/ws") {
                firstMessage = receiveClientMessage()
            }
        }
        val transport = newTransport()
        val mutation = ClientMessage.Mutation(mutationId = 1, operation = BoardOperation.DeleteCard("card"))

        transport.send(mutation)
        transport.connectAndWaitUntilClosed(
            token = "secret",
            onConnected = { transport.send(hello) },
            onMessage = {},
        )

        assertEquals(hello, firstMessage)
    }

    @Test
    fun `refused connection ends as disconnected`() = testApplication {
        install(ServerWebSockets)
        routing {}
        val transport = newTransport()

        transport.connectAndWaitUntilClosed(token = "secret", onConnected = {}, onMessage = {})

        assertEquals(ConnectionState.DISCONNECTED, transport.connectionState.value)
    }

    private fun ApplicationTestBuilder.newTransport(): WebSocketTransport {
        val client = createClient {
            install(WebSockets)
        }
        return WebSocketTransport(client)
    }
}

private suspend fun DefaultWebSocketServerSession.receiveClientMessage(): ClientMessage {
    val frame = assertIs<Frame.Text>(incoming.receive())
    return Json.decodeFromString<ClientMessage>(frame.readText())
}
