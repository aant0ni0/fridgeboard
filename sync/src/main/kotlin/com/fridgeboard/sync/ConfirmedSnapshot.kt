package com.fridgeboard.sync

import com.fridgeboard.shared.board.BoardState

data class ConfirmedSnapshot(val board: BoardState = BoardState(), val sequenceNumber: Long = 0)
