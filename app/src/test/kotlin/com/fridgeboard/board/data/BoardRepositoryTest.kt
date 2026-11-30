package com.fridgeboard.board.data

import com.fridgeboard.house.data.HouseResult
import com.fridgeboard.house.data.joinedHouseRepository
import com.fridgeboard.shared.board.BoardOperation
import com.fridgeboard.shared.board.CardColor
import com.fridgeboard.shared.board.CardType
import com.fridgeboard.shared.board.RejectionReason
import com.fridgeboard.shared.protocol.ProtocolErrorCode
import io.ktor.http.HttpStatusCode
import io.ktor.server.testing.testApplication
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

class BoardRepositoryTest {
    @Test
    fun `board starts empty`() = runTest {
        val boardRepository = boardRepositoryWithoutServer()

        assertTrue(boardRepository.state.value.cards.isEmpty())
    }

    @Test
    fun `new card is shown at once, before the server confirms it`() = runTest {
        val boardRepository = boardRepositoryWithoutServer()
        val addCard = BoardOperation.AddCard("milk", CardType.TEXT, x = 0f, y = 0f, color = CardColor.YELLOW)

        val rejectionReason = boardRepository.submit(addCard)

        assertNull(rejectionReason)
        assertEquals(listOf("milk"), boardRepository.state.value.cards.map { card -> card.id })
    }

    @Test
    fun `change that breaks the rules is refused on the phone`() = runTest {
        val boardRepository = boardRepositoryWithoutServer()
        val boardBefore = boardRepository.state.value

        val rejectionReason = boardRepository.submit(BoardOperation.DeleteCard("missing"))

        assertEquals(RejectionReason.NOT_FOUND, rejectionReason)
        assertEquals(boardBefore, boardRepository.state.value)
    }

    @Test
    fun `leaving the house forgets its board on the phone`() = runTest {
        val houseRepository = joinedHouseRepository(leaveStatus = HttpStatusCode.NoContent)
        val boardDao = InMemoryBoardDao()
        val boardRepository =
            boardRepositoryWithoutServer(houseRepository = houseRepository, boardDao = boardDao)
        boardRepository.submit(BoardOperation.AddCard("milk", CardType.TEXT, x = 0f, y = 0f, color = CardColor.YELLOW))
        boardDao.upsertCards(listOf(CardSnapshotEntity(cardId = "milk", json = "{}")))

        val result = boardRepository.leaveHouse()

        assertEquals(HouseResult.Success(Unit), result)
        assertTrue(boardRepository.state.value.cards.isEmpty())
        assertEquals(0, boardRepository.syncStatus.value.pendingMutationCount)
        assertTrue(boardDao.getCards().isEmpty())
    }

    @Test
    fun `server refusing this version of the app makes it ask for an update`() = testApplication {
        val boardRepository = boardRepositoryRefusedWith(ProtocolErrorCode.UPDATE_REQUIRED)

        boardRepository.connectAndWaitUntilClosed()

        assertTrue(boardRepository.isUpdateRequired.value)
    }

    @Test
    fun `other protocol error does not ask for an update`() = testApplication {
        val boardRepository = boardRepositoryRefusedWith(ProtocolErrorCode.INVALID_MESSAGE)

        boardRepository.connectAndWaitUntilClosed()

        assertFalse(boardRepository.isUpdateRequired.value)
    }

    @Test
    fun `phone without a house waits instead of connecting`() = runTest {
        val boardRepository = boardRepositoryWithoutServer()

        val connecting = backgroundScope.launch { boardRepository.connectAndWaitUntilClosed() }
        runCurrent()

        assertTrue(connecting.isActive)
        assertEquals(ConnectionState.DISCONNECTED, boardRepository.connectionState.value)
    }
}
