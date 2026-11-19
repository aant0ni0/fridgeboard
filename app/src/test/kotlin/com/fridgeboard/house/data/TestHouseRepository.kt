package com.fridgeboard.house.data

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
import java.io.File
import kotlinx.coroutines.test.TestScope

fun TestScope.houseRepositoryAnswering(
    folder: File,
    answer: suspend MockRequestHandleScope.(HttpRequestData) -> HttpResponseData,
): HouseRepository {
    val httpClient = HttpClient(MockEngine(answer)) {
        install(ContentNegotiation) {
            json()
        }
    }
    val file = File(folder, MEMBERSHIP_FILE_NAME)
    val dataStore = createMembershipDataStore(MembershipSerializer, file, backgroundScope.coroutineContext)
    return HouseRepository(HouseRemoteDataSource(httpClient), HouseLocalDataSource(dataStore))
}

fun MockRequestHandleScope.respondJson(status: HttpStatusCode, json: String): HttpResponseData = respond(
    content = json,
    status = status,
    headers = headersOf(HttpHeaders.ContentType, "application/json"),
)
