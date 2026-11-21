package com.fridgeboard.board.data

import android.content.Context
import androidx.room3.Room
import androidx.sqlite.driver.AndroidSQLiteDriver
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.fridgeboard.shared.board.BoardState
import com.fridgeboard.shared.board.Card
import com.fridgeboard.shared.board.CardColor
import com.fridgeboard.shared.board.CardType
import com.fridgeboard.sync.ConfirmedSnapshot
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

private const val HOUSE_ID = "house-1"

@RunWith(AndroidJUnit4::class)
class BoardLocalDataSourceTest {
    private val database = Room.inMemoryDatabaseBuilder<BoardDatabase>(
        ApplicationProvider.getApplicationContext<Context>(),
    )
        .setDriver(AndroidSQLiteDriver())
        .build()

    @After
    fun closeDatabase() {
        database.close()
    }

    @Test
    fun changedAndRemovedCardsAreSavedInTheRealDatabase() = runTest {
        val localDataSource = BoardLocalDataSource(database.boardDao())
        localDataSource.save(ConfirmedSnapshot(BoardState(listOf(card("milk"), card("eggs"))), 2), HOUSE_ID)

        localDataSource.save(ConfirmedSnapshot(BoardState(listOf(card("eggs", text = "6 eggs"))), 4), HOUSE_ID)
        val loadedSnapshot = BoardLocalDataSource(database.boardDao()).load(HOUSE_ID)

        assertEquals(4L, loadedSnapshot.sequenceNumber)
        assertEquals(listOf(card("eggs", text = "6 eggs")), loadedSnapshot.board.cards)
    }

    private fun card(cardId: String, text: String = "") =
        Card(cardId, CardType.TEXT, x = 0f, y = 0f, z = 1, color = CardColor.YELLOW, text = text)
}
