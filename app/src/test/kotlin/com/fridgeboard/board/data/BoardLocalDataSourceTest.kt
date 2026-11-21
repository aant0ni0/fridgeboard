package com.fridgeboard.board.data

import com.fridgeboard.shared.board.BoardState
import com.fridgeboard.shared.board.Card
import com.fridgeboard.shared.board.CardColor
import com.fridgeboard.shared.board.CardType
import com.fridgeboard.sync.ConfirmedSnapshot
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest

private const val HOUSE_ID = "house-1"

class BoardLocalDataSourceTest {
    private val boardDao = InMemoryBoardDao()

    @Test
    fun `saved board comes back after a restart`() = runTest {
        val snapshot = ConfirmedSnapshot(BoardState(listOf(card("milk"), card("eggs"))), sequenceNumber = 4)

        BoardLocalDataSource(boardDao).save(snapshot, HOUSE_ID)
        val loadedSnapshot = BoardLocalDataSource(boardDao).load(HOUSE_ID)

        assertEquals(4L, loadedSnapshot.sequenceNumber)
        assertEquals(setOf(card("milk"), card("eggs")), loadedSnapshot.board.cards.toSet())
    }

    @Test
    fun `card removed from the board is removed from the saved copy`() = runTest {
        val localDataSource = BoardLocalDataSource(boardDao)
        localDataSource.save(ConfirmedSnapshot(BoardState(listOf(card("milk"), card("eggs"))), 2), HOUSE_ID)

        localDataSource.save(ConfirmedSnapshot(BoardState(listOf(card("eggs", text = "6 eggs"))), 4), HOUSE_ID)
        val loadedSnapshot = BoardLocalDataSource(boardDao).load(HOUSE_ID)

        assertEquals(4L, loadedSnapshot.sequenceNumber)
        assertEquals(listOf(card("eggs", text = "6 eggs")), loadedSnapshot.board.cards)
    }

    @Test
    fun `phone with nothing saved starts with an empty board`() = runTest {
        val loadedSnapshot = BoardLocalDataSource(boardDao).load(HOUSE_ID)

        assertEquals(ConfirmedSnapshot(), loadedSnapshot)
    }

    @Test
    fun `board saved for another house is dropped`() = runTest {
        BoardLocalDataSource(boardDao).save(ConfirmedSnapshot(BoardState(listOf(card("milk"))), 4), "old-house")

        val loadedSnapshot = BoardLocalDataSource(boardDao).load(HOUSE_ID)

        assertEquals(ConfirmedSnapshot(), loadedSnapshot)
        assertTrue(boardDao.getCards().isEmpty())
        assertNull(boardDao.getSyncMeta())
    }

    @Test
    fun `unreadable saved board is dropped`() = runTest {
        BoardLocalDataSource(boardDao).save(ConfirmedSnapshot(BoardState(listOf(card("milk"))), 4), HOUSE_ID)
        boardDao.upsertCards(listOf(CardSnapshotEntity("broken", json = "not a card")))

        val loadedSnapshot = BoardLocalDataSource(boardDao).load(HOUSE_ID)

        assertEquals(ConfirmedSnapshot(), loadedSnapshot)
        assertTrue(boardDao.getCards().isEmpty())
        assertNull(boardDao.getSyncMeta())
    }

    private fun card(cardId: String, text: String = "") =
        Card(cardId, CardType.TEXT, x = 0f, y = 0f, z = 1, color = CardColor.YELLOW, text = text)
}
