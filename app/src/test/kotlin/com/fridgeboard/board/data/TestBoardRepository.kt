package com.fridgeboard.board.data

import com.fridgeboard.house.data.HouseRepository
import com.fridgeboard.house.data.houseRepositoryAnswering
import com.fridgeboard.house.data.joinedHouseRepository
import com.fridgeboard.house.data.respondJson
import com.fridgeboard.shared.protocol.ClientMessage
import com.fridgeboard.shared.protocol.ProtocolErrorCode
import com.fridgeboard.shared.protocol.ServerMessage
import com.fridgeboard.sync.SyncEngine
import com.fridgeboard.sync.Transport
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respondError
import io.ktor.client.plugins.websocket.WebSockets
import io.ktor.http.HttpStatusCode
import io.ktor.server.routing.routing
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.websocket.WebSockets as ServerWebSockets
import io.ktor.server.websocket.webSocket
import io.ktor.websocket.send
import kotlinx.serialization.json.Json

fun boardRepositoryWithoutServer(
    syncEngine: SyncEngine = SyncEngine(clientId = "test-phone", transport = RecordingTransport()),
    houseRepository: HouseRepository = houseRepositoryAnswering { respondJson(HttpStatusCode.NotFound, "") },
    boardDao: BoardDao = InMemoryBoardDao(),
): BoardRepository {
    val unreachableServer = HttpClient(MockEngine { respondError(HttpStatusCode.ServiceUnavailable) })
    return BoardRepository(
        WebSocketTransport(unreachableServer),
        houseRepository,
        BoardLocalDataSource(boardDao),
        syncEngine,
    )
}

// The test server answers the phone with this error and closes the connection.
suspend fun ApplicationTestBuilder.boardRepositoryRefusedWith(errorCode: ProtocolErrorCode): BoardRepository {
    install(ServerWebSockets)
    routing {
        webSocket("/ws") {
            send(Json.encodeToString<ServerMessage>(ServerMessage.Error(errorCode)))
        }
    }
    val client = createClient {
        install(WebSockets)
    }
    return BoardRepository(
        WebSocketTransport(client),
        joinedHouseRepository(leaveStatus = HttpStatusCode.NoContent),
        BoardLocalDataSource(InMemoryBoardDao()),
        SyncEngine(clientId = "test-phone", transport = RecordingTransport()),
    )
}

// Stands in for the connection, so tests can see what the phone would send to the server.
class RecordingTransport : Transport {
    val sentMessages = mutableListOf<ClientMessage>()

    override fun send(message: ClientMessage) {
        sentMessages.add(message)
    }
}
