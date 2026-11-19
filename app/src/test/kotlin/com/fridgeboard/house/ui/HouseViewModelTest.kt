package com.fridgeboard.house.ui

import com.fridgeboard.R
import com.fridgeboard.house.data.houseRepositoryAnswering
import com.fridgeboard.house.data.respondJson
import com.fridgeboard.shared.protocol.JoinHouseResponse
import io.ktor.http.HttpStatusCode
import java.io.File
import java.io.IOException
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.serialization.json.Json
import org.junit.jupiter.api.io.TempDir

@OptIn(ExperimentalCoroutinesApi::class)
class HouseViewModelTest {
    @TempDir
    lateinit var folder: File

    private val joinedHouse =
        JoinHouseResponse(houseId = "house", memberId = "ben", inviteCode = "ABCD2345", token = "t")

    @BeforeTest
    fun useTestMainDispatcher() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @AfterTest
    fun restoreMainDispatcher() {
        Dispatchers.resetMain()
    }

    @Test
    fun `joining a house saves the membership and shows no message`() = runTest {
        val repository = houseRepositoryAnswering(folder) {
            respondJson(HttpStatusCode.OK, Json.encodeToString(joinedHouse))
        }
        val viewModel = HouseViewModel(repository)

        viewModel.joinHouse(inviteCode = "ABCD2345", displayName = "Ben")

        val finalState = viewModel.uiState.first { state -> !state.isSending }
        assertNull(finalState.messageId)
        assertNotNull(repository.membership.first())
    }

    @Test
    fun `wrong invite code shows that no house uses it`() = runTest {
        val repository = houseRepositoryAnswering(folder) {
            respondJson(HttpStatusCode.NotFound, "")
        }
        val viewModel = HouseViewModel(repository)

        viewModel.joinHouse(inviteCode = "AAAAAAAA", displayName = "Ben")

        val finalState = viewModel.uiState.first { state -> !state.isSending }
        assertEquals(R.string.error_invite_code_not_found, finalState.messageId)
    }

    @Test
    fun `cleared message is gone`() = runTest {
        val repository = houseRepositoryAnswering(folder) {
            respondJson(HttpStatusCode.NotFound, "")
        }
        val viewModel = HouseViewModel(repository)
        viewModel.joinHouse(inviteCode = "AAAAAAAA", displayName = "Ben")
        viewModel.uiState.first { state -> state.messageId != null }

        viewModel.clearMessage()

        assertNull(viewModel.uiState.value.messageId)
    }

    @Test
    fun `missing network shows that the server cannot be reached`() = runTest {
        val repository = houseRepositoryAnswering(folder) {
            throw IOException("Network is unreachable")
        }
        val viewModel = HouseViewModel(repository)

        viewModel.createHouse(houseName = "Flat", displayName = "Anna")

        val finalState = viewModel.uiState.first { state -> !state.isSending }
        assertEquals(R.string.error_no_connection, finalState.messageId)
    }

    @Test
    fun `second tap while sending sends nothing`() = runTest {
        val serverCanAnswer = CompletableDeferred<Unit>()
        var requestCount = 0
        val repository = houseRepositoryAnswering(folder) {
            requestCount++
            serverCanAnswer.await()
            respondJson(HttpStatusCode.OK, Json.encodeToString(joinedHouse))
        }
        val viewModel = HouseViewModel(repository)

        viewModel.joinHouse(inviteCode = "ABCD2345", displayName = "Ben")
        viewModel.joinHouse(inviteCode = "ABCD2345", displayName = "Ben")

        assertTrue(viewModel.uiState.value.isSending)
        serverCanAnswer.complete(Unit)
        viewModel.uiState.first { state -> !state.isSending }
        assertEquals(1, requestCount)
    }
}
