package com.fridgeboard

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.fridgeboard.house.data.HouseRepository
import com.fridgeboard.house.data.Membership
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

sealed interface MainUiState {
    data object Loading : MainUiState

    data object NoHouse : MainUiState

    data class InHouse(val inviteCode: String) : MainUiState
}

@HiltViewModel
class MainViewModel @Inject constructor(houseRepository: HouseRepository) : ViewModel() {
    val uiState: StateFlow<MainUiState> = houseRepository.membership
        .map { membership -> toUiState(membership) }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(stopTimeoutMillis = 5_000),
            initialValue = MainUiState.Loading,
        )

    private fun toUiState(membership: Membership?): MainUiState {
        if (membership == null) return MainUiState.NoHouse
        return MainUiState.InHouse(membership.inviteCode)
    }
}
