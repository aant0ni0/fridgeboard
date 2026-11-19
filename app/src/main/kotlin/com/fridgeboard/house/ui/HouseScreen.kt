package com.fridgeboard.house.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.fridgeboard.R

private enum class HouseTab { JOIN, CREATE }

@Composable
fun HouseScreen(viewModel: HouseViewModel = hiltViewModel()) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    var selectedTab by rememberSaveable { mutableStateOf(HouseTab.JOIN) }
    val inviteCode = rememberTextFieldState()
    val houseName = rememberTextFieldState()
    val displayName = rememberTextFieldState()

    fun selectTab(tab: HouseTab) {
        selectedTab = tab
        viewModel.clearMessage()
    }

    Scaffold { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(text = stringResource(R.string.house_title), style = MaterialTheme.typography.headlineMedium)
            PrimaryTabRow(selectedTabIndex = selectedTab.ordinal) {
                Tab(
                    selected = selectedTab == HouseTab.JOIN,
                    onClick = { selectTab(HouseTab.JOIN) },
                    text = { Text(stringResource(R.string.tab_join)) },
                )
                Tab(
                    selected = selectedTab == HouseTab.CREATE,
                    onClick = { selectTab(HouseTab.CREATE) },
                    text = { Text(stringResource(R.string.tab_create)) },
                )
            }

            when (selectedTab) {
                HouseTab.JOIN -> JoinForm(
                    inviteCode = inviteCode,
                    displayName = displayName,
                    isSending = uiState.isSending,
                    onJoin = { viewModel.joinHouse(inviteCode.text.toString(), displayName.text.toString()) },
                )

                HouseTab.CREATE -> CreateForm(
                    houseName = houseName,
                    displayName = displayName,
                    isSending = uiState.isSending,
                    onCreate = { viewModel.createHouse(houseName.text.toString(), displayName.text.toString()) },
                )
            }

            val messageId = uiState.messageId
            if (messageId != null) {
                Text(text = stringResource(messageId), color = MaterialTheme.colorScheme.error)
            }
        }
    }
}

@Composable
private fun JoinForm(inviteCode: TextFieldState, displayName: TextFieldState, isSending: Boolean, onJoin: () -> Unit) {
    TextField(
        state = inviteCode,
        label = { Text(stringResource(R.string.invite_code_label)) },
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
        modifier = Modifier.fillMaxWidth(),
    )
    NameField(state = displayName, labelId = R.string.display_name_label)
    val isFilled = inviteCode.text.isNotBlank() && displayName.text.isNotBlank()
    Button(onClick = onJoin, enabled = isFilled && !isSending, modifier = Modifier.fillMaxWidth()) {
        Text(stringResource(R.string.join_house))
    }
}

@Composable
private fun CreateForm(
    houseName: TextFieldState,
    displayName: TextFieldState,
    isSending: Boolean,
    onCreate: () -> Unit,
) {
    NameField(state = houseName, labelId = R.string.house_name_label)
    NameField(state = displayName, labelId = R.string.display_name_label)
    val isFilled = houseName.text.isNotBlank() && displayName.text.isNotBlank()
    Button(onClick = onCreate, enabled = isFilled && !isSending, modifier = Modifier.fillMaxWidth()) {
        Text(stringResource(R.string.create_house))
    }
}

@Composable
private fun NameField(state: TextFieldState, @StringRes labelId: Int) {
    TextField(
        state = state,
        label = { Text(stringResource(labelId)) },
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
        modifier = Modifier.fillMaxWidth(),
    )
}
