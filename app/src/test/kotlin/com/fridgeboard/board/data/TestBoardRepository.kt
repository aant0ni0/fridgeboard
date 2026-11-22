package com.fridgeboard.board.data

import com.fridgeboard.house.data.houseRepositoryAnswering
import com.fridgeboard.house.data.respondJson
import com.fridgeboard.shared.protocol.ClientMessage
import com.fridgeboard.sync.SyncEngine
import com.fridgeboard.sync.Transport
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respondError
import io.ktor.http.HttpStatusCode
import java.io.File
import kotlinx.coroutines.test.TestScope

fun TestScope.boardRepositoryWithoutServer(
    folder: File,
    syncEngine: SyncEngine = SyncEngine(clientId = "test-phone", transport = RecordingTransport()),
): BoardRepository {
    val houseRepository = houseRepositoryAnswering(folder) {
        respondJson(HttpStatusCode.NotFound, "")
    }
    val unreachableServer = HttpClient(MockEngine { respondError(HttpStatusCode.ServiceUnavailable) })
    return BoardRepository(
        WebSocketTransport(unreachableServer),
        houseRepository,
        BoardLocalDataSource(InMemoryBoardDao()),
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
