package com.fridgeboard.board.data

import com.fridgeboard.shared.board.BoardOperation
import com.fridgeboard.shared.board.RejectionReason
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class BoardRepositoryTest {
    @Test
    fun `board starts with example cards`() {
        assertTrue(BoardRepository().state.value.cards.isNotEmpty())
    }

    @Test
    fun `accepted change updates the board`() {
        val boardRepository = BoardRepository()
        val cardId = boardRepository.state.value.cards.first().id

        val rejectionReason = boardRepository.submit(BoardOperation.DeleteCard(cardId))

        assertNull(rejectionReason)
        assertTrue(boardRepository.state.value.cards.none { card -> card.id == cardId })
    }

    @Test
    fun `rejected change leaves the board unchanged`() {
        val boardRepository = BoardRepository()
        val boardBefore = boardRepository.state.value

        val rejectionReason = boardRepository.submit(BoardOperation.DeleteCard("missing"))

        assertEquals(RejectionReason.NOT_FOUND, rejectionReason)
        assertEquals(boardBefore, boardRepository.state.value)
    }
}
