package com.fridgeboard

import com.fridgeboard.board.data.boardRepositoryRefusedWith
import com.fridgeboard.board.data.boardRepositoryWithoutServer
import com.fridgeboard.house.data.houseRepositoryAnswering
import com.fridgeboard.house.data.respondJson
import com.fridgeboard.shared.protocol.JoinHouseResponse
import com.fridgeboard.shared.protocol.ProtocolErrorCode
import io.ktor.http.HttpStatusCode
import io.ktor.server.testing.testApplication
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

@OptIn(ExperimentalCoroutinesApi::class)
class MainViewModelTest {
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
        val repository = houseRepositoryAnswering { respondJson(HttpStatusCode.NotFound, "") }
        val viewModel = MainViewModel(repository, boardRepositoryWithoutServer(houseRepository = repository))
        backgroundScope.launch { viewModel.uiState.collect() }

        val state = viewModel.uiState.first { state -> state != MainUiState.Loading }

        assertEquals(MainUiState.NoHouse, state)
    }

    @Test
    fun `phone in a house shows the board`() = runTest {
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
        val viewModel = MainViewModel(repository, boardRepositoryWithoutServer(houseRepository = repository))
        backgroundScope.launch { viewModel.uiState.collect() }

        repository.joinHouse(inviteCode = "ABCD2345", displayName = "Ben")

        val state = viewModel.uiState.first { state -> state is MainUiState.InHouse }
        assertEquals(MainUiState.InHouse, state)
    }

    @Test
    fun `app the server refuses as too old shows only the update screen`() = testApplication {
        val houseRepository = houseRepositoryAnswering { respondJson(HttpStatusCode.NotFound, "") }
        val boardRepository = boardRepositoryRefusedWith(ProtocolErrorCode.UPDATE_REQUIRED)
        val viewModel = MainViewModel(houseRepository, boardRepository)

        boardRepository.connectAndWaitUntilClosed()

        val state = viewModel.uiState.first { state -> state != MainUiState.Loading }
        assertEquals(MainUiState.UpdateRequired, state)
    }
}
