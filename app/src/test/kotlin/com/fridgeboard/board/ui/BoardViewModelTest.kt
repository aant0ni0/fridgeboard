package com.fridgeboard.board.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.fridgeboard.R
import com.fridgeboard.board.data.BoardRepository
import com.fridgeboard.board.data.ConnectionState
import com.fridgeboard.board.data.RecordingTransport
import com.fridgeboard.board.data.boardRepositoryWithoutServer
import com.fridgeboard.house.data.HouseRepository
import com.fridgeboard.house.data.houseRepositoryAnswering
import com.fridgeboard.house.data.joinedHouseRepository
import com.fridgeboard.house.data.respondJson
import com.fridgeboard.shared.board.BoardOperation
import com.fridgeboard.shared.board.BoardRules
import com.fridgeboard.shared.board.CardColor
import com.fridgeboard.shared.board.CardType
import com.fridgeboard.shared.board.RejectionReason
import com.fridgeboard.shared.board.StrokeColor
import com.fridgeboard.shared.board.StrokePoint
import com.fridgeboard.shared.board.sortKeyAfter
import com.fridgeboard.shared.protocol.ClientMessage
import com.fridgeboard.shared.protocol.LockPurpose
import com.fridgeboard.shared.protocol.OnlineMember
import com.fridgeboard.shared.protocol.ServerMessage
import com.fridgeboard.sync.SyncEngine
import io.ktor.http.HttpStatusCode
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain

@OptIn(ExperimentalCoroutinesApi::class)
class BoardViewModelTest {
    private val wholeBoard = Rect(left = 0f, top = 0f, right = 1000f, bottom = 1600f)
    private val transport = RecordingTransport()
    private val syncEngine = SyncEngine(clientId = "anna-phone", transport = transport)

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

        viewModel.addCard(wholeBoard, CardType.TEXT)

