package com.fridgeboard.board.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.maxLength
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.fridgeboard.R
import com.fridgeboard.shared.board.BoardRules
import com.fridgeboard.shared.board.Card
import com.fridgeboard.shared.board.CardColor
import kotlinx.coroutines.flow.drop

@Composable
fun CardEditDialog(
    card: Card,
    onTextChange: (newText: String) -> Unit,
    onClose: (newText: String) -> Unit,
    onColorChange: (CardColor) -> Unit,
    onDelete: () -> Unit,
) {
    val textState = rememberTextFieldState(initialText = card.text)

    LaunchedEffect(textState) {
        val typedTexts = snapshotFlow { textState.text.toString() }
        // The first value is the text the card already had.
        typedTexts.drop(1).collect { typedText -> onTextChange(typedText) }
    }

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
            ColorPicker(selectedColor = card.color, onColorChange = onColorChange)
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

@Composable
private fun ColorPicker(selectedColor: CardColor, onColorChange: (CardColor) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .selectableGroup()
            .padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        for (color in CardColor.entries) {
            val colorName = stringResource(color.nameId())
            val isSelected = color == selectedColor
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(color.toComposeColor())
                    .border(if (isSelected) 3.dp else 1.dp, Color.Black, CircleShape)
                    .selectable(
                        selected = isSelected,
                        onClick = { onColorChange(color) },
                        role = Role.RadioButton,
                    )
                    .semantics { contentDescription = colorName },
            )
        }
    }
}
