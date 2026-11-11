package com.fridgeboard.board.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.fridgeboard.board.data.BoardRepository
import com.fridgeboard.shared.board.BoardState
import com.fridgeboard.shared.board.Card
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

data class BoardUiState(val cards: List<Card>)

@HiltViewModel
class BoardViewModel @Inject constructor(boardRepository: BoardRepository) : ViewModel() {
    val uiState: StateFlow<BoardUiState> = boardRepository.state
        .map(::toUiState)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(stopTimeoutMillis = 5_000),
            initialValue = toUiState(boardRepository.state.value),
        )

    // Cards later in the list are drawn on top, so the order follows z.
    private fun toUiState(board: BoardState) = BoardUiState(cards = board.cards.sortedBy { card -> card.z })
}
