package com.fridgeboard.board.data

import com.fridgeboard.house.data.houseRepositoryAnswering
import com.fridgeboard.house.data.respondJson
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respondError
import io.ktor.http.HttpStatusCode
import java.io.File
import kotlinx.coroutines.test.TestScope

fun TestScope.boardRepositoryWithoutServer(folder: File): BoardRepository {
    val houseRepository = houseRepositoryAnswering(folder) {
        respondJson(HttpStatusCode.NotFound, "")
    }
    val unreachableServer = HttpClient(MockEngine { respondError(HttpStatusCode.ServiceUnavailable) })
    return BoardRepository(
        WebSocketTransport(unreachableServer),
        houseRepository,
        BoardLocalDataSource(InMemoryBoardDao()),
    )
}
