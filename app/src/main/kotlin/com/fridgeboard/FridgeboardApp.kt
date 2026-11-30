package com.fridgeboard

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.fridgeboard.board.ui.BoardScreen
import com.fridgeboard.house.ui.HouseScreen

@Composable
fun FridgeboardApp(viewModel: MainViewModel = hiltViewModel()) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    when (uiState) {
        MainUiState.Loading -> Unit
        MainUiState.NoHouse -> HouseScreen()
        MainUiState.InHouse -> BoardScreen()
        MainUiState.UpdateRequired -> UpdateRequiredScreen()
    }
}
