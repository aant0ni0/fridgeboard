package com.fridgeboard.house.data

import com.fridgeboard.shared.protocol.JoinHouseResponse
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.serialization.kotlinx.json.json
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.junit.jupiter.api.io.TempDir

class HouseRepositoryTest {
    @TempDir
    lateinit var folder: File

    @Test
    fun `joining a house remembers the membership`() = runTest {
        val joinedHouse = JoinHouseResponse(houseId = "house", memberId = "ben", inviteCode = "ABCD2345", token = "t")
        val repository = repositoryWithServerAnswering(HttpStatusCode.OK, Json.encodeToString(joinedHouse))

        val result = repository.joinHouse(inviteCode = "abcd 2345", displayName = "Ben")

        val expectedMembership = Membership(houseId = "house", memberId = "ben", inviteCode = "ABCD2345", token = "t")
        assertEquals(HouseResult.Success(expectedMembership), result)
        assertEquals(expectedMembership, repository.membership.first())
    }

    @Test
    fun `failed join remembers nothing`() = runTest {
        val repository = repositoryWithServerAnswering(HttpStatusCode.NotFound, "")

        val result = repository.joinHouse(inviteCode = "AAAAAAAA", displayName = "Ben")

        assertEquals(HouseResult.Failure(HouseFailure.INVITE_CODE_NOT_FOUND), result)
        assertNull(repository.membership.first())
    }

    private fun TestScope.repositoryWithServerAnswering(status: HttpStatusCode, json: String): HouseRepository {
        val mockEngine = MockEngine {
            respond(content = json, status = status, headers = headersOf(HttpHeaders.ContentType, "application/json"))
        }
        val httpClient = HttpClient(mockEngine) {
            install(ContentNegotiation) {
                json()
            }
        }
        val file = File(folder, MEMBERSHIP_FILE_NAME)
        val dataStore = createMembershipDataStore(MembershipSerializer, file, backgroundScope.coroutineContext)
        return HouseRepository(HouseRemoteDataSource(httpClient), HouseLocalDataSource(dataStore))
    }
}
