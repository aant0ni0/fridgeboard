package com.fridgeboard

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.fridgeboard.board.ui.BoardScreen
import com.fridgeboard.house.ui.HouseScreen
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                FridgeboardApp()
            }
        }
    }
}

@Composable
private fun FridgeboardApp(viewModel: MainViewModel = hiltViewModel()) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    when (val currentState = uiState) {
        MainUiState.Loading -> Unit
        MainUiState.NoHouse -> HouseScreen()
        is MainUiState.InHouse -> BoardScreen(inviteCode = currentState.inviteCode)
    }
}
