package com.fridgeboard

import com.fridgeboard.house.data.houseRepositoryAnswering
import com.fridgeboard.house.data.respondJson
import com.fridgeboard.shared.protocol.JoinHouseResponse
import io.ktor.http.HttpStatusCode
import java.io.File
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.serialization.json.Json
import org.junit.jupiter.api.io.TempDir

@OptIn(ExperimentalCoroutinesApi::class)
class MainViewModelTest {
    @TempDir
    lateinit var folder: File

    @BeforeTest
    fun useTestMainDispatcher() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @AfterTest
    fun restoreMainDispatcher() {
        Dispatchers.resetMain()
    }

    @Test
    fun `phone without a house shows the house screen`() = runTest {
        val repository = houseRepositoryAnswering(folder) { respondJson(HttpStatusCode.NotFound, "") }
        val viewModel = MainViewModel(repository)
        backgroundScope.launch { viewModel.uiState.collect() }

        val state = viewModel.uiState.first { state -> state != MainUiState.Loading }

        assertEquals(MainUiState.NoHouse, state)
    }

    @Test
    fun `phone in a house shows the board with the invite code`() = runTest {
        val joinedHouse = JoinHouseResponse(houseId = "house", memberId = "ben", inviteCode = "ABCD2345", token = "t")
        val repository = houseRepositoryAnswering(folder) {
            respondJson(HttpStatusCode.OK, Json.encodeToString(joinedHouse))
        }
        val viewModel = MainViewModel(repository)
        backgroundScope.launch { viewModel.uiState.collect() }

        repository.joinHouse(inviteCode = "ABCD2345", displayName = "Ben")

        val state = viewModel.uiState.first { state -> state is MainUiState.InHouse }
        assertEquals(MainUiState.InHouse(inviteCode = "ABCD2345"), state)
    }
}
