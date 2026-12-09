package com.fridgeboard.server.house.routes

import com.fridgeboard.server.TestDatabase
import com.fridgeboard.server.module
import com.fridgeboard.shared.protocol.CreateHouseRequest
import com.fridgeboard.shared.protocol.CreateHouseResponse
import com.fridgeboard.shared.protocol.ErrorCode
import com.fridgeboard.shared.protocol.ErrorResponse
import com.fridgeboard.shared.protocol.JoinHouseRequest
import com.fridgeboard.shared.protocol.JoinHouseResponse
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import kotlin.test.Test
import kotlin.test.assertEquals

class HouseRoutesTest {
    @Test
    fun `creating a house returns 201 with an invite code and a token`() = testApplication {
        val client = startServer()

        val response = client.post("/api/houses") {
            contentType(ContentType.Application.Json)
            setBody(CreateHouseRequest(houseName = "Flat", displayName = "Anna"))
        }

        assertEquals(HttpStatusCode.Created, response.status)
        val createdHouse = response.body<CreateHouseResponse>()
        assertEquals("Flat", createdHouse.houseName)
        assertEquals(8, createdHouse.inviteCode.length)
        assertEquals(43, createdHouse.token.length)
    }

    @Test
    fun `joining with the invite code returns 200 for the same house`() = testApplication {
        val client = startServer()
        val createdHouse = client.post("/api/houses") {
            contentType(ContentType.Application.Json)
            setBody(CreateHouseRequest(houseName = "Flat", displayName = "Anna"))
        }.body<CreateHouseResponse>()

        val response = client.post("/api/houses/join") {
            contentType(ContentType.Application.Json)
            setBody(JoinHouseRequest(inviteCode = createdHouse.inviteCode, displayName = "Ben"))
        }

        assertEquals(HttpStatusCode.OK, response.status)
        val joinedHouse = response.body<JoinHouseResponse>()
        assertEquals(createdHouse.houseId, joinedHouse.houseId)
        assertEquals("Flat", joinedHouse.houseName)
        assertEquals(createdHouse.inviteCode, joinedHouse.inviteCode)
    }

    @Test
    fun `leaving the house returns 204 and the token stops working`() = testApplication {
        val client = startServer()
        val createdHouse = client.post("/api/houses") {
            contentType(ContentType.Application.Json)
            setBody(CreateHouseRequest(houseName = "Flat", displayName = "Anna"))
        }.body<CreateHouseResponse>()

        val response = client.post("/api/houses/leave") { bearerAuth(createdHouse.token) }
        val secondResponse = client.post("/api/houses/leave") { bearerAuth(createdHouse.token) }

        assertEquals(HttpStatusCode.NoContent, response.status)
        assertEquals(HttpStatusCode.Unauthorized, secondResponse.status)
    }

    @Test
    fun `wrong invite code returns 404`() = testApplication {
        val client = startServer()

        val response = client.post("/api/houses/join") {
            contentType(ContentType.Application.Json)
            setBody(JoinHouseRequest(inviteCode = "AAAAAAAA", displayName = "Ben"))
        }

        assertEquals(HttpStatusCode.NotFound, response.status)
        assertEquals(ErrorCode.INVITE_CODE_NOT_FOUND, response.body<ErrorResponse>().error)
    }

    @Test
    fun `empty display name returns 400`() = testApplication {
        val client = startServer()

        val response = client.post("/api/houses") {
            contentType(ContentType.Application.Json)
            setBody(CreateHouseRequest(houseName = "Flat", displayName = " "))
        }

        assertEquals(HttpStatusCode.BadRequest, response.status)
        assertEquals(ErrorCode.INVALID_REQUEST, response.body<ErrorResponse>().error)
    }

    @Test
    fun `broken request body returns 400`() = testApplication {
        val client = startServer()

        val response = client.post("/api/houses") {
            contentType(ContentType.Application.Json)
            setBody("""{ "houseName": "Flat" }""")
        }

        assertEquals(HttpStatusCode.BadRequest, response.status)
        assertEquals(ErrorCode.INVALID_REQUEST, response.body<ErrorResponse>().error)
    }

    @Test
    fun `sixth join attempt within a minute returns 429`() = testApplication {
        val client = startServer()
        repeat(5) {
            client.post("/api/houses/join") {
                contentType(ContentType.Application.Json)
                setBody(JoinHouseRequest(inviteCode = "AAAAAAAA", displayName = "Ben"))
            }
        }

        val response = client.post("/api/houses/join") {
            contentType(ContentType.Application.Json)
            setBody(JoinHouseRequest(inviteCode = "AAAAAAAA", displayName = "Ben"))
        }

        assertEquals(HttpStatusCode.TooManyRequests, response.status)
        assertEquals(ErrorCode.TOO_MANY_REQUESTS, response.body<ErrorResponse>().error)
    }

    @Test
    fun `wrong codes from one phone do not block joining from another phone`() = testApplication {
        val client = startServer()
        repeat(6) {
            client.joinWithWrongCode(forwardedFor = "203.0.113.1")
        }

        val response = client.joinWithWrongCode(forwardedFor = "203.0.113.2")

        assertEquals(HttpStatusCode.NotFound, response.status)
    }

    @Test
    fun `a made-up address in front of the proxy's entry does not reset the limit`() = testApplication {
        val client = startServer()
        repeat(5) { attempt ->
            client.joinWithWrongCode(forwardedFor = "10.0.0.$attempt, 203.0.113.1")
        }

        val response = client.joinWithWrongCode(forwardedFor = "10.0.0.99, 203.0.113.1")

        assertEquals(HttpStatusCode.TooManyRequests, response.status)
    }

    @Test
    fun `too large request body returns 413`() = testApplication {
        val client = startServer()
        val hugeName = "a".repeat(100_000)

        val response = client.post("/api/houses") {
            contentType(ContentType.Application.Json)
            setBody(CreateHouseRequest(houseName = hugeName, displayName = "Anna"))
        }

        assertEquals(HttpStatusCode.PayloadTooLarge, response.status)
        assertEquals(ErrorCode.REQUEST_TOO_LARGE, response.body<ErrorResponse>().error)
    }

    private suspend fun HttpClient.joinWithWrongCode(forwardedFor: String): HttpResponse = post("/api/houses/join") {
        header("X-Forwarded-For", forwardedFor)
        contentType(ContentType.Application.Json)
        setBody(JoinHouseRequest(inviteCode = "AAAAAAAA", displayName = "Ben"))
    }

    private fun ApplicationTestBuilder.startServer(): HttpClient {
        application { module(TestDatabase.settings) }
        return createClient {
            install(ContentNegotiation) {
                json()
            }
        }
    }
}
