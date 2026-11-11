package com.fridgeboard.board.ui

import androidx.compose.ui.geometry.Offset
import com.fridgeboard.R
import com.fridgeboard.board.data.BoardRepository
import com.fridgeboard.shared.board.BoardRules
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain

@OptIn(ExperimentalCoroutinesApi::class)
class BoardViewModelTest {
    private val visibleCenter = Offset(x = 500f, y = 800f)

    @BeforeTest
    fun useTestMainDispatcher() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @AfterTest
    fun restoreMainDispatcher() {
        Dispatchers.resetMain()
    }

    @Test
    fun `new card appears in the middle of the visible part of the board`() = runTest {
        val viewModel = startedViewModel()

        viewModel.addCard(visibleCenter)

        val newCard = viewModel.uiState.value.cards.last()
        assertEquals(400f, newCard.x)
        assertEquals(700f, newCard.y)
    }

    @Test
    fun `second new card is shifted so it does not hide the first one`() = runTest {
        val viewModel = startedViewModel()

        viewModel.addCard(visibleCenter)
        viewModel.addCard(visibleCenter)

        val secondCard = viewModel.uiState.value.cards.last()
        assertEquals(430f, secondCard.x)
        assertEquals(730f, secondCard.y)
    }

    @Test
    fun `moved card is drawn on top`() = runTest {
        val viewModel = startedViewModel()
        val bottomCard = viewModel.uiState.value.cards.first()

        viewModel.moveCard(bottomCard.id, x = 10f, y = 20f)

        val topCard = viewModel.uiState.value.cards.last()
        assertEquals(bottomCard.id, topCard.id)
        assertEquals(10f, topCard.x)
        assertEquals(20f, topCard.y)
    }

    @Test
    fun `full fridge shows a message until it is shown`() = runTest {
        val viewModel = startedViewModel()
        while (viewModel.uiState.value.cards.size < BoardRules.MAX_CARDS) {
            viewModel.addCard(visibleCenter)
        }

        viewModel.addCard(visibleCenter)

        assertEquals(BoardRules.MAX_CARDS, viewModel.uiState.value.cards.size)
        assertEquals(R.string.fridge_full, viewModel.uiState.value.messageId)
        viewModel.messageShown()
        assertNull(viewModel.uiState.value.messageId)
    }

    // uiState is only updated while someone collects it, like the screen does.
    private fun TestScope.startedViewModel(): BoardViewModel {
        val viewModel = BoardViewModel(BoardRepository())
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.uiState.collect()
        }
        return viewModel
    }
}
