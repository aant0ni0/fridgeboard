package com.fridgeboard.board.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.maxLength
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.fridgeboard.R
import com.fridgeboard.shared.board.BoardRules
import com.fridgeboard.shared.board.Card
import com.fridgeboard.shared.board.CardColor
import com.fridgeboard.shared.board.CardType
import com.fridgeboard.shared.board.Stroke
import com.fridgeboard.shared.board.StrokeColor
import com.fridgeboard.shared.board.StrokePoint
import kotlinx.coroutines.flow.drop

@Composable
fun CardEditDialog(
    card: Card,
    strokesBeingDrawn: List<Stroke>,
    onTextChange: (newText: String) -> Unit,
    onStrokeChanged: (strokeId: String, points: List<StrokePoint>, penColor: StrokeColor) -> Unit,
    onStrokeFinished: (strokeId: String, points: List<StrokePoint>, penColor: StrokeColor) -> Unit,
    onStrokeErased: (strokeId: String) -> Unit,
    onTitleChange: (title: String) -> Unit,
    onItemAdd: (text: String) -> Unit,
    onItemTextChange: (itemId: String, text: String) -> Unit,
    onItemCheck: (itemId: String, checked: Boolean) -> Unit,
    onItemMove: (itemId: String, previousItemId: String?) -> Unit,
    onItemDelete: (itemId: String) -> Unit,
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

    val isDrawing = card.type == CardType.DRAWING
    // A tap beside a drawing must not close it by accident; Back and "Done" still do.
    val dialogProperties = DialogProperties(dismissOnClickOutside = !isDrawing)
    // A text card keeps the square shape of a note; a drawing needs room for its pens and a list for its items.
    val sizeModifier = if (card.type == CardType.TEXT) Modifier.aspectRatio(1f) else Modifier
    // Compose gives the focus to the first field that can take it once a field lets it go. In a list that is
    // the title, so Enter in an item would move the cursor there; the list itself takes the focus instead.
    val focusModifier = if (card.type == CardType.LIST) Modifier.focusable() else Modifier

    Dialog(onDismissRequest = { close() }, properties = dialogProperties) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .then(sizeModifier)
                .then(focusModifier)
                .background(card.color.toComposeColor())
                .padding(16.dp),
        ) {
            when (card.type) {
                CardType.TEXT -> TextContent(textState)

                CardType.LIST -> ListContent(
                    card = card,
                    onTitleChange = onTitleChange,
                    onItemAdd = onItemAdd,
                    onItemTextChange = onItemTextChange,
                    onItemCheck = onItemCheck,
                    onItemMove = onItemMove,
                    onItemDelete = onItemDelete,
                )

                CardType.DRAWING -> DrawingContent(
                    strokes = card.strokes,
                    strokesBeingDrawn = strokesBeingDrawn,
                    onStrokeChanged = onStrokeChanged,
                    onStrokeFinished = onStrokeFinished,
                    onStrokeErased = onStrokeErased,
                )
            }
            ColorPicker(
                options = CardColor.entries,
                selectedOption = card.color,
                colorOf = { color -> color.toComposeColor() },
                nameOf = { color -> color.nameId() },
                onSelect = onColorChange,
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

@Composable
private fun ColumnScope.TextContent(textState: TextFieldState) {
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
}

// The drawing area takes the room left after the pens, colors and buttons, so on a wide or short screen
// it shrinks instead of pushing "Done" off the screen. A drawing has two rows of colors, so each gets a name.
@Composable
private fun ColumnScope.DrawingContent(
    strokes: List<Stroke>,
    strokesBeingDrawn: List<Stroke>,
    onStrokeChanged: (strokeId: String, points: List<StrokePoint>, penColor: StrokeColor) -> Unit,
    onStrokeFinished: (strokeId: String, points: List<StrokePoint>, penColor: StrokeColor) -> Unit,
    onStrokeErased: (strokeId: String) -> Unit,
) {
    var penColor by rememberSaveable { mutableStateOf(StrokeColor.BLACK) }
    var isErasing by rememberSaveable { mutableStateOf(false) }

    DrawingCanvas(
        strokes = strokes,
        strokesBeingDrawn = strokesBeingDrawn,
        penColor = penColor,
        isErasing = isErasing,
        onStrokeChanged = { strokeId, points -> onStrokeChanged(strokeId, points, penColor) },
        onStrokeFinished = { strokeId, points -> onStrokeFinished(strokeId, points, penColor) },
        onStrokeErased = onStrokeErased,
        modifier = Modifier
            .weight(1f, fill = false)
            .align(Alignment.CenterHorizontally)
            .border(1.dp, Color.Black.copy(alpha = 0.2f)),
    )
    PickerLabel(stringResource(R.string.pen))
    // The eraser sits beside the pens, and choosing a pen puts it away.
    ColorPicker(
        options = StrokeColor.entries,
        selectedOption = if (isErasing) null else penColor,
        colorOf = { color -> color.toComposeColor() },
        nameOf = { color -> color.nameId() },
        onSelect = { color ->
            penColor = color
            isErasing = false
        },
        lastButton = {
            RoundOption(
                name = stringResource(R.string.eraser),
                isSelected = isErasing,
                background = Color.White,
                onSelect = { isErasing = true },
            ) {
                Icon(painter = painterResource(R.drawable.ic_eraser), contentDescription = null, tint = Color.Black)
            }
        },
    )
    PickerLabel(stringResource(R.string.card_color))
}

@Composable
private fun PickerLabel(text: String) {
    Text(text = text, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 8.dp))
}

// One row of round color buttons, used for the card color and for the pen color. No option is selected
// when selectedOption is null.
@Composable
private fun <Option> ColorPicker(
    options: List<Option>,
    selectedOption: Option?,
    colorOf: (Option) -> Color,
    nameOf: (Option) -> Int,
    onSelect: (Option) -> Unit,
    lastButton: @Composable () -> Unit = {},
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .selectableGroup()
            .padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        for (option in options) {
            RoundOption(
                name = stringResource(nameOf(option)),
                isSelected = option == selectedOption,
                background = colorOf(option),
                onSelect = { onSelect(option) },
            )
        }
        lastButton()
    }
}

@Composable
private fun RoundOption(
    name: String,
    isSelected: Boolean,
    background: Color,
    onSelect: () -> Unit,
    content: @Composable () -> Unit = {},
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(48.dp)
            .clip(CircleShape)
            .background(background)
            .border(if (isSelected) 3.dp else 1.dp, Color.Black, CircleShape)
            .selectable(
                selected = isSelected,
                onClick = onSelect,
                role = Role.RadioButton,
            )
            .semantics { contentDescription = name },
    ) {
        content()
    }
}
