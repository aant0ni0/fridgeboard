package com.fridgeboard.board.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.maxLength
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.text.input.then
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.fridgeboard.R
import com.fridgeboard.shared.board.BoardRules
import com.fridgeboard.shared.board.Card
import com.fridgeboard.shared.board.ListItem
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState

// The title and the items of an open list. Several people may edit it at once (D48), so each text is sent
// only when its editing ends (D51).
@Composable
fun ColumnScope.ListContent(
    card: Card,
    onTitleChange: (title: String) -> Unit,
    onItemAdd: (text: String) -> Unit,
    onItemTextChange: (itemId: String, text: String) -> Unit,
    onItemCheck: (itemId: String, checked: Boolean) -> Unit,
    onItemMove: (itemId: String, previousItemId: String?) -> Unit,
    onItemDelete: (itemId: String) -> Unit,
) {
    // While an item is dragged, the order changes only on this screen; one move is sent when it is dropped (D55).
    var itemsWhileDragging by remember { mutableStateOf<List<ListItem>?>(null) }
    val shownItems = itemsWhileDragging ?: card.items
    // The library keeps the drag callbacks from when a row was first shown, so they read the items through this.
    val currentItems by rememberUpdatedState(card.items)
    val listState = rememberLazyListState()
    val reorderableListState = rememberReorderableLazyListState(listState) { from, to ->
        val items = itemsWhileDragging ?: return@rememberReorderableLazyListState
        val reorderedItems = items.toMutableList()
        val draggedItem = reorderedItems.removeAt(from.index)
        reorderedItems.add(to.index, draggedItem)
        itemsWhileDragging = reorderedItems
    }

    fun dropItem(itemId: String) {
        val items = itemsWhileDragging ?: return
        itemsWhileDragging = null
        val newIndex = items.indexOfFirst { item -> item.id == itemId }
        // The item above is sent instead of the place number, which would be wrong if someone changed the list.
        val previousItemId = items.getOrNull(newIndex - 1)?.id
        onItemMove(itemId, previousItemId)
    }

    TextFieldSentWhenDone(
        savedText = card.title,
        inputTransformation = InputTransformation.maxLength(BoardRules.MAX_LIST_TITLE_LENGTH),
        textStyle = MaterialTheme.typography.titleLarge,
        onTextFinished = onTitleChange,
        placeholder = stringResource(R.string.list_title_placeholder),
        modifier = Modifier.fillMaxWidth(),
    )
    LazyColumn(state = listState, modifier = Modifier.weight(1f)) {
        // Each item slides to its new place when the order changes, also when someone else moved it (D55).
        items(shownItems, key = { item -> item.id }) { item ->
            ReorderableItem(reorderableListState, key = item.id) {
                ListItemRow(
                    item = item,
                    handleModifier = Modifier.draggableHandle(
                        onDragStarted = { itemsWhileDragging = currentItems },
                        onDragStopped = { dropItem(item.id) },
                    ),
                    onCheck = { checked -> onItemCheck(item.id, checked) },
                    onTextChange = { text -> onItemTextChange(item.id, text) },
                    onDelete = { onItemDelete(item.id) },
                )
            }
        }
        // A full list has no field for a new item, so nobody types an item that would be refused (D50).
        if (card.items.size < BoardRules.MAX_LIST_ITEMS) {
            item(key = NEW_ITEM_FIELD_KEY) {
                NewItemField(onItemAdd)
            }
        }
    }
}

// Item ids are UUIDs, so this key never matches an item.
private const val NEW_ITEM_FIELD_KEY = "new item"

// A list item is one line of text that only wraps, so a pasted or typed line break becomes a space.
private val LineBreaksAsSpaces = InputTransformation {
    for (index in length - 1 downTo 0) {
        if (charAt(index) == '\n') replace(index, index + 1, " ")
    }
}

private val ListItemInput = InputTransformation.maxLength(BoardRules.MAX_LIST_ITEM_LENGTH).then(LineBreaksAsSpaces)

