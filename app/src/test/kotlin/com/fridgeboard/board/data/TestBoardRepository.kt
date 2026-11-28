package com.fridgeboard.board.data

import com.fridgeboard.house.data.HouseRepository
import com.fridgeboard.house.data.houseRepositoryAnswering
import com.fridgeboard.house.data.respondJson
import com.fridgeboard.shared.protocol.ClientMessage
import com.fridgeboard.sync.SyncEngine
import com.fridgeboard.sync.Transport
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respondError
import io.ktor.http.HttpStatusCode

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

// Stands in for the connection, so tests can see what the phone would send to the server.
class RecordingTransport : Transport {
    val sentMessages = mutableListOf<ClientMessage>()

    override fun send(message: ClientMessage) {
        sentMessages.add(message)
    }
}
