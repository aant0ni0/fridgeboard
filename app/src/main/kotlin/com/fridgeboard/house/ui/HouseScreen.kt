package com.fridgeboard.house.ui

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.fridgeboard.R
import com.fridgeboard.board.ui.toComposeColor
import com.fridgeboard.shared.board.CardColor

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

    Scaffold(containerColor = MaterialTheme.colorScheme.secondaryContainer) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .consumeWindowInsets(innerPadding)
                .imePadding()
                .verticalScroll(rememberScrollState()),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(
                modifier = Modifier.widthIn(max = 480.dp).fillMaxWidth().padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(24.dp),
            ) {
                HouseWelcome()
                Surface(shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surface) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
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
                                onJoin = {
                                    viewModel.joinHouse(inviteCode.text.toString(), displayName.text.toString())
                                },
                            )

                            HouseTab.CREATE -> CreateForm(
                                houseName = houseName,
                                displayName = displayName,
                                isSending = uiState.isSending,
                                onCreate = {
                                    viewModel.createHouse(
                                        houseName.text.toString(),
                                        displayName.text.toString(),
                                    )
                                },
                            )
                        }

                        val messageId = uiState.messageId
                        if (messageId != null) {
                            Text(text = stringResource(messageId), color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HouseWelcome() {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            WelcomeNote(R.drawable.ic_notes, CardColor.YELLOW)
            WelcomeNote(R.drawable.ic_checklist, CardColor.GREEN)
            WelcomeNote(R.drawable.ic_draw, CardColor.PINK)
        }
        Text(stringResource(R.string.app_name), style = MaterialTheme.typography.labelLarge)
        Text(stringResource(R.string.house_title), style = MaterialTheme.typography.headlineLarge)
        Text(
            stringResource(R.string.house_description),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun WelcomeNote(@DrawableRes iconId: Int, color: CardColor) {
    Surface(shape = RoundedCornerShape(12.dp), color = color.toComposeColor()) {
        Box(modifier = Modifier.size(56.dp), contentAlignment = Alignment.Center) {
            Icon(painter = painterResource(iconId), contentDescription = null, modifier = Modifier.size(24.dp))
        }
    }
}

@Composable
private fun JoinForm(inviteCode: TextFieldState, displayName: TextFieldState, isSending: Boolean, onJoin: () -> Unit) {
    OutlinedTextField(
        state = inviteCode,
        label = { Text(stringResource(R.string.invite_code_label)) },
        supportingText = { Text(stringResource(R.string.invite_code_help)) },
        lineLimits = TextFieldLineLimits.SingleLine,
        shape = RoundedCornerShape(12.dp),
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
        modifier = Modifier.fillMaxWidth(),
    )
    NameField(state = displayName, labelId = R.string.display_name_label)
    val isFilled = inviteCode.text.isNotBlank() && displayName.text.isNotBlank()
    HouseSubmitButton(R.string.join_house, isFilled, isSending, onJoin)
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
    HouseSubmitButton(R.string.create_house, isFilled, isSending, onCreate)
}

@Composable
private fun NameField(state: TextFieldState, @StringRes labelId: Int) {
    OutlinedTextField(
        state = state,
        label = { Text(stringResource(labelId)) },
        lineLimits = TextFieldLineLimits.SingleLine,
        shape = RoundedCornerShape(12.dp),
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun HouseSubmitButton(@StringRes labelId: Int, isFilled: Boolean, isSending: Boolean, onSubmit: () -> Unit) {
    Button(
        onClick = onSubmit,
        enabled = isFilled && !isSending,
        modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
    ) {
        if (isSending) {
            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
        } else {
            Text(stringResource(labelId))
        }
    }
}
