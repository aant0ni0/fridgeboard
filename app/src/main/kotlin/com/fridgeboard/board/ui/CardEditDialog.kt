package com.fridgeboard.board.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.maxLength
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.fridgeboard.R
import com.fridgeboard.shared.board.BoardRules
import com.fridgeboard.shared.board.Card

@Composable
fun CardEditDialog(card: Card, onClose: (newText: String) -> Unit, onDelete: () -> Unit) {
    val textState = rememberTextFieldState(initialText = card.text)

    fun close() {
        onClose(textState.text.toString())
    }

    Dialog(onDismissRequest = { close() }) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .background(card.color.toComposeColor())
                .padding(16.dp),
        ) {
            TextField(
                state = textState,
                inputTransformation = InputTransformation.maxLength(BoardRules.MAX_TEXT_LENGTH),
                placeholder = { Text(stringResource(R.string.card_text_placeholder)) },
                textStyle = MaterialTheme.typography.headlineSmall,
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = Color.Transparent,
                    unfocusedContainerColor = Color.Transparent,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                TextButton(onClick = onDelete) {
                    Text(stringResource(R.string.delete_card))
                }
                TextButton(onClick = { close() }) {
                    Text(stringResource(R.string.done))
                }
            }
        }
    }
}
