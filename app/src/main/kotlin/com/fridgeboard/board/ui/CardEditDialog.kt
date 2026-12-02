package com.fridgeboard.board.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.maxLength
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.ui.platform.LocalDensity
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
    val dialogProperties = DialogProperties(
        dismissOnClickOutside = !isDrawing,
        usePlatformDefaultWidth = false,
        decorFitsSystemWindows = false,
    )
    // Keep Enter in a list from moving focus back to its title.
    val focusModifier = if (card.type == CardType.LIST) Modifier.focusable() else Modifier

    Dialog(onDismissRequest = { close() }, properties = dialogProperties) {
        BoxWithConstraints(
            modifier = Modifier
                .widthIn(max = 560.dp)
                .fillMaxWidth()
                .safeDrawingPadding()
                .imePadding()
                .padding(16.dp),
        ) {
            // On short screens the entire editor scrolls, keeping its tools reachable above the keyboard.
            val editorHeight = maxHeight.coerceIn(420.dp, 720.dp)
            val editorSize = if (isDrawing) Modifier else Modifier.height(editorHeight)
            val paperColor = if (isDrawing) Color.Transparent else card.color.toComposeColor()
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                Surface(shape = RoundedCornerShape(28.dp), color = MaterialTheme.colorScheme.surface) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(editorSize)
                            .then(focusModifier)
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        val contentSize = if (isDrawing) Modifier else Modifier.weight(1f)
                        EditorHeader(card.type, onClose = { close() })
                        Column(
                            modifier = Modifier
                                .then(contentSize)
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .background(paperColor)
                                .padding(8.dp),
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
                                    paperColor = card.color.toComposeColor(),
                                    strokes = card.strokes,
                                    strokesBeingDrawn = strokesBeingDrawn,
                                    onStrokeChanged = onStrokeChanged,
                                    onStrokeFinished = onStrokeFinished,
                                    onStrokeErased = onStrokeErased,
                                )
                            }
                        }
                        // While the keyboard is open the color and delete tools step aside, so a list shows more items.
                        val isKeyboardOpen = WindowInsets.ime.getBottom(LocalDensity.current) > 0
                        if (isKeyboardOpen) return@Column
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                PickerLabel(stringResource(R.string.card_color))
                                ColorPicker(
                                    options = CardColor.entries,
                                    selectedOption = card.color,
                                    colorOf = { color -> color.toComposeColor() },
                                    nameOf = { color -> color.nameId() },
                                    onSelect = onColorChange,
                                )
                            }
                            TextButton(
                                onClick = onDelete,
                                colors = ButtonDefaults.textButtonColors(
                                    contentColor = MaterialTheme.colorScheme.error,
                                ),
                            ) {
                                Text(stringResource(R.string.delete_card))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EditorHeader(cardType: CardType, onClose: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(painter = painterResource(cardType.iconId()), contentDescription = null)
        val titleId = when (cardType) {
            CardType.TEXT -> R.string.card_type_text
            CardType.LIST -> R.string.card_type_list
            CardType.DRAWING -> R.string.card_type_drawing
        }
        Text(
            text = stringResource(titleId),
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.weight(1f),
        )
        Button(onClick = onClose) {
            Text(stringResource(R.string.done))
        }
    }
}

@Composable
private fun ColumnScope.TextContent(textState: TextFieldState) {
    TextField(
        state = textState,
        inputTransformation = InputTransformation.maxLength(BoardRules.MAX_TEXT_LENGTH),
        placeholder = { Text(stringResource(R.string.card_text_placeholder)) },
        textStyle = MaterialTheme.typography.bodyLarge,
        colors = TextFieldDefaults.colors(
            focusedContainerColor = Color.Transparent,
            unfocusedContainerColor = Color.Transparent,
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent,
        ),
        modifier = Modifier
            .fillMaxWidth()
            .weight(1f),
    )
}

@Composable
private fun ColumnScope.DrawingContent(
    paperColor: Color,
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
            .fillMaxWidth()
            .background(paperColor)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant),
    )
    Spacer(Modifier.height(20.dp))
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
}

@Composable
private fun PickerLabel(text: String) {
    Text(text = text, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
            .horizontalScroll(rememberScrollState())
            .selectableGroup()
            .padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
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
    val borderColor = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(48.dp)
            .clip(CircleShape)
            .selectable(
                selected = isSelected,
                onClick = onSelect,
                role = Role.RadioButton,
            )
            .semantics { contentDescription = name },
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .border(
                    width = if (isSelected) 2.dp else 1.dp,
                    color = borderColor,
                    shape = CircleShape,
                )
                .padding(4.dp)
                .clip(CircleShape)
                .background(background),
            contentAlignment = Alignment.Center,
        ) {
            content()
        }
    }
}
