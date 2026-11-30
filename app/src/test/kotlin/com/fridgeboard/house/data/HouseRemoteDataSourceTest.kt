package com.fridgeboard.house.data

import com.fridgeboard.di.ServerAnswerJson
import com.fridgeboard.shared.protocol.CreateHouseResponse
import com.fridgeboard.shared.protocol.JoinHouseResponse
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.serialization.kotlinx.json.json
import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json

class HouseRemoteDataSourceTest {
    @Test
    fun `created house comes back with its invite code`() = runTest {
        val createdHouse =
            CreateHouseResponse(
                houseId = "house",
                houseName = "Flat",
                memberId = "anna",
                inviteCode = "ABCD2345",
                token = "t",
            )
        var sentRequest: HttpRequestData? = null
        val dataSource = dataSourceAnswering { request ->
            sentRequest = request
            respondJson(HttpStatusCode.Created, Json.encodeToString(createdHouse))
        }

        val result = dataSource.createHouse(houseName = "Flat", displayName = "Anna")

        assertEquals(HouseResult.Success(createdHouse), result)
        assertEquals(HttpMethod.Post, sentRequest?.method)
        assertEquals("/api/houses", sentRequest?.url?.encodedPath)
        val sentBody = sentRequest?.body?.toByteArray()?.decodeToString().orEmpty()
        assertTrue("\"houseName\":\"Flat\"" in sentBody)
    }

    @Test
    fun `joined house comes back with a token`() = runTest {
        val joinedHouse =
            JoinHouseResponse(
                houseId = "house",
                houseName = "Flat",
                memberId = "ben",
                inviteCode = "ABCD2345",
                token = "t",
            )
        val dataSource = dataSourceAnswering {
            respondJson(HttpStatusCode.OK, Json.encodeToString(joinedHouse))
        }

        val result = dataSource.joinHouse(inviteCode = "ABCD2345", displayName = "Ben")

        assertEquals(HouseResult.Success(joinedHouse), result)
    }

    @Test
    fun `field added by a newer server is ignored`() = runTest {
        val answerWithNewField =
            """{"houseId":"house","houseName":"Flat","memberId":"ben","inviteCode":"ABCD2345","token":"t","newField":1}"""
        val dataSource = dataSourceAnswering {
            respondJson(HttpStatusCode.OK, answerWithNewField)
        }

        val result = dataSource.joinHouse(inviteCode = "ABCD2345", displayName = "Ben")

        val expectedHouse =
            JoinHouseResponse(
                houseId = "house",
                houseName = "Flat",
                memberId = "ben",
                inviteCode = "ABCD2345",
                token = "t",
            )
        assertEquals(HouseResult.Success(expectedHouse), result)
    }

    @Test
    fun `error statuses become clear failures`() = runTest {
        assertEquals(HouseFailure.INVALID_NAME, joinFailureFor(HttpStatusCode.BadRequest))
        assertEquals(HouseFailure.INVITE_CODE_NOT_FOUND, joinFailureFor(HttpStatusCode.NotFound))
        assertEquals(HouseFailure.TOO_MANY_ATTEMPTS, joinFailureFor(HttpStatusCode.TooManyRequests))
        assertEquals(HouseFailure.SERVER_ERROR, joinFailureFor(HttpStatusCode.InternalServerError))
        assertEquals(HouseFailure.SERVER_ERROR, joinFailureFor(HttpStatusCode.BadGateway))
    }

    @Test
    fun `web page instead of an answer is a server error`() = runTest {
        val dataSource = dataSourceAnswering {
            respond(
                content = "<html>Log in to the hotel Wi-Fi</html>",
                status = HttpStatusCode.OK,
                headers = headersOf(HttpHeaders.ContentType, "text/html"),
            )
        }

        val result = dataSource.createHouse(houseName = "Flat", displayName = "Anna")

        assertEquals(HouseResult.Failure(HouseFailure.SERVER_ERROR), result)
    }

    @Test
    fun `broken answer is a server error`() = runTest {
        val dataSource = dataSourceAnswering {
            respondJson(HttpStatusCode.OK, """{ "houseId": """)
        }

        val result = dataSource.createHouse(houseName = "Flat", displayName = "Anna")

        assertEquals(HouseResult.Failure(HouseFailure.SERVER_ERROR), result)
    }

    @Test
    fun `server that cannot be reached means no connection`() = runTest {
        val dataSource = dataSourceAnswering {
            throw IOException("Network is unreachable")
        }

        val result = dataSource.createHouse(houseName = "Flat", displayName = "Anna")

        assertEquals(HouseResult.Failure(HouseFailure.NO_CONNECTION), result)
    }

    private suspend fun joinFailureFor(status: HttpStatusCode): HouseFailure? {
        val dataSource = dataSourceAnswering {
            respond(content = "", status = status)
        }

        val result = dataSource.joinHouse(inviteCode = "ABCD2345", displayName = "Ben")

        return (result as? HouseResult.Failure)?.reason
    }

    private fun dataSourceAnswering(
        answer: suspend MockRequestHandleScope.(HttpRequestData) -> HttpResponseData,
    ): HouseRemoteDataSource {
        val httpClient = HttpClient(MockEngine(answer)) {
            install(ContentNegotiation) {
                json(ServerAnswerJson)
            }
        }
        return HouseRemoteDataSource(httpClient)
    }
}