        val newCard = viewModel.uiState.value.cards.last()
        assertEquals(400f, newCard.x)
        assertEquals(700f, newCard.y)
    }

    @Test
    fun `second new card lies next to the first one`() = runTest {
        val viewModel = startedViewModel()

        viewModel.addCard(wholeBoard, CardType.TEXT)
        viewModel.addCard(wholeBoard, CardType.TEXT)

        val secondCard = viewModel.uiState.value.cards.last()
        val distanceBetweenCards = Offset(secondCard.x - 400f, secondCard.y - 700f).getDistance()
        assertEquals(220f, distanceBetweenCards)
    }

    @Test
    fun `new cards cover no other card while the visible part has room`() = runTest {
        val viewModel = startedViewModel()

        repeat(10) {
            viewModel.addCard(wholeBoard, CardType.TEXT)
        }

        val cardAreas = viewModel.uiState.value.cards.map { card -> Rect(Offset(card.x, card.y), Size(200f, 200f)) }
        for (cardArea in cardAreas) {
            val coveredAreas = cardAreas.filter { otherArea -> otherArea != cardArea && otherArea.overlaps(cardArea) }
            assertTrue(coveredAreas.isEmpty())
        }
    }

    @Test
    fun `new card stays in the visible part and is shifted when that part is full`() = runTest {
        val viewModel = startedViewModel()
        val roomForOneCard = Rect(left = 400f, top = 700f, right = 600f, bottom = 900f)

        viewModel.addCard(roomForOneCard, CardType.TEXT)
        viewModel.addCard(roomForOneCard, CardType.TEXT)

        val secondCard = viewModel.uiState.value.cards.last()
        assertEquals(430f, secondCard.x)
        assertEquals(730f, secondCard.y)
    }

    @Test
    fun `new cards never land on the same spot even past the corner of the board`() = runTest {
        val viewModel = startedViewModel()

        repeat(30) {
            viewModel.addCard(wholeBoard, CardType.TEXT)
        }

        val cards = viewModel.uiState.value.cards
        val spots = cards.map { card -> Offset(card.x, card.y) }
        assertEquals(cards.size, spots.distinct().size)
    }

    @Test
    fun `moved card is drawn on top`() = runTest {
        val viewModel = startedViewModel()
        viewModel.addCard(wholeBoard, CardType.TEXT)
        viewModel.addCard(wholeBoard, CardType.TEXT)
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
        viewModel.addCard(wholeBoard, CardType.TEXT)
        val card = viewModel.uiState.value.cards.first()

        viewModel.moveCard(card.id, x = 10f, y = 20f)

        assertEquals(card, viewModel.uiState.value.cards.first())
    }

    @Test
    fun `dropped card gives its lock back`() = runTest {
        val boardRepository = boardRepositoryWithoutServer(syncEngine)
        val viewModel = startedViewModel(boardRepository)
        viewModel.addCard(wholeBoard, CardType.TEXT)
        val card = viewModel.uiState.value.cards.first()
        viewModel.startMovingCard(card.id)
        assertTrue(boardRepository.hasRequestedLock(card.id))

        viewModel.moveCard(card.id, x = 10f, y = 20f)

        assertFalse(boardRepository.hasRequestedLock(card.id))
    }

    @Test
    fun `cancelled move gives the lock back`() = runTest {
        val boardRepository = boardRepositoryWithoutServer(syncEngine)
        val viewModel = startedViewModel(boardRepository)
        viewModel.addCard(wholeBoard, CardType.TEXT)
        val card = viewModel.uiState.value.cards.first()
        viewModel.startMovingCard(card.id)

        viewModel.cancelMovingCard(card.id)

        assertFalse(boardRepository.hasRequestedLock(card.id))
    }

    @Test
    fun `opened card holds its lock until it is closed`() = runTest {
        val boardRepository = boardRepositoryWithoutServer(syncEngine)
        val viewModel = startedViewModel(boardRepository)
        viewModel.addCard(wholeBoard, CardType.TEXT)
        val card = viewModel.uiState.value.cards.first()

        openCardWithLock(viewModel, card.id)
        assertTrue(boardRepository.hasRequestedLock(card.id))

        viewModel.closeCardAndSaveText(newText = "")
        assertFalse(boardRepository.hasRequestedLock(card.id))
    }

    @Test
    fun `full fridge shows a message until it is shown`() = runTest {
        val viewModel = startedViewModel()
        while (viewModel.uiState.value.cards.size < BoardRules.MAX_CARDS) {
            viewModel.addCard(wholeBoard, CardType.TEXT)
        }

        viewModel.addCard(wholeBoard, CardType.TEXT)

        assertEquals(BoardRules.MAX_CARDS, viewModel.uiState.value.cards.size)
        assertEquals(R.string.fridge_full, viewModel.uiState.value.message?.textId)
        viewModel.messageShown()
        assertNull(viewModel.uiState.value.message?.textId)
    }

    @Test
    fun `tapped card opens only when the server grants its lock`() = runTest {
        val viewModel = startedViewModel()
        viewModel.addCard(wholeBoard, CardType.TEXT)
        val card = viewModel.uiState.value.cards.first()

        viewModel.openCard(card.id)
        assertNull(viewModel.uiState.value.openCard)

        syncEngine.receive(ServerMessage.LockGranted(card.id, expiresInMilliseconds = 15_000))
        assertEquals(card, viewModel.uiState.value.openCard)
    }

    @Test
    fun `granted lock opens the card in the window that asked when a second window is open`() = runTest {
        val boardRepository = boardRepositoryWithoutServer(syncEngine)
        val firstWindow = startedViewModel(boardRepository)
        val secondWindow = startedViewModel(boardRepository)
        secondWindow.addCard(wholeBoard, CardType.TEXT)
        val card = secondWindow.uiState.value.cards.first()

        secondWindow.openCard(card.id)
        syncEngine.receive(ServerMessage.LockGranted(card.id, expiresInMilliseconds = 15_000))

        assertEquals(card, secondWindow.uiState.value.openCard)
        assertNull(firstWindow.uiState.value.openCard)
    }

    @Test
    fun `closed window gives back the lock of its open card`() = runTest {
        val boardRepository = boardRepositoryWithoutServer(syncEngine)
        val firstWindow = startedViewModel(boardRepository)
        firstWindow.addCard(wholeBoard, CardType.TEXT)
        val card = firstWindow.uiState.value.cards.first()
        val secondWindowStore = ViewModelStore()
        val secondWindow = viewModelIn(secondWindowStore, boardRepository)
        openCardWithLock(secondWindow, card.id)

        secondWindowStore.clear()
        runCurrent()

        assertFalse(boardRepository.hasRequestedLock(card.id))
    }

    @Test
    fun `window closed before the server answers gives back the lock it asked for`() = runTest {
        val boardRepository = boardRepositoryWithoutServer(syncEngine)
        val firstWindow = startedViewModel(boardRepository)
        firstWindow.addCard(wholeBoard, CardType.TEXT)
        val card = firstWindow.uiState.value.cards.first()
        val secondWindowStore = ViewModelStore()
        val secondWindow = viewModelIn(secondWindowStore, boardRepository)
        secondWindow.openCard(card.id)

        secondWindowStore.clear()
        runCurrent()

        assertFalse(boardRepository.hasRequestedLock(card.id))
    }

    @Test
    fun `closed window gives back the lock of the card it is moving`() = runTest {
        val boardRepository = boardRepositoryWithoutServer(syncEngine)
        val firstWindow = startedViewModel(boardRepository)
        firstWindow.addCard(wholeBoard, CardType.TEXT)
        val card = firstWindow.uiState.value.cards.first()
        val secondWindowStore = ViewModelStore()
        val secondWindow = viewModelIn(secondWindowStore, boardRepository)
        secondWindow.startMovingCard(card.id)

        secondWindowStore.clear()
        runCurrent()

        assertFalse(boardRepository.hasRequestedLock(card.id))
    }

    @Test
    fun `card open in one window does not open or move in another window`() = runTest {
        val boardRepository = boardRepositoryWithoutServer(syncEngine)
        val firstWindow = startedViewModel(boardRepository)
        val secondWindow = startedViewModel(boardRepository)
        firstWindow.addCard(wholeBoard, CardType.TEXT)
        val card = firstWindow.uiState.value.cards.first()
        openCardWithLock(firstWindow, card.id)

        secondWindow.openCard(card.id)
        secondWindow.startMovingCard(card.id)
        secondWindow.moveCard(card.id, x = 10f, y = 20f)

        assertNull(secondWindow.uiState.value.openCard)
        assertEquals(BoardMessage(R.string.card_open_in_another_window), secondWindow.uiState.value.message)
        assertEquals(card, firstWindow.uiState.value.openCard)
        assertTrue(boardRepository.hasRequestedLock(card.id))
    }

    @Test
    fun `drawing is opened with the shared lock and a text card with its own`() = runTest {
        val viewModel = startedViewModel()
        viewModel.addCard(wholeBoard, CardType.DRAWING)
        viewModel.addCard(wholeBoard, CardType.TEXT)
        val (drawing, textCard) = viewModel.uiState.value.cards

        viewModel.openCard(drawing.id)
        viewModel.openCard(textCard.id)
        runCurrent()

        val lockRequests = transport.sentMessages.filterIsInstance<ClientMessage.AcquireLock>()
        val expectedRequests = listOf(
            ClientMessage.AcquireLock(drawing.id, LockPurpose.DRAW),
            ClientMessage.AcquireLock(textCard.id, LockPurpose.EDIT_TEXT),
        )
        assertEquals(expectedRequests, lockRequests)
    }

    @Test
    fun `card taken by someone else does not open and says who has it`() = runTest {
        val viewModel = startedViewModel()
        viewModel.addCard(wholeBoard, CardType.TEXT)
        val card = viewModel.uiState.value.cards.first()

        viewModel.openCard(card.id)
        syncEngine.receive(ServerMessage.LockDenied(card.id, holderName = "Ben"))

        assertNull(viewModel.uiState.value.openCard)
        assertEquals(BoardMessage(R.string.card_used_by, holderName = "Ben"), viewModel.uiState.value.message)
    }

    @Test
    fun `card that got no answer is given up when another card is tapped`() = runTest {
        val viewModel = startedViewModel()
        viewModel.addCard(wholeBoard, CardType.TEXT)
        viewModel.addCard(wholeBoard, CardType.TEXT)
        val (firstCard, secondCard) = viewModel.uiState.value.cards

        viewModel.openCard(firstCard.id)
        viewModel.openCard(secondCard.id)
        syncEngine.receive(ServerMessage.LockGranted(secondCard.id, expiresInMilliseconds = 15_000))

        assertEquals(secondCard, viewModel.uiState.value.openCard)
        assertFalse(syncEngine.hasRequestedLock(firstCard.id))
    }

    @Test
    fun `phone the server already removed can leave while the board is view only`() = runTest {
        val houseRepository = joinedHouseRepository(leaveStatus = HttpStatusCode.Unauthorized)
        val boardRepository = boardRepositoryWithoutServer(syncEngine, houseRepository = houseRepository)
        val viewModel = startedViewModel(boardRepository)
        viewModel.addCard(wholeBoard, CardType.TEXT)
        syncEngine.onDisconnected()

        viewModel.leaveHouse()

        // The answer of the server comes from another thread, so the test waits for the cleared board.
        val uiState = viewModel.uiState.first { state -> state.cards.isEmpty() }
        assertTrue(uiState.isReadOnly)
        assertNull(houseRepository.membership.first())
    }

    @Test
    fun `failed leave keeps the board and says why`() = runTest {
        val houseRepository = joinedHouseRepository(leaveStatus = HttpStatusCode.InternalServerError)
        val boardRepository = boardRepositoryWithoutServer(syncEngine, houseRepository = houseRepository)
        val viewModel = startedViewModel(boardRepository)
        viewModel.addCard(wholeBoard, CardType.TEXT)

        viewModel.leaveHouse()

        // The answer of the server comes from another thread, so the test waits for the message.
        val uiState = viewModel.uiState.first { state -> state.message != null }
        assertEquals(BoardMessage(R.string.error_server), uiState.message)
        assertEquals(1, uiState.cards.size)
    }

    @Test
    fun `without a connection the board is view only`() = runTest {
        val viewModel = startedViewModel()
        viewModel.addCard(wholeBoard, CardType.TEXT)
        val card = viewModel.uiState.value.cards.first()
        syncEngine.onDisconnected()

        viewModel.addCard(wholeBoard, CardType.TEXT)
        viewModel.startMovingCard(card.id)

        assertTrue(viewModel.uiState.value.isReadOnly)
        assertEquals(1, viewModel.uiState.value.cards.size)
        assertFalse(syncEngine.hasRequestedLock(card.id))
    }

    @Test
    fun `open card is closed when the connection is lost`() = runTest {
        val viewModel = startedViewModel()
        viewModel.addCard(wholeBoard, CardType.TEXT)
        val card = viewModel.uiState.value.cards.first()
        openCardWithLock(viewModel, card.id)
        viewModel.changeOpenCardText("Buy")

        syncEngine.onDisconnected()
        advanceTimeBy(1.seconds)

        assertNull(viewModel.uiState.value.openCard)
        assertFalse(syncEngine.hasRequestedLock(card.id))
        assertEquals("", viewModel.uiState.value.cards.first().text)
    }

    @Test
    fun `card dropped after the connection was lost stays where it was`() = runTest {
        val viewModel = startedViewModel()
        viewModel.addCard(wholeBoard, CardType.TEXT)
        val card = viewModel.uiState.value.cards.first()
        viewModel.startMovingCard(card.id)
        syncEngine.onDisconnected()

        viewModel.moveCard(card.id, x = 10f, y = 20f)

        assertEquals(card, viewModel.uiState.value.cards.first())
        assertEquals(1, viewModel.uiState.value.syncStatus.pendingMutationCount)
        assertFalse(syncEngine.hasRequestedLock(card.id))
    }

    @Test
    fun `card is not opened without a connection`() = runTest {
        val viewModel = startedViewModel()
        viewModel.addCard(wholeBoard, CardType.TEXT)
        val card = viewModel.uiState.value.cards.first()
        syncEngine.onDisconnected()

        viewModel.openCard(card.id)

        assertFalse(syncEngine.hasRequestedLock(card.id))
    }

    @Test
    fun `grant of the lock for moving does not open the card`() = runTest {
        val viewModel = startedViewModel()
        viewModel.addCard(wholeBoard, CardType.TEXT)
        val card = viewModel.uiState.value.cards.first()

        viewModel.openCard(card.id)
        viewModel.startMovingCard(card.id)
        syncEngine.receive(ServerMessage.LockGranted(card.id, expiresInMilliseconds = 15_000))

        assertNull(viewModel.uiState.value.openCard)
    }

    @Test
    fun `deleted card offers undo, which asks the server to bring it back`() = runTest {
        val viewModel = startedViewModel()
        viewModel.addCard(wholeBoard, CardType.TEXT)
        val card = viewModel.uiState.value.cards.first()
        openCardWithLock(viewModel, card.id)

        viewModel.deleteOpenCard()
        val message = viewModel.uiState.value.message
        viewModel.undoDelete(card.id)

        assertEquals(BoardMessage(R.string.card_deleted, deletedCardId = card.id), message)
        val lastOperation = transport.sentMessages.filterIsInstance<ClientMessage.Mutation>().last().operation
        assertEquals(BoardOperation.RestoreCard(card.id), lastOperation)
    }

    @Test
    fun `card dropped on the trash is deleted and its lock given back`() = runTest {
        val viewModel = startedViewModel()
        viewModel.addCard(wholeBoard, CardType.TEXT)
        val card = viewModel.uiState.value.cards.first()
        viewModel.startMovingCard(card.id)

        viewModel.deleteMovedCard(card.id)

        assertEquals(emptyList(), viewModel.uiState.value.cards)
        assertEquals(ClientMessage.ReleaseLock(card.id), transport.sentMessages.last())
    }

    @Test
    fun `card dropped on the trash just after the connection was lost stays`() = runTest {
        val viewModel = startedViewModel()
        viewModel.addCard(wholeBoard, CardType.TEXT)
        val card = viewModel.uiState.value.cards.first()
        viewModel.startMovingCard(card.id)
        syncEngine.onDisconnected()
        transport.sentMessages.clear()

        viewModel.deleteMovedCard(card.id)

        assertEquals(listOf(card.id), viewModel.uiState.value.cards.map { boardCard -> boardCard.id })
        assertEquals(emptyList(), transport.sentMessages.filterIsInstance<ClientMessage.Mutation>())
    }

    @Test
    fun `delete refused because someone else took the card says who has it`() = runTest {
        val viewModel = startedViewModel()
        viewModel.addCard(wholeBoard, CardType.TEXT)
        val card = viewModel.uiState.value.cards.first()
        openCardWithLock(viewModel, card.id)
        viewModel.deleteOpenCard()
        val deletion = transport.sentMessages.filterIsInstance<ClientMessage.Mutation>().last()

        syncEngine.receive(ServerMessage.Presence(listOf(OnlineMember("ben-member", "Ben"))))
        syncEngine.receive(ServerMessage.LockChanged(card.id, listOf("ben-member")))
        syncEngine.receive(ServerMessage.MutationRejected(deletion.mutationId, reason = RejectionReason.LOCKED))

        assertEquals(BoardMessage(R.string.card_used_by, holderName = "Ben"), viewModel.uiState.value.message)
    }

    @Test
    fun `text refused because someone else changed it first says so`() = runTest {
        val viewModel = startedViewModel()
        viewModel.addCard(wholeBoard, CardType.TEXT)
        val card = viewModel.uiState.value.cards.first()
        openCardWithLock(viewModel, card.id)
        viewModel.changeOpenCardText("Buy")
        advanceTimeBy(1.seconds)
        val textChange = transport.sentMessages.filterIsInstance<ClientMessage.Mutation>().last()

        syncEngine.receive(ServerMessage.MutationRejected(textChange.mutationId, reason = RejectionReason.TEXT_CHANGED))

        assertEquals(BoardMessage(R.string.text_changed_meanwhile), viewModel.uiState.value.message)
    }

    @Test
    fun `open card whose lock was lost is closed`() = runTest {
        val viewModel = startedViewModel()
        viewModel.addCard(wholeBoard, CardType.TEXT)
        val card = viewModel.uiState.value.cards.first()
        openCardWithLock(viewModel, card.id)

        syncEngine.receive(ServerMessage.LockDenied(card.id))

        assertNull(viewModel.uiState.value.openCard)
        assertEquals(BoardMessage(R.string.card_locked), viewModel.uiState.value.message)
    }

    @Test
    fun `card used by someone else shows their name`() = runTest {
        val viewModel = startedViewModel()
        viewModel.addCard(wholeBoard, CardType.TEXT)
        val card = viewModel.uiState.value.cards.first()

        syncEngine.receive(ServerMessage.Presence(listOf(OnlineMember("ben-member", "Ben"))))
        syncEngine.receive(ServerMessage.LockChanged(card.id, listOf("ben-member")))

        assertEquals(mapOf(card.id to listOf("Ben")), viewModel.uiState.value.cardUserNames)
        assertEquals(listOf("Ben"), viewModel.uiState.value.onlineNames)
    }

    @Test
    fun `tapping a text card someone else is using says who uses it`() = runTest {
        val viewModel = startedViewModel()
        viewModel.addCard(wholeBoard, CardType.TEXT)
        val card = viewModel.uiState.value.cards.first()
        syncEngine.receive(ServerMessage.Presence(listOf(OnlineMember("ben-member", "Ben"))))
        syncEngine.receive(ServerMessage.LockChanged(card.id, listOf("ben-member")))
        transport.sentMessages.clear()

        viewModel.openCard(card.id)

        assertEquals(BoardMessage(R.string.card_used_by, holderName = "Ben"), viewModel.uiState.value.message)
        assertEquals(emptyList(), transport.sentMessages)
    }

    @Test
    fun `tapping a drawing someone else is using asks to join it`() = runTest {
        val viewModel = startedViewModel()
        viewModel.addCard(wholeBoard, CardType.DRAWING)
        val drawing = viewModel.uiState.value.cards.first()
        syncEngine.receive(ServerMessage.Presence(listOf(OnlineMember("ben-member", "Ben"))))
        syncEngine.receive(ServerMessage.LockChanged(drawing.id, listOf("ben-member")))
        transport.sentMessages.clear()

        viewModel.openCard(drawing.id)

        assertEquals(
            listOf<ClientMessage>(ClientMessage.AcquireLock(drawing.id, LockPurpose.DRAW)),
            transport.sentMessages,
        )
        assertNull(viewModel.uiState.value.message)
    }

    @Test
    fun `lock of an open card is renewed every 5 seconds`() = runTest {
        val viewModel = startedViewModel()
        viewModel.addCard(wholeBoard, CardType.TEXT)
        val card = viewModel.uiState.value.cards.first()
        openCardWithLock(viewModel, card.id)
        transport.sentMessages.clear()

        advanceTimeBy(5.seconds)
        runCurrent()

        assertEquals(
            listOf<ClientMessage>(ClientMessage.RenewLock(card.id, LockPurpose.EDIT_TEXT)),
            transport.sentMessages,
        )
    }

    @Test
    fun `closing a card saves its new text`() = runTest {
        val viewModel = startedViewModel()
        viewModel.addCard(wholeBoard, CardType.TEXT)
        val card = viewModel.uiState.value.cards.first()
        openCardWithLock(viewModel, card.id)

        viewModel.closeCardAndSaveText(newText = "Buy eggs")

        assertNull(viewModel.uiState.value.openCard)
        val savedCard = viewModel.uiState.value.cards.first { boardCard -> boardCard.id == card.id }
        assertEquals("Buy eggs", savedCard.text)
    }

    @Test
    fun `typed text is saved half a second after the last keystroke`() = runTest {
        val viewModel = startedViewModel()
        viewModel.addCard(wholeBoard, CardType.TEXT)
        val card = viewModel.uiState.value.cards.first()
        openCardWithLock(viewModel, card.id)

        viewModel.changeOpenCardText("Bu")
        advanceTimeBy(300.milliseconds)
        viewModel.changeOpenCardText("Buy")
        advanceTimeBy(400.milliseconds)
        assertEquals("", viewModel.uiState.value.cards.first().text)

        advanceTimeBy(100.milliseconds)
        runCurrent()
        assertEquals("Buy", viewModel.uiState.value.cards.first().text)
        val sentOperations = transport.sentMessages.filterIsInstance<ClientMessage.Mutation>().map { mutation ->
            mutation.operation
        }
        val sentTexts = sentOperations.filterIsInstance<BoardOperation.SetCardText>()
        assertEquals(listOf(BoardOperation.SetCardText(card.id, "Buy")), sentTexts)
    }

    @Test
    fun `stroke drawn on an open drawing card is added to it`() = runTest {
        val viewModel = startedViewModel()
        viewModel.addCard(wholeBoard, CardType.DRAWING)
        val drawing = viewModel.uiState.value.cards.first()
        openCardWithLock(viewModel, drawing.id)
        val points = listOf(StrokePoint(x = 10, y = 20), StrokePoint(x = 30, y = 40))

        viewModel.addStrokeToOpenCard("stroke-1", points, StrokeColor.RED)

        val stroke = viewModel.uiState.value.cards.first().strokes.single()
        assertEquals(CardType.DRAWING, drawing.type)
        assertEquals(points, stroke.points)
        assertEquals(StrokeColor.RED, stroke.color)
    }

    @Test
    fun `erased stroke disappears from the open drawing and is sent to the server`() = runTest {
        val viewModel = startedViewModel()
        viewModel.addCard(wholeBoard, CardType.DRAWING)
        val drawing = viewModel.uiState.value.cards.first()
        openCardWithLock(viewModel, drawing.id)
        val points = listOf(StrokePoint(x = 10, y = 20), StrokePoint(x = 30, y = 40))
        viewModel.addStrokeToOpenCard("stroke-1", points, StrokeColor.RED)
        runCurrent()

        viewModel.eraseStrokeFromOpenCard("stroke-1")
        runCurrent()

        assertEquals(emptyList(), viewModel.uiState.value.cards.first().strokes)
        val sentOperations = transport.sentMessages.filterIsInstance<ClientMessage.Mutation>().map { mutation ->
            mutation.operation
        }
        assertEquals(BoardOperation.DeleteStroke(drawing.id, "stroke-1"), sentOperations.last())
    }

    @Test
    fun `list items are added at the end of the list and sent to the server`() = runTest {
        val viewModel = startedViewModel()
        viewModel.addCard(wholeBoard, CardType.LIST)
        val list = viewModel.uiState.value.cards.first()

        viewModel.addListItem(list.id, "milk")
        runCurrent()
        viewModel.addListItem(list.id, "bread")
        runCurrent()

        val items = viewModel.uiState.value.cards.first().items
        assertEquals(listOf("milk", "bread"), items.map { item -> item.text })
        val sentOperations = transport.sentMessages.filterIsInstance<ClientMessage.Mutation>().map { mutation ->
            mutation.operation
        }
        assertEquals(2, sentOperations.filterIsInstance<BoardOperation.AddListItem>().size)
    }

    @Test
    fun `moved list item gets a sort key between its new neighbours`() = runTest {
        val viewModel = startedViewModel()
        viewModel.addCard(wholeBoard, CardType.LIST)
        val list = viewModel.uiState.value.cards.first()
        for (text in listOf("milk", "bread", "eggs")) {
            viewModel.addListItem(list.id, text)
            runCurrent()
        }
        val eggs = viewModel.uiState.value.cards.first().items.last()

        viewModel.moveListItem(list.id, eggs.id, previousItemId = null)
        runCurrent()

        val items = viewModel.uiState.value.cards.first().items
        assertEquals(listOf("eggs", "milk", "bread"), items.map { item -> item.text })
        val sentOperations = transport.sentMessages.filterIsInstance<ClientMessage.Mutation>().map { mutation ->
            mutation.operation
        }
        assertEquals(1, sentOperations.filterIsInstance<BoardOperation.MoveListItem>().size)
    }

    @Test
    fun `list item dropped where it was is not sent`() = runTest {
        val viewModel = startedViewModel()
        viewModel.addCard(wholeBoard, CardType.LIST)
        val list = viewModel.uiState.value.cards.first()
        viewModel.addListItem(list.id, "milk")
        runCurrent()
        val milk = viewModel.uiState.value.cards.first().items.single()

        viewModel.moveListItem(list.id, milk.id, previousItemId = null)
        runCurrent()

        val sentOperations = transport.sentMessages.filterIsInstance<ClientMessage.Mutation>().map { mutation ->
            mutation.operation
        }
        assertEquals(emptyList(), sentOperations.filterIsInstance<BoardOperation.MoveListItem>())
    }

    @Test
    fun `list item dropped under an item that someone deleted meanwhile stays where it was`() = runTest {
        val viewModel = startedViewModel()
        viewModel.addCard(wholeBoard, CardType.LIST)
        val list = viewModel.uiState.value.cards.first()
        viewModel.addListItem(list.id, "milk")
        runCurrent()
        val milk = viewModel.uiState.value.cards.first().items.single()

        viewModel.moveListItem(list.id, milk.id, previousItemId = "deleted-item")
        runCurrent()

        val sentOperations = transport.sentMessages.filterIsInstance<ClientMessage.Mutation>().map { mutation ->
            mutation.operation
        }
        assertEquals(emptyList(), sentOperations.filterIsInstance<BoardOperation.MoveListItem>())
    }

    @Test
    fun `list item dropped between two items with the same key goes right after both of them`() = runTest {
        val viewModel = startedViewModel()
        val sameKey = sortKeyAfter(null)
        val nextKey = sortKeyAfter(sameKey)
        val lastKey = sortKeyAfter(nextKey)
        val bensChanges = listOf(
            BoardOperation.AddCard("list", CardType.LIST, x = 0f, y = 0f, color = CardColor.YELLOW),
            BoardOperation.AddListItem("list", "a", "A", sameKey),
            BoardOperation.AddListItem("list", "b", "B", sameKey),
            BoardOperation.AddListItem("list", "c", "C", nextKey),
            BoardOperation.AddListItem("list", "d", "D", lastKey),
        )
        bensChanges.forEachIndexed { index, change ->
            val number = index + 1L
            syncEngine.receive(ServerMessage.OperationAccepted(number, "ben-phone", number, change))
        }

        viewModel.moveListItem("list", "d", previousItemId = "a")
        runCurrent()

        val items = viewModel.uiState.value.cards.single().items
        assertEquals(listOf("a", "b", "d", "c"), items.map { item -> item.id })
    }

    @Test
    fun `list change without a connection is not made`() = runTest {
        val viewModel = startedViewModel()
        viewModel.addCard(wholeBoard, CardType.LIST)
        val list = viewModel.uiState.value.cards.first()
        syncEngine.onDisconnected()

        viewModel.addListItem(list.id, "milk")
        runCurrent()

        assertEquals(emptyList(), viewModel.uiState.value.cards.first().items)
    }

    @Test
    fun `list title changed after the list was deleted is not sent and shows no other message`() = runTest {
        val viewModel = startedViewModel()
        viewModel.addCard(wholeBoard, CardType.LIST)
        val list = viewModel.uiState.value.cards.first()
        viewModel.openCard(list.id)
        syncEngine.receive(ServerMessage.LockGranted(list.id, expiresInMilliseconds = 15_000))
        viewModel.deleteOpenCard()
        runCurrent()

        viewModel.changeListTitle(list.id, "Shopping")
        runCurrent()

        val sentOperations = transport.sentMessages.filterIsInstance<ClientMessage.Mutation>().map { mutation ->
            mutation.operation
        }
        assertEquals(emptyList(), sentOperations.filterIsInstance<BoardOperation.SetCardTitle>())
        assertEquals(BoardMessage(R.string.card_deleted, deletedCardId = list.id), viewModel.uiState.value.message)
    }

    @Test
    fun `cards added one after another get different colors`() = runTest {
        val viewModel = startedViewModel()

        viewModel.addCard(wholeBoard, CardType.TEXT)
        viewModel.addCard(wholeBoard, CardType.TEXT)

        val newestCards = viewModel.uiState.value.cards.takeLast(2)
        assertNotEquals(newestCards[0].color, newestCards[1].color)
    }

    @Test
    fun `open card gets the chosen color and stays open`() = runTest {
        val viewModel = startedViewModel()
        viewModel.addCard(wholeBoard, CardType.TEXT)
        val card = viewModel.uiState.value.cards.first()
        openCardWithLock(viewModel, card.id)

        viewModel.changeOpenCardColor(CardColor.GREEN)

        assertEquals(CardColor.GREEN, viewModel.uiState.value.openCard?.color)
    }

    @Test
    fun `deleted card is closed and removed from the board`() = runTest {
        val viewModel = startedViewModel()
        viewModel.addCard(wholeBoard, CardType.TEXT)
        val card = viewModel.uiState.value.cards.first()
        openCardWithLock(viewModel, card.id)

        viewModel.deleteOpenCard()

        assertNull(viewModel.uiState.value.openCard)
        assertTrue(viewModel.uiState.value.cards.none { boardCard -> boardCard.id == card.id })
    }

    @Test
    fun `diagnostics show a change waiting for the server while offline`() = runTest {
        val viewModel = startedViewModel()

        viewModel.addCard(wholeBoard, CardType.TEXT)

        assertEquals(ConnectionState.DISCONNECTED, viewModel.uiState.value.connectionState)
        assertEquals(1, viewModel.uiState.value.syncStatus.pendingMutationCount)
    }

    @Test
    fun `header shows the name and the invite code of the joined house`() = runTest {
        val houseRepository = joinedHouseRepository(leaveStatus = HttpStatusCode.NoContent)

        val viewModel = startedViewModel(houseRepository = houseRepository)

        val uiState = viewModel.uiState.first { state -> state.houseName != null }
        assertEquals("Flat", uiState.houseName)
        assertEquals("ABCD2345", uiState.inviteCode)
    }

    private suspend fun openCardWithLock(viewModel: BoardViewModel, cardId: String) {
        viewModel.openCard(cardId)
        syncEngine.receive(ServerMessage.LockGranted(cardId, expiresInMilliseconds = 15_000))
    }

    // A window's view model lives in the window's store; clearing the store is like closing the window.
    private fun TestScope.viewModelIn(windowStore: ViewModelStore, boardRepository: BoardRepository): BoardViewModel {
        val houseRepository = houseRepositoryAnswering { respondJson(HttpStatusCode.NotFound, "") }
        val factory = viewModelFactory {
            initializer { BoardViewModel(boardRepository, houseRepository, applicationScope = backgroundScope) }
        }
        return ViewModelProvider.create(windowStore, factory)[BoardViewModel::class]
    }

    // uiState is only updated while someone collects it, like the screen does.
    // The phone starts connected, because cards open only with a lock from the server.
    private suspend fun TestScope.startedViewModel(
        boardRepository: BoardRepository = boardRepositoryWithoutServer(syncEngine),
        houseRepository: HouseRepository = houseRepositoryAnswering { respondJson(HttpStatusCode.NotFound, "") },
    ): BoardViewModel {
        syncEngine.onConnected()
        val viewModel = BoardViewModel(boardRepository, houseRepository, applicationScope = backgroundScope)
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