// What a list shows on the board: the title and as many items as fit on the card.
@Composable
fun ListPreview(card: Card) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
            .clipToBounds(),
    ) {
        if (card.title.isNotEmpty()) {
            Text(
                text = card.title,
                style = MaterialTheme.typography.titleMedium,
                color = Color.Black,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        for (item in card.items) {
            val mark = if (item.checked) "☑" else "☐"
            Text(
                text = "$mark ${item.text}",
                style = MaterialTheme.typography.bodyMedium,
                color = Color.Black,
                textDecoration = item.textDecoration(),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun ListItemRow(
    item: ListItem,
    handleModifier: Modifier,
    onCheck: (checked: Boolean) -> Unit,
    onTextChange: (text: String) -> Unit,
    onDelete: () -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        // A separate handle, because a long press in the text field selects text (D55).
        Icon(
            painter = painterResource(R.drawable.ic_drag_handle),
            contentDescription = stringResource(R.string.move_list_item),
            modifier = handleModifier.size(48.dp).padding(12.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        val checkboxDescription = item.text.ifEmpty { stringResource(R.string.empty_list_item) }
        Checkbox(
            checked = item.checked,
            onCheckedChange = onCheck,
            modifier = Modifier.semantics { contentDescription = checkboxDescription },
        )
        TextFieldSentWhenDone(
            savedText = item.text,
            inputTransformation = ListItemInput,
            textStyle = MaterialTheme.typography.bodyLarge.copy(textDecoration = item.textDecoration()),
            onTextFinished = onTextChange,
            lineLimits = TextFieldLineLimits.MultiLine(),
            modifier = Modifier.weight(1f),
        )
        IconButton(onClick = onDelete) {
            Icon(
                painter = painterResource(R.drawable.ic_close),
                contentDescription = stringResource(R.string.delete_list_item),
            )
        }
    }
}

// Enter adds the item and keeps the keyboard open for the next one. Text left in the field is added too
// when the field loses focus or the list closes.
@Composable
private fun NewItemField(onItemAdd: (text: String) -> Unit) {
    // Not kept over a screen rotation: the typed item is added when the old screen goes away.
    val textState = remember { TextFieldState() }
    val currentOnItemAdd by rememberUpdatedState(onItemAdd)
    val focusRequester = remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current

    fun addTypedItem() {
        val typedText = textState.text.toString().trim()
        if (typedText.isEmpty()) return
        currentOnItemAdd(typedText)
        textState.clearText()
    }

    DisposableEffect(Unit) {
        onDispose { addTypedItem() }
    }

    Row(verticalAlignment = Alignment.CenterVertically) {
        // The plus adds the typed item, or opens the keyboard when nothing is typed yet. The keyboard is shown
        // on its own too, because a field that still has focus after the keyboard was hidden does not show it again.
        IconButton(
            onClick = {
                addTypedItem()
                focusRequester.requestFocus()
                keyboardController?.show()
            },
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_add),
                contentDescription = stringResource(R.string.new_list_item),
            )
        }
        TextField(
            state = textState,
            inputTransformation = ListItemInput,
            // A long item wraps onto more lines; the keyboard still shows Done, so Enter adds the item.
            lineLimits = TextFieldLineLimits.MultiLine(),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            onKeyboardAction = { addTypedItem() },
            placeholder = { Text(stringResource(R.string.new_list_item)) },
            colors = transparentTextFieldColors(),
            modifier = Modifier
                .weight(1f)
                .focusRequester(focusRequester)
                .onFocusChanged { focusState ->
                    if (!focusState.isFocused) addTypedItem()
                },
        )
    }
}

// The text is sent once, when editing ends: on Enter, when the field loses focus or when the list closes.
// While the person types, changes from the others do not replace their text (D51).
@Composable
private fun TextFieldSentWhenDone(
    savedText: String,
    inputTransformation: InputTransformation,
    textStyle: TextStyle,
    onTextFinished: (text: String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    lineLimits: TextFieldLineLimits = TextFieldLineLimits.SingleLine,
) {
    val textState = rememberTextFieldState(initialText = savedText)
    // The text the field had when the person started typing; null while they are not typing.
    var textBeforeEditing by remember { mutableStateOf<String?>(null) }
    val currentSavedText by rememberUpdatedState(savedText)
    val currentOnTextFinished by rememberUpdatedState(onTextFinished)
    val focusManager = LocalFocusManager.current

    fun finishEditing() {
        val typedText = textState.text.toString()
        val startingText = textBeforeEditing
        textBeforeEditing = null
        if (typedText != startingText) {
            currentOnTextFinished(typedText)
            return
        }
        // Nothing was typed, so the field shows what the others may have changed meanwhile.
        textState.setTextAndPlaceCursorAtEnd(currentSavedText)
    }

    LaunchedEffect(savedText) {
        if (textBeforeEditing == null) {
            textState.setTextAndPlaceCursorAtEnd(savedText)
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            if (textBeforeEditing != null) finishEditing()
        }
    }

    TextField(
        state = textState,
        inputTransformation = inputTransformation,
        lineLimits = lineLimits,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
        onKeyboardAction = { focusManager.clearFocus() },
        textStyle = textStyle,
        placeholder = { Text(placeholder) },
        colors = transparentTextFieldColors(),
        modifier = modifier.onFocusChanged { focusState ->
            if (focusState.isFocused && textBeforeEditing == null) {
                textBeforeEditing = textState.text.toString()
            }
            if (!focusState.isFocused && textBeforeEditing != null) {
                finishEditing()
            }
        },
    )
}

@Composable
private fun transparentTextFieldColors() = TextFieldDefaults.colors(
    focusedContainerColor = Color.Transparent,
    unfocusedContainerColor = Color.Transparent,
    focusedIndicatorColor = Color.Transparent,
    unfocusedIndicatorColor = Color.Transparent,
)

private fun ListItem.textDecoration(): TextDecoration = if (checked) TextDecoration.LineThrough else TextDecoration.None
