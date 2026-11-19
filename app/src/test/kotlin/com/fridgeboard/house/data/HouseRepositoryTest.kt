package com.fridgeboard.house.data

import com.fridgeboard.shared.protocol.JoinHouseResponse
import io.ktor.http.HttpStatusCode
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.junit.jupiter.api.io.TempDir

class HouseRepositoryTest {
    @TempDir
    lateinit var folder: File

    @Test
    fun `joining a house remembers the membership`() = runTest {
        val joinedHouse = JoinHouseResponse(houseId = "house", memberId = "ben", inviteCode = "ABCD2345", token = "t")
        val repository = houseRepositoryAnswering(folder) {
            respondJson(HttpStatusCode.OK, Json.encodeToString(joinedHouse))
        }

        val result = repository.joinHouse(inviteCode = "abcd 2345", displayName = "Ben")

        val expectedMembership = Membership(houseId = "house", memberId = "ben", inviteCode = "ABCD2345", token = "t")
        assertEquals(HouseResult.Success(expectedMembership), result)
        assertEquals(expectedMembership, repository.membership.first())
    }

    @Test
    fun `failed join remembers nothing`() = runTest {
        val repository = houseRepositoryAnswering(folder) {
            respondJson(HttpStatusCode.NotFound, "")
        }

        val result = repository.joinHouse(inviteCode = "AAAAAAAA", displayName = "Ben")

        assertEquals(HouseResult.Failure(HouseFailure.INVITE_CODE_NOT_FOUND), result)
        assertNull(repository.membership.first())
    }
}
