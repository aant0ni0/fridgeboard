package com.fridgeboard.board.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.fridgeboard.BuildConfig
import com.fridgeboard.R
import com.fridgeboard.board.data.ConnectionState
import com.fridgeboard.house.ui.InviteDialog
import com.fridgeboard.house.ui.LeaveHouseDialog
import com.fridgeboard.shared.board.BoardRules
import com.fridgeboard.shared.board.Card
import com.fridgeboard.shared.board.CardType
import com.fridgeboard.shared.board.Stroke
import com.fridgeboard.sync.SyncStatus

private val CardUserColor = Color(0xFF315C4C)
private val NoteShape = RoundedCornerShape(8.dp)
private const val EMPTY_CARD_ICON_ALPHA = 0.25f
private const val JOINABLE_BORDER_ALPHA = 0.5f
private const val CARD_OVER_TRASH_SCALE = 0.5f

@Composable
fun BoardScreen(inviteCode: String, viewModel: BoardViewModel = hiltViewModel()) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    var isInviteShown by rememberSaveable { mutableStateOf(false) }
    var isLeaveConfirmationShown by rememberSaveable { mutableStateOf(false) }

    val message = uiState.message
    if (message != null) {
        val text = message.toText()
        val undoLabel = stringResource(R.string.undo)
        LaunchedEffect(message) {
            val deletedCardId = message.deletedCardId
            if (deletedCardId == null) {
                snackbarHostState.showSnackbar(text)
            } else {
                val result = snackbarHostState.showSnackbar(
                    text,
                    actionLabel = undoLabel,
                    duration = SnackbarDuration.Long,
                )
                if (result == SnackbarResult.ActionPerformed) viewModel.undoDelete(deletedCardId)
            }
            viewModel.messageShown()
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        containerColor = MaterialTheme.colorScheme.secondaryContainer,
        topBar = {
            BoardHeader(
                onInvite = { isInviteShown = true },
                onLeaveHouse = { isLeaveConfirmationShown = true },
            )
        },
        bottomBar = {
            Column(
                modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(
                    horizontal = 20.dp,
                    vertical = 12.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (uiState.isReadOnly) {
                    Text(
                        text = stringResource(R.string.view_only_without_connection),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                } else if (uiState.onlineNames.isNotEmpty()) {
                    Text(
                        text = stringResource(R.string.online_members, uiState.onlineNames.joinToString()),
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (BuildConfig.DEBUG) {
                    DiagnosticsPanel(uiState.connectionState, uiState.syncStatus)
                }
            }
        },
    ) { innerPadding ->
        Box(modifier = Modifier.padding(innerPadding)) {
            Board(
                cards = uiState.cards,
                cardUserNames = uiState.cardUserNames,
                strokesBeingDrawn = uiState.strokesBeingDrawn,
                isReadOnly = uiState.isReadOnly,
                onAddCard = viewModel::addCard,
                onStartMovingCard = viewModel::startMovingCard,
                onDragCard = viewModel::dragCard,
                onMoveCard = viewModel::moveCard,
                onCancelMovingCard = viewModel::cancelMovingCard,
                onDeleteCard = viewModel::deleteCard,
                onOpenCard = viewModel::openCard,
            )
        }
    }

    if (isInviteShown) {
        InviteDialog(inviteCode = inviteCode, onClose = { isInviteShown = false })
    }

    if (isLeaveConfirmationShown) {
        LeaveHouseDialog(
            onLeave = {
                isLeaveConfirmationShown = false
                viewModel.leaveHouse()
            },
            onCancel = { isLeaveConfirmationShown = false },
        )
    }

    val openCard = uiState.openCard
    if (openCard != null) {
        CardEditDialog(
            card = openCard,
            strokesBeingDrawn = uiState.strokesBeingDrawn[openCard.id].orEmpty(),
            onTextChange = viewModel::changeOpenCardText,
            onStrokeChanged = viewModel::shareStrokeInProgress,
            onStrokeFinished = viewModel::addStrokeToOpenCard,
            onStrokeErased = viewModel::eraseStrokeFromOpenCard,
            onTitleChange = { title -> viewModel.changeListTitle(openCard.id, title) },
            onItemAdd = { text -> viewModel.addListItem(openCard.id, text) },
            onItemTextChange = { itemId, text -> viewModel.changeListItemText(openCard.id, itemId, text) },
            onItemCheck = { itemId, checked -> viewModel.checkListItem(openCard.id, itemId, checked) },
            onItemMove = { itemId, previousItemId -> viewModel.moveListItem(openCard.id, itemId, previousItemId) },
            onItemDelete = { itemId -> viewModel.deleteListItem(openCard.id, itemId) },
            onClose = viewModel::closeCardAndSaveText,
            onColorChange = viewModel::changeOpenCardColor,
            onDelete = viewModel::deleteOpenCard,
        )
    }
}

@Composable
private fun BoardHeader(onInvite: () -> Unit, onLeaveHouse: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(stringResource(R.string.app_name), style = MaterialTheme.typography.titleLarge)
            Text(
                stringResource(R.string.board_subtitle),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            FilledTonalButton(onClick = onInvite) {
                Text(stringResource(R.string.invite))
            }
            HouseMenu(onLeaveHouse = onLeaveHouse)
        }
    }
}

// One board unit is drawn as 1 dp, so the layout is the same on every screen (D7).
@Composable
private fun Board(
    cards: List<Card>,
    cardUserNames: Map<String, List<String>>,
    strokesBeingDrawn: Map<String, List<Stroke>>,
    isReadOnly: Boolean,
    onAddCard: (visibleCenter: Offset, cardType: CardType) -> Unit,
    onStartMovingCard: (cardId: String) -> Unit,
    onDragCard: (cardId: String, x: Float, y: Float) -> Unit,
    onMoveCard: (cardId: String, x: Float, y: Float) -> Unit,
    onCancelMovingCard: (cardId: String) -> Unit,
    onDeleteCard: (cardId: String) -> Unit,
    onOpenCard: (cardId: String) -> Unit,
    modifier: Modifier = Modifier,
) {
    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .clipToBounds(),
    ) {
        val density = LocalDensity.current
        val screenSize = Size(constraints.maxWidth.toFloat(), constraints.maxHeight.toFloat())
        val boardSize = with(density) {
            Size(BoardRules.BOARD_WIDTH.dp.toPx(), BoardRules.BOARD_HEIGHT.dp.toPx())
        }
        var viewport by remember(screenSize, boardSize) {
            mutableStateOf(BoardViewport(screenSize, boardSize).fitWholeBoard())
        }
        // The trash shows only while a card is dragged; a card dropped with the finger over it is deleted.
        var draggedCardId by remember { mutableStateOf<String?>(null) }
        var isFingerOverTrash by remember { mutableStateOf(false) }
        var trashBounds by remember { mutableStateOf(Rect.Zero) }

        fun stopDragging() {
            draggedCardId = null
            isFingerOverTrash = false
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                // The viewport is recreated for a new screen or board size, so the gestures must restart with it.
                .pointerInput(screenSize, boardSize) {
                    detectTransformGestures { zoomCenter, panChange, zoomChange, _ ->
                        viewport = viewport.zoomAndPan(zoomChange, panChange, zoomCenter)
                    }
                }
                .pointerInput(screenSize, boardSize) {
                    detectTapGestures(onDoubleTap = { viewport = viewport.fitWholeBoard() })
                },
        ) {
            BoardSurface(
                cards = cards,
                cardUserNames = cardUserNames,
                strokesBeingDrawn = strokesBeingDrawn,
                isReadOnly = isReadOnly,
                currentViewport = { viewport },
                cardIdOverTrash = draggedCardId.takeIf { isFingerOverTrash },
                onStartMovingCard = { cardId ->
                    draggedCardId = cardId
                    onStartMovingCard(cardId)
                },
                onDragCard = { cardId, x, y, fingerOnScreen ->
                    isFingerOverTrash = trashBounds.contains(fingerOnScreen)
                    onDragCard(cardId, x, y)
                },
                onMoveCard = { cardId, x, y ->
                    if (isFingerOverTrash) {
                        onDeleteCard(cardId)
                    } else {
                        onMoveCard(cardId, x, y)
                    }
                    stopDragging()
                },
                onCancelMovingCard = { cardId ->
                    stopDragging()
                    onCancelMovingCard(cardId)
                },
                onOpenCard = onOpenCard,
            )
        }

        if (draggedCardId != null) {
            TrashBin(
                isFingerOver = isFingerOverTrash,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 32.dp)
                    .onGloballyPositioned { coordinates -> trashBounds = coordinates.boundsInRoot() },
            )
        }

        if (!isReadOnly) {
            CardTypeMenu(
                onAddCard = { cardType -> onAddCard(viewport.visibleBoardCenter().toBoardUnits(density), cardType) },
            )
        }
    }
}

// The viewport is read inside graphicsLayer, so zooming and panning do not recompose the cards.
@Composable
private fun BoardSurface(
    cards: List<Card>,
    cardUserNames: Map<String, List<String>>,
    strokesBeingDrawn: Map<String, List<Stroke>>,
    isReadOnly: Boolean,
    currentViewport: () -> BoardViewport,
    cardIdOverTrash: String?,
    onStartMovingCard: (cardId: String) -> Unit,
    onDragCard: (cardId: String, x: Float, y: Float, fingerOnScreen: Offset) -> Unit,
    onMoveCard: (cardId: String, x: Float, y: Float) -> Unit,
    onCancelMovingCard: (cardId: String) -> Unit,
    onOpenCard: (cardId: String) -> Unit,
) {
    Box(
        modifier = Modifier
            // The board is bigger than the screen, so it must be allowed to overflow its parent.
            .wrapContentSize(Alignment.TopStart, unbounded = true)
            .graphicsLayer {
                val viewport = currentViewport()
                transformOrigin = TransformOrigin(0f, 0f)
                scaleX = viewport.scale
                scaleY = viewport.scale
                translationX = viewport.offset.x
                translationY = viewport.offset.y
            }
            .requiredSize(BoardRules.BOARD_WIDTH.dp, BoardRules.BOARD_HEIGHT.dp)
            .shadow(2.dp, RoundedCornerShape(24.dp))
            .clip(RoundedCornerShape(24.dp))
            .background(MaterialTheme.colorScheme.surface),
    ) {
        if (cards.isEmpty()) {
            Column(
                modifier = Modifier.align(Alignment.Center).padding(80.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Text(stringResource(R.string.empty_board_title), style = MaterialTheme.typography.displaySmall)
                Text(stringResource(R.string.empty_board_hint), style = MaterialTheme.typography.headlineSmall)
            }
        }
        cards.forEach { card ->
            key(card.id) {
                val userNames = cardUserNames[card.id].orEmpty()
                val isUsedByOthers = userNames.isNotEmpty()
                // Others may join a drawing or a list (D48), but nobody can move a card someone is using.
                val isShared = card.type == CardType.DRAWING || card.type == CardType.LIST
                CardNote(
                    card = card,
                    userNames = userNames,
                    strokesBeingDrawn = strokesBeingDrawn[card.id].orEmpty(),
                    canMove = !isReadOnly && !isUsedByOthers,
                    canOpen = !isReadOnly && (!isUsedByOthers || isShared),
                    isOverTrash = card.id == cardIdOverTrash,
                    onStartMove = { onStartMovingCard(card.id) },
                    onDrag = { x, y, fingerOnScreen -> onDragCard(card.id, x, y, fingerOnScreen) },
                    onMove = { x, y -> onMoveCard(card.id, x, y) },
                    onCancelMove = { onCancelMovingCard(card.id) },
                    onOpen = { onOpenCard(card.id) },
                )
            }
        }
    }
}

// A card the others are using gets a border with their names: a light one when they may be joined, as on
// a drawing, and a full one when the card is theirs alone.
@Composable
private fun CardNote(
    card: Card,
    userNames: List<String>,
    strokesBeingDrawn: List<Stroke>,
    canMove: Boolean,
    canOpen: Boolean,
    isOverTrash: Boolean,
    onStartMove: () -> Unit,
    onDrag: (x: Float, y: Float, fingerOnScreen: Offset) -> Unit,
    onMove: (x: Float, y: Float) -> Unit,
    onCancelMove: () -> Unit,
    onOpen: () -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    var isDragged by remember { mutableStateOf(false) }
    var dragDistance by remember { mutableStateOf(Offset.Zero) }
    var cardCoordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }

    fun finishDrag() {
        dragDistance = Offset.Zero
        isDragged = false
    }

    // A changed card restarts the gesture, which reports a cancel even when nothing was dragged.
    // Only a started drag holds the lock for moving; the card may be open with its lock for editing.
    fun cancelDrag() {
        if (!isDragged) return
        onCancelMove()
        finishDrag()
    }

    // A dragged card follows the finger also off the board, so it can reach the trash. Where it lands on the
    // board, and what the others see, stays inside the board.
    val shownX = card.x + dragDistance.x
    val shownY = card.y + dragDistance.y
    val trashScale by animateFloatAsState(if (isOverTrash) CARD_OVER_TRASH_SCALE else 1f, label = "card over trash")

    Box(
        modifier = Modifier
            .offset(shownX.dp, shownY.dp)
            .zIndex(if (isDragged) 1f else 0f)
            .size(BoardRules.CARD_SIZE.dp)
            .onGloballyPositioned { coordinates -> cardCoordinates = coordinates }
            // Restarts when the card changes, so a drag always starts from its current position.
            .pointerInput(card, canMove) {
                if (!canMove) return@pointerInput
                try {
                    detectDragGesturesAfterLongPress(
                        onDragStart = {
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            isDragged = true
                            onStartMove()
                        },
                        onDrag = { change, dragAmount ->
                            change.consume()
                            dragDistance += dragAmount.toBoardUnits(this)
                            val fingerOnScreen = cardCoordinates?.localToRoot(change.position) ?: Offset.Unspecified
                            val boardX = BoardRules.clampX(card.x + dragDistance.x)
                            val boardY = BoardRules.clampY(card.y + dragDistance.y)
                            onDrag(boardX, boardY, fingerOnScreen)
                        },
                        onDragEnd = {
                            onMove(card.x + dragDistance.x, card.y + dragDistance.y)
                            finishDrag()
                        },
                        onDragCancel = { cancelDrag() },
                    )
                } finally {
                    // A changed card restarts this gesture, and the lock of a started drag must not stay held.
                    cancelDrag()
                }
            }
            .pointerInput(card.id, canOpen) {
                if (!canOpen) return@pointerInput
                detectTapGestures(onTap = { onOpen() })
            }
            // Only the look shrinks over the trash: a layer above the gestures would also scale the finger's moves.
            .graphicsLayer {
                scaleX = trashScale
                scaleY = trashScale
                alpha = trashScale
            }
            .shadow(elevation = if (isDragged) 12.dp else 2.dp, shape = NoteShape)
            .clip(NoteShape)
            .background(card.color.toComposeColor())
            .then(usersBorder(isUsed = userNames.isNotEmpty(), canBeJoined = canOpen)),
    ) {
        when (card.type) {
            CardType.TEXT -> Text(
                text = card.text,
                style = MaterialTheme.typography.titleLarge,
                color = Color(0xFF242824),
                maxLines = 6,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(16.dp),
            )

            CardType.LIST -> ListPreview(card)

            CardType.DRAWING -> Canvas(modifier = Modifier.fillMaxSize()) {
                drawStrokes(card.strokes)
                drawStrokes(strokesBeingDrawn)
            }
        }
        // Empty cards of different types look the same, so a faint icon tells which one this is.
        if (card.isEmpty() && strokesBeingDrawn.isEmpty()) {
            Icon(
                painter = painterResource(card.type.iconId()),
                contentDescription = null,
                tint = Color.Black.copy(alpha = EMPTY_CARD_ICON_ALPHA),
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(40.dp),
            )
        }
        if (userNames.isNotEmpty()) {
            Text(
                text = userNames.joinToString(),
                style = MaterialTheme.typography.labelLarge,
                color = Color.White,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(16.dp)
                    .background(CardUserColor, RoundedCornerShape(8.dp))
                    .padding(horizontal = 6.dp, vertical = 2.dp),
            )
        }
    }
}

private fun usersBorder(isUsed: Boolean, canBeJoined: Boolean): Modifier {
    if (!isUsed) return Modifier
    if (canBeJoined) return Modifier.border(2.dp, CardUserColor.copy(alpha = JOINABLE_BORDER_ALPHA), NoteShape)
    return Modifier.border(3.dp, CardUserColor, NoteShape)
}

@Composable
private fun BoardMessage.toText(): String {
    if (holderName == null) return stringResource(textId)
    return stringResource(textId, holderName)
}

// One board unit is 1 dp.
private fun Offset.toBoardUnits(density: Density) = with(density) { Offset(x.toDp().value, y.toDp().value) }

@Composable
private fun DiagnosticsPanel(connectionState: ConnectionState, syncStatus: SyncStatus, modifier: Modifier = Modifier) {
    val latency = syncStatus.latency
    val latencyText = if (latency == null) {
        stringResource(R.string.latency_unknown)
    } else {
        stringResource(R.string.latency_milliseconds, latency.inWholeMilliseconds)
    }
    val text = stringResource(
        R.string.diagnostics,
        connectionState.name,
        syncStatus.lastSequenceNumber,
        syncStatus.pendingMutationCount,
        latencyText,
    )
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall,
        color = Color.White,
        modifier = modifier
            .background(Color.Black.copy(alpha = 0.5f))
            .padding(horizontal = 8.dp, vertical = 4.dp),
    )
}

private fun Card.isEmpty(): Boolean = when (type) {
    CardType.TEXT -> text.isEmpty()
    CardType.DRAWING -> strokes.isEmpty()
    CardType.LIST -> title.isEmpty() && items.isEmpty()
}

@Composable
private fun HouseMenu(onLeaveHouse: () -> Unit) {
    var isExpanded by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { isExpanded = true }) {
            Icon(
                painter = painterResource(R.drawable.ic_more_vert),
                contentDescription = stringResource(R.string.house_menu),
            )
        }
        DropdownMenu(expanded = isExpanded, onDismissRequest = { isExpanded = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.leave_house)) },
                onClick = {
                    isExpanded = false
                    onLeaveHouse()
                },
            )
        }
    }
}

@Composable
private fun TrashBin(isFingerOver: Boolean, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val backgroundColor = if (isFingerOver) colors.error else colors.errorContainer
    val iconColor = if (isFingerOver) colors.onError else colors.onErrorContainer
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(72.dp)
            .background(backgroundColor, CircleShape),
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_delete),
            contentDescription = stringResource(R.string.trash),
            tint = iconColor,
        )
    }
}
