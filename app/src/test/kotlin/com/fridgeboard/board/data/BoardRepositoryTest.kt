package com.fridgeboard.board.data

import com.fridgeboard.shared.board.BoardOperation
import com.fridgeboard.shared.board.CardColor
import com.fridgeboard.shared.board.CardType
import com.fridgeboard.shared.board.RejectionReason
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.io.TempDir

class BoardRepositoryTest {
    @TempDir
    lateinit var folder: File

    @Test
    fun `board starts empty`() = runTest {
        val boardRepository = boardRepositoryWithoutServer(folder)

        assertTrue(boardRepository.state.value.cards.isEmpty())
    }

    @Test
    fun `new card is shown at once, before the server confirms it`() = runTest {
        val boardRepository = boardRepositoryWithoutServer(folder)
        val addCard = BoardOperation.AddCard("milk", CardType.TEXT, x = 0f, y = 0f, color = CardColor.YELLOW)

        val rejectionReason = boardRepository.submit(addCard)

        assertNull(rejectionReason)
        assertEquals(listOf("milk"), boardRepository.state.value.cards.map { card -> card.id })
    }

    @Test
    fun `change that breaks the rules is refused on the phone`() = runTest {
        val boardRepository = boardRepositoryWithoutServer(folder)
        val boardBefore = boardRepository.state.value

        val rejectionReason = boardRepository.submit(BoardOperation.DeleteCard("missing"))

        assertEquals(RejectionReason.NOT_FOUND, rejectionReason)
        assertEquals(boardBefore, boardRepository.state.value)
    }

    @Test
    fun `phone without a house waits instead of connecting`() = runTest {
        val boardRepository = boardRepositoryWithoutServer(folder)

        val connecting = backgroundScope.launch { boardRepository.connectAndWaitUntilClosed() }
        runCurrent()

        assertTrue(connecting.isActive)
        assertEquals(ConnectionState.DISCONNECTED, boardRepository.connectionState.value)
    }
}
