package com.fridgeboard.board.ui

import androidx.compose.ui.geometry.Offset
import androidx.lifecycle.viewModelScope
import com.fridgeboard.R
import com.fridgeboard.board.data.BoardRepository
import com.fridgeboard.board.data.ConnectionState
import com.fridgeboard.board.data.boardRepositoryWithoutServer
import com.fridgeboard.shared.board.BoardRules
import com.fridgeboard.shared.board.CardColor
import java.io.File
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.io.TempDir

@OptIn(ExperimentalCoroutinesApi::class)
class BoardViewModelTest {
    @TempDir
    lateinit var folder: File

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
    fun `new cards never land on the same spot even past the corner of the board`() = runTest {
        val viewModel = startedViewModel()

        repeat(30) {
            viewModel.addCard(visibleCenter)
        }

        val cards = viewModel.uiState.value.cards
        val spots = cards.map { card -> Offset(card.x, card.y) }
        assertEquals(cards.size, spots.distinct().size)
    }

    @Test
    fun `moved card is drawn on top`() = runTest {
        val viewModel = startedViewModel()
        viewModel.addCard(visibleCenter)
        viewModel.addCard(visibleCenter)
        val bottomCard = viewModel.uiState.value.cards.first()

        viewModel.startMovingCard(bottomCard.id)
        viewModel.moveCard(bottomCard.id, x = 10f, y = 20f)

        val topCard = viewModel.uiState.value.cards.last()
        assertEquals(bottomCard.id, topCard.id)
        assertEquals(10f, topCard.x)
        assertEquals(20f, topCard.y)
    }

    @Test
    fun `card dropped without its lock stays where it was`() = runTest {
        val viewModel = startedViewModel()
        viewModel.addCard(visibleCenter)
        val card = viewModel.uiState.value.cards.first()

        viewModel.moveCard(card.id, x = 10f, y = 20f)

        assertEquals(card, viewModel.uiState.value.cards.first())
    }

    @Test
    fun `dropped card gives its lock back`() = runTest {
        val boardRepository = boardRepositoryWithoutServer(folder)
        val viewModel = startedViewModel(boardRepository)
        viewModel.addCard(visibleCenter)
        val card = viewModel.uiState.value.cards.first()
        viewModel.startMovingCard(card.id)
        assertTrue(boardRepository.hasRequestedLock(card.id))

        viewModel.moveCard(card.id, x = 10f, y = 20f)

        assertFalse(boardRepository.hasRequestedLock(card.id))
    }

    @Test
    fun `cancelled move gives the lock back`() = runTest {
        val boardRepository = boardRepositoryWithoutServer(folder)
        val viewModel = startedViewModel(boardRepository)
        viewModel.addCard(visibleCenter)
        val card = viewModel.uiState.value.cards.first()
        viewModel.startMovingCard(card.id)

        viewModel.cancelMovingCard(card.id)

        assertFalse(boardRepository.hasRequestedLock(card.id))
    }

    @Test
    fun `opened card holds its lock until it is closed`() = runTest {
        val boardRepository = boardRepositoryWithoutServer(folder)
        val viewModel = startedViewModel(boardRepository)
        viewModel.addCard(visibleCenter)
        val card = viewModel.uiState.value.cards.first()

        viewModel.openCard(card.id)
        assertTrue(boardRepository.hasRequestedLock(card.id))

        viewModel.closeCardAndSaveText(newText = "")
        assertFalse(boardRepository.hasRequestedLock(card.id))
    }

    @Test
    fun `full fridge shows a message until it is shown`() = runTest {
        val viewModel = startedViewModel()
        while (viewModel.uiState.value.cards.size < BoardRules.MAX_CARDS) {
            viewModel.addCard(visibleCenter)
        }

        viewModel.addCard(visibleCenter)

        assertEquals(BoardRules.MAX_CARDS, viewModel.uiState.value.cards.size)
        assertEquals(R.string.fridge_full, viewModel.uiState.value.message?.textId)
        viewModel.messageShown()
        assertNull(viewModel.uiState.value.message?.textId)
    }

    @Test
    fun `tapped card is opened`() = runTest {
        val viewModel = startedViewModel()
        viewModel.addCard(visibleCenter)
        val card = viewModel.uiState.value.cards.first()

        viewModel.openCard(card.id)

        assertEquals(card, viewModel.uiState.value.openCard)
    }

    @Test
    fun `closing a card saves its new text`() = runTest {
        val viewModel = startedViewModel()
        viewModel.addCard(visibleCenter)
        val card = viewModel.uiState.value.cards.first()
        viewModel.openCard(card.id)

        viewModel.closeCardAndSaveText(newText = "Buy eggs")

        assertNull(viewModel.uiState.value.openCard)
        val savedCard = viewModel.uiState.value.cards.first { boardCard -> boardCard.id == card.id }
        assertEquals("Buy eggs", savedCard.text)
    }

    @Test
    fun `cards added one after another get different colors`() = runTest {
        val viewModel = startedViewModel()

        viewModel.addCard(Offset(500f, 800f))
        viewModel.addCard(Offset(500f, 800f))

        val newestCards = viewModel.uiState.value.cards.takeLast(2)
        assertNotEquals(newestCards[0].color, newestCards[1].color)
    }

    @Test
    fun `open card gets the chosen color and stays open`() = runTest {
        val viewModel = startedViewModel()
        viewModel.addCard(visibleCenter)
        val card = viewModel.uiState.value.cards.first()
        viewModel.openCard(card.id)

        viewModel.changeOpenCardColor(CardColor.GREEN)

        assertEquals(CardColor.GREEN, viewModel.uiState.value.openCard?.color)
    }

    @Test
    fun `deleted card is closed and removed from the board`() = runTest {
        val viewModel = startedViewModel()
        viewModel.addCard(visibleCenter)
        val card = viewModel.uiState.value.cards.first()
        viewModel.openCard(card.id)

        viewModel.deleteOpenCard()

        assertNull(viewModel.uiState.value.openCard)
        assertTrue(viewModel.uiState.value.cards.none { boardCard -> boardCard.id == card.id })
    }

    @Test
    fun `diagnostics show a change waiting for the server while offline`() = runTest {
        val viewModel = startedViewModel()

        viewModel.addCard(visibleCenter)

        assertEquals(ConnectionState.DISCONNECTED, viewModel.uiState.value.connectionState)
        assertEquals(1, viewModel.uiState.value.syncStatus.pendingMutationCount)
    }

    // uiState is only updated while someone collects it, like the screen does.
    private fun TestScope.startedViewModel(
        boardRepository: BoardRepository = boardRepositoryWithoutServer(folder),
    ): BoardViewModel {
        val viewModel = BoardViewModel(boardRepository)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            try {
                viewModel.uiState.collect()
            } finally {
                // Like a closed screen: stops the lock renewal, which would otherwise keep the test clock running.
                viewModel.viewModelScope.cancel()
            }
        }
        return viewModel
    }
}
