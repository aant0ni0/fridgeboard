package com.fridgeboard.house.data

import androidx.datastore.core.DataStore
import com.fridgeboard.di.ServerAnswerJson
import com.fridgeboard.shared.protocol.JoinHouseResponse
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.json.Json

fun houseRepositoryAnswering(
    answer: suspend MockRequestHandleScope.(HttpRequestData) -> HttpResponseData,
): HouseRepository {
    val httpClient = HttpClient(MockEngine(answer)) {
        install(ContentNegotiation) {
            json(ServerAnswerJson)
        }
    }
    val dataStore = InMemoryDataStore<Membership?>(null)
    return HouseRepository(HouseRemoteDataSource(httpClient), HouseLocalDataSource(dataStore))
}

fun MockRequestHandleScope.respondJson(status: HttpStatusCode, json: String): HttpResponseData = respond(
    content = json,
    status = status,
    headers = headersOf(HttpHeaders.ContentType, "application/json"),
)

// A house the phone has joined; leaving it gets the given answer from the server.
suspend fun joinedHouseRepository(leaveStatus: HttpStatusCode): HouseRepository {
    val joinedHouse =
        JoinHouseResponse(houseId = "house", houseName = "Flat", memberId = "ben", inviteCode = "ABCD2345", token = "t")
    val houseRepository = houseRepositoryAnswering { request ->
        if (request.url.encodedPath == "/api/houses/leave") {
            respondJson(leaveStatus, "")
        } else {
            respondJson(HttpStatusCode.OK, Json.encodeToString(joinedHouse))
        }
    }
    houseRepository.joinHouse(inviteCode = "ABCD2345", displayName = "Ben")
    return houseRepository
}

// The file-based DataStore is tested in HouseLocalDataSourceTest; the other tests keep the membership in memory,
// which also works on Windows, where the file cannot be replaced while it exists.
class InMemoryDataStore<Value>(initialValue: Value) : DataStore<Value> {
    private val value = MutableStateFlow(initialValue)
    override val data: StateFlow<Value> = value

    override suspend fun updateData(transform: suspend (t: Value) -> Value): Value {
        val newValue = transform(value.value)
        value.value = newValue
        return newValue
    }
}
