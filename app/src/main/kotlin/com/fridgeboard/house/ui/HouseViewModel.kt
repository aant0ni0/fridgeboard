package com.fridgeboard.house.ui

import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.fridgeboard.R
import com.fridgeboard.house.data.HouseFailure
import com.fridgeboard.house.data.HouseRepository
import com.fridgeboard.house.data.HouseResult
import com.fridgeboard.house.data.Membership
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class HouseUiState(val isSending: Boolean = false, @StringRes val messageId: Int? = null)

@HiltViewModel
class HouseViewModel @Inject constructor(private val houseRepository: HouseRepository) : ViewModel() {
    private val mutableUiState = MutableStateFlow(HouseUiState())
    val uiState: StateFlow<HouseUiState> = mutableUiState.asStateFlow()

    fun createHouse(houseName: String, displayName: String) {
        send { houseRepository.createHouse(houseName, displayName) }
    }

    fun joinHouse(inviteCode: String, displayName: String) {
        send { houseRepository.joinHouse(inviteCode, displayName) }
    }

    fun clearMessage() {
        mutableUiState.value = mutableUiState.value.copy(messageId = null)
    }

    private fun send(request: suspend () -> HouseResult<Membership>) {
        if (mutableUiState.value.isSending) return

        mutableUiState.value = HouseUiState(isSending = true)
        viewModelScope.launch {
            val result = request()
            mutableUiState.value = HouseUiState(isSending = false, messageId = messageFor(result))
        }
    }

    private fun messageFor(result: HouseResult<Membership>): Int? = when (result) {
        is HouseResult.Success -> null
        is HouseResult.Failure -> messageFor(result.reason)
    }

    private fun messageFor(failure: HouseFailure): Int = when (failure) {
        HouseFailure.INVALID_NAME -> R.string.error_invalid_name
        HouseFailure.INVITE_CODE_NOT_FOUND -> R.string.error_invite_code_not_found
        HouseFailure.TOO_MANY_ATTEMPTS -> R.string.error_too_many_attempts
        HouseFailure.NO_CONNECTION -> R.string.error_no_connection
        HouseFailure.SERVER_ERROR -> R.string.error_server
    }
}
