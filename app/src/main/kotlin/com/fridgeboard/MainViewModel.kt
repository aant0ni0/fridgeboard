package com.fridgeboard

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.fridgeboard.board.data.BoardRepository
import com.fridgeboard.house.data.HouseRepository
import com.fridgeboard.house.data.Membership
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

sealed interface MainUiState {
    data object Loading : MainUiState

    data object NoHouse : MainUiState

    data object InHouse : MainUiState

    data object UpdateRequired : MainUiState
}

@HiltViewModel
class MainViewModel @Inject constructor(houseRepository: HouseRepository, boardRepository: BoardRepository) :
    ViewModel() {
    val uiState: StateFlow<MainUiState> = combine(
        houseRepository.membership,
        boardRepository.isUpdateRequired,
    ) { membership, isUpdateRequired ->
        toUiState(membership, isUpdateRequired)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(stopTimeoutMillis = 5_000),
        initialValue = MainUiState.Loading,
    )

    private fun toUiState(membership: Membership?, isUpdateRequired: Boolean): MainUiState {
        if (isUpdateRequired) return MainUiState.UpdateRequired
        if (membership == null) return MainUiState.NoHouse
        return MainUiState.InHouse
    }
}
