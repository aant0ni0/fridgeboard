package com.fridgeboard.house.data

import com.fridgeboard.shared.protocol.JoinHouseResponse
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json

class HouseRepositoryTest {
    @Test
    fun `joining a house remembers the membership`() = runTest {
        val joinedHouse =
            JoinHouseResponse(
                houseId = "house",
                houseName = "Flat",
                memberId = "ben",
                inviteCode = "ABCD2345",
                token = "t",
            )
        val repository = houseRepositoryAnswering {
            respondJson(HttpStatusCode.OK, Json.encodeToString(joinedHouse))
        }

        val result = repository.joinHouse(inviteCode = "abcd 2345", displayName = "Ben")

        val expectedMembership = Membership(
            houseId = "house",
            memberId = "ben",
            inviteCode = "ABCD2345",
            token = "t",
            houseName = "Flat",
        )
        assertEquals(HouseResult.Success(expectedMembership), result)
        assertEquals(expectedMembership, repository.membership.first())
    }

    @Test
    fun `failed join remembers nothing`() = runTest {
        val repository = houseRepositoryAnswering {
            respondJson(HttpStatusCode.NotFound, "")
        }

        val result = repository.joinHouse(inviteCode = "AAAAAAAA", displayName = "Ben")

        assertEquals(HouseResult.Failure(HouseFailure.INVITE_CODE_NOT_FOUND), result)
        assertNull(repository.membership.first())
    }

    @Test
    fun `leaving sends the token and then forgets the membership`() = runTest {
        var leaveAuthorization: String? = null
        val repository = houseRepositoryAnswering { request ->
            if (request.url.encodedPath == "/api/houses/leave") {
                leaveAuthorization = request.headers[HttpHeaders.Authorization]
                respondJson(HttpStatusCode.NoContent, "")
            } else {
                respondJson(HttpStatusCode.OK, Json.encodeToString(joinedHouse))
            }
        }
        repository.joinHouse(inviteCode = "ABCD2345", displayName = "Ben")

        val result = repository.leaveHouse()

        assertEquals(HouseResult.Success(Unit), result)
        assertEquals("Bearer t", leaveAuthorization)
        assertNull(repository.membership.first())
    }

    @Test
    fun `token the server no longer knows counts as having left`() = runTest {
        val repository = houseRepositoryAnswering { request ->
            if (request.url.encodedPath == "/api/houses/leave") {
                respondJson(HttpStatusCode.Unauthorized, "")
            } else {
                respondJson(HttpStatusCode.OK, Json.encodeToString(joinedHouse))
            }
        }
        repository.joinHouse(inviteCode = "ABCD2345", displayName = "Ben")

        val result = repository.leaveHouse()

        assertEquals(HouseResult.Success(Unit), result)
        assertNull(repository.membership.first())
    }

    @Test
    fun `failed leave keeps the membership`() = runTest {
        val repository = houseRepositoryAnswering { request ->
            if (request.url.encodedPath == "/api/houses/leave") {
                respondJson(HttpStatusCode.InternalServerError, "")
            } else {
                respondJson(HttpStatusCode.OK, Json.encodeToString(joinedHouse))
            }
        }
        repository.joinHouse(inviteCode = "ABCD2345", displayName = "Ben")

        val result = repository.leaveHouse()

        assertEquals(HouseResult.Failure(HouseFailure.SERVER_ERROR), result)
        assertNotNull(repository.membership.first())
    }

    private val joinedHouse =
        JoinHouseResponse(houseId = "house", houseName = "Flat", memberId = "ben", inviteCode = "ABCD2345", token = "t")
}
