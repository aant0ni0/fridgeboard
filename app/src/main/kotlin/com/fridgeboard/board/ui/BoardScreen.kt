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
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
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
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.fridgeboard.R
import com.fridgeboard.house.ui.InviteDialog
import com.fridgeboard.house.ui.LeaveHouseDialog
import com.fridgeboard.shared.board.BoardRules
import com.fridgeboard.shared.board.Card
import com.fridgeboard.shared.board.CardType
import com.fridgeboard.shared.board.Stroke
import com.fridgeboard.ui.FridgeIllustration
import com.fridgeboard.ui.NoteMagnet
import com.fridgeboard.ui.fridgeDoorFinish

private val CardUserColor = Color(0xFF315C4C)
private val NoteShape = RoundedCornerShape(8.dp)
private const val EMPTY_CARD_ICON_ALPHA = 0.25f
private const val JOINABLE_BORDER_ALPHA = 0.5f
private const val CARD_OVER_TRASH_SCALE = 0.5f

@Composable
fun BoardScreen(viewModel: BoardViewModel = hiltViewModel()) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    var isInviteShown by rememberSaveable { mutableStateOf(false) }
    var isLeaveConfirmationShown by rememberSaveable { mutableStateOf(false) }
    var isAboutShown by rememberSaveable { mutableStateOf(false) }
    var isDiagnosticsShown by rememberSaveable { mutableStateOf(false) }

    // While a card is dragged, the trash replaces the footer below the fridge. The card on the fridge hides,
    // and a copy of it follows the finger above the whole screen, so it can reach the trash while the fridge
    // still clips everything else. Dropped over the trash the card is deleted, anywhere else it stays.
    var draggedCard by remember { mutableStateOf<DraggedCard?>(null) }
    var isFingerOverTrash by remember { mutableStateOf(false) }
    var trashBounds by remember { mutableStateOf(Rect.Zero) }

    fun stopDragging() {
        draggedCard = null
        isFingerOverTrash = false
    }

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

    Box {
        Scaffold(
            snackbarHost = { SnackbarHost(snackbarHostState) },
            containerColor = MaterialTheme.colorScheme.secondaryContainer,
            topBar = {
                BoardHeader(
                    houseName = uiState.houseName,
                    onInvite = { isInviteShown = true },
                    onShowAbout = { isAboutShown = true },
                    onLeaveHouse = { isLeaveConfirmationShown = true },
                )
            },
            bottomBar = {
                Box {
                    BoardStatusBar(
                        onlineNames = uiState.onlineNames,
                        isReadOnly = uiState.isReadOnly,
                        connectionState = uiState.connectionState,
                        onShowDiagnostics = { isDiagnosticsShown = true },
                    )
                    // Covers the footer without changing its height, so the fridge does not resize mid-drag.
                    if (draggedCard != null) {
                        TrashBar(
                            isFingerOver = isFingerOverTrash,
                            modifier = Modifier
                                .matchParentSize()
                                .onGloballyPositioned { coordinates -> trashBounds = coordinates.boundsInRoot() },
                        )
                    }
                }
            },
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .padding(innerPadding)
                    .padding(8.dp)
                    .shadow(3.dp, RoundedCornerShape(20.dp))
                    .clip(RoundedCornerShape(20.dp))
                    .fridgeDoorFinish(),
            ) {
                if (uiState.isLoading) {
                    BoardLoading()
                } else {
                    Board(
                        cards = uiState.cards,
                        cardUserNames = uiState.cardUserNames,
                        strokesBeingDrawn = uiState.strokesBeingDrawn,
                        isReadOnly = uiState.isReadOnly,
                        onAddCard = viewModel::addCard,
                        onStartMovingCard = { cardId, cardOnScreen ->
                            draggedCard = DraggedCard(cardId, cardOnScreen)
                            viewModel.startMovingCard(cardId)
                        },
                        onDragCard = { cardId, x, y, fingerOnScreen, cardOnScreen ->
                            draggedCard = DraggedCard(cardId, cardOnScreen)
                            isFingerOverTrash = trashBounds.contains(fingerOnScreen)
                            viewModel.dragCard(cardId, x, y)
                        },
                        onMoveCard = { cardId, x, y ->
                            if (isFingerOverTrash) {
                                viewModel.deleteMovedCard(cardId)
                            } else {
                                viewModel.moveCard(cardId, x, y)
                            }
                            stopDragging()
                        },
                        onCancelMovingCard = { cardId ->
                            stopDragging()
                            viewModel.cancelMovingCard(cardId)
                        },
                        onOpenCard = viewModel::openCard,
                        onInvite = { isInviteShown = true },
                    )
                }
            }
        }

        val shownDraggedCard = draggedCard
        val cardBeingDragged = uiState.cards.find { card -> card.id == shownDraggedCard?.cardId }
        if (shownDraggedCard != null && cardBeingDragged != null) {
            DraggedCardCopy(
                card = cardBeingDragged,
                strokesBeingDrawn = uiState.strokesBeingDrawn[cardBeingDragged.id].orEmpty(),
                cardOnScreen = shownDraggedCard.cardOnScreen,
                isOverTrash = isFingerOverTrash,
            )
        }
    }

    if (isInviteShown) {
        InviteDialog(inviteCode = uiState.inviteCode, onClose = { isInviteShown = false })
    }

    if (isAboutShown) {
        AboutDialog(
            onShowDiagnostics = {
                isAboutShown = false
                isDiagnosticsShown = true
            },
            onClose = { isAboutShown = false },
        )
    }

    if (isDiagnosticsShown) {
        DiagnosticsDialog(uiState.connectionState, uiState.syncStatus, onClose = { isDiagnosticsShown = false })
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
private fun BoardHeader(houseName: String?, onInvite: () -> Unit, onShowAbout: () -> Unit, onLeaveHouse: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.background)
            .windowInsetsPadding(systemBarsAndCutout.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                houseName ?: stringResource(R.string.app_name),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 0.5.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                stringResource(R.string.board_subtitle),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        HouseMenu(onInvite = onInvite, onShowAbout = onShowAbout, onLeaveHouse = onLeaveHouse)
    }
}

// Shown only while the phone has no board of the house at all (D68).
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun BoardLoading() {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        ContainedLoadingIndicator()
        Text(
            stringResource(R.string.loading_board),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

// One board unit is drawn as 1 dp, so the layout is the same on every screen (D7).
@Composable
private fun Board(
    cards: List<Card>,
    cardUserNames: Map<String, List<String>>,
    strokesBeingDrawn: Map<String, List<Stroke>>,
    isReadOnly: Boolean,
    onAddCard: (visibleArea: Rect, cardType: CardType) -> Unit,
    onStartMovingCard: (cardId: String, cardOnScreen: CardOnScreen) -> Unit,
    onDragCard: (cardId: String, x: Float, y: Float, fingerOnScreen: Offset, cardOnScreen: CardOnScreen) -> Unit,
    onMoveCard: (cardId: String, x: Float, y: Float) -> Unit,
    onCancelMovingCard: (cardId: String) -> Unit,
    onOpenCard: (cardId: String) -> Unit,
    onInvite: () -> Unit,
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
                onStartMovingCard = onStartMovingCard,
                onDragCard = onDragCard,
                onMoveCard = onMoveCard,
                onCancelMovingCard = onCancelMovingCard,
                onOpenCard = onOpenCard,
            )
        }

        if (cards.isEmpty()) {
            EmptyFridge(onInvite = onInvite, modifier = Modifier.align(Alignment.Center))
        }

        if (!isReadOnly) {
            CardTypeMenu(
                onAddCard = { cardType -> onAddCard(viewport.visibleBoardArea().toBoardUnits(density), cardType) },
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
    onStartMovingCard: (cardId: String, cardOnScreen: CardOnScreen) -> Unit,
    onDragCard: (cardId: String, x: Float, y: Float, fingerOnScreen: Offset, cardOnScreen: CardOnScreen) -> Unit,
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
            .clipToBounds(),
    ) {
        cards.forEach { card ->
            key(card.id) {
                val userNames = cardUserNames[card.id].orEmpty()
                val isUsedByOthers = userNames.isNotEmpty()
                // Nobody can move a card someone else is using, even one that may be joined.
                CardNote(
                    card = card,
                    userNames = userNames,
                    strokesBeingDrawn = strokesBeingDrawn[card.id].orEmpty(),
                    canMove = !isReadOnly && !isUsedByOthers,
                    canOpen = !isReadOnly && (!isUsedByOthers || card.type.canBeJoined),
                    canTap = !isReadOnly,
                    onStartMove = { cardOnScreen -> onStartMovingCard(card.id, cardOnScreen) },
                    onDrag = { x, y, fingerOnScreen, cardOnScreen ->
                        onDragCard(card.id, x, y, fingerOnScreen, cardOnScreen)
                    },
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
    canTap: Boolean,
    onStartMove: (cardOnScreen: CardOnScreen) -> Unit,
    onDrag: (x: Float, y: Float, fingerOnScreen: Offset, cardOnScreen: CardOnScreen) -> Unit,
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

    // A dragged card follows the finger also off the board; what the others see stays inside the board.
    val shownX = card.x + dragDistance.x
    val shownY = card.y + dragDistance.y
    val description = cardDescription(card, userNames)
    val openLabel = stringResource(R.string.open_card)

    Box(
        modifier = Modifier
            .offset(shownX.dp, shownY.dp)
            .zIndex(if (isDragged) 1f else 0f)
            .size(BoardRules.CARD_SIZE.dp)
            .onGloballyPositioned { coordinates -> cardCoordinates = coordinates }
            // TalkBack and UI tests see one element with a description; a tap gesture alone is not announced.
            .clearAndSetSemantics {
                contentDescription = description
                if (canOpen) {
                    onClick(label = openLabel) {
                        onOpen()
                        true
                    }
                }
            }
            // Restarts when the card changes, so a drag always starts from its current position.
            .pointerInput(card, canMove) {
                if (!canMove) return@pointerInput
                try {
                    detectDragGesturesAfterLongPress(
                        onDragStart = {
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            isDragged = true
                            onStartMove(cardCoordinates.toCardOnScreen())
                        },
                        onDrag = { change, dragAmount ->
                            change.consume()
                            dragDistance += dragAmount.toBoardUnits(this)
                            val fingerOnScreen = cardCoordinates?.localToRoot(change.position) ?: Offset.Unspecified
                            val boardX = BoardRules.clampX(card.x + dragDistance.x)
                            val boardY = BoardRules.clampY(card.y + dragDistance.y)
                            onDrag(boardX, boardY, fingerOnScreen, cardCoordinates.toCardOnScreen())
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
            // A card someone else is using also takes the tap, so the board can say who is using it.
            .pointerInput(card.id, canTap) {
                if (!canTap) return@pointerInput
                detectTapGestures(onTap = { onOpen() })
            }
            // Hidden while dragged: its copy above the screen is shown instead (DraggedCardCopy).
            .graphicsLayer { alpha = if (isDragged) 0f else 1f },
    ) {
        CardNoteLook(card, userNames, strokesBeingDrawn, canBeJoined = canOpen, isLifted = false)
    }
}

// What a card looks like, without its place on the board or its gestures.
@Composable
private fun CardNoteLook(
    card: Card,
    userNames: List<String>,
    strokesBeingDrawn: List<Stroke>,
    canBeJoined: Boolean,
    isLifted: Boolean,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .shadow(elevation = if (isLifted) 12.dp else 2.dp, shape = NoteShape)
            .clip(NoteShape)
            .background(card.color.toComposeColor())
            .then(usersBorder(isUsed = userNames.isNotEmpty(), canBeJoined = canBeJoined)),
    ) {
        Box(modifier = Modifier.fillMaxSize().padding(top = 16.dp)) {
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

                CardType.DRAWING -> Canvas(modifier = Modifier.size(160.dp).align(Alignment.Center)) {
                    drawStrokes(card.strokes)
                    drawStrokes(strokesBeingDrawn)
                }
            }
        }
        NoteMagnet(
            modifier = Modifier.align(Alignment.TopCenter).padding(top = 3.dp).size(28.dp),
        )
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

@Composable
private fun cardDescription(card: Card, userNames: List<String>): String {
    val content = cardContentDescription(card)
    if (userNames.isEmpty()) return content
    return stringResource(R.string.card_used_by_description, content, userNames.joinToString())
}

@Composable
private fun cardContentDescription(card: Card): String {
    if (card.isEmpty()) {
        return when (card.type) {
            CardType.TEXT -> stringResource(R.string.empty_text_card_description)
            CardType.DRAWING -> stringResource(R.string.empty_drawing_card_description)
            CardType.LIST -> stringResource(R.string.empty_list_card_description)
        }
    }
    return when (card.type) {
        CardType.TEXT -> stringResource(R.string.text_card_description, card.text)

        CardType.DRAWING -> pluralStringResource(
            R.plurals.drawing_card_description,
            card.strokes.size,
            card.strokes.size,
        )

        CardType.LIST -> listCardDescription(card)
    }
}

@Composable
private fun listCardDescription(card: Card): String {
    val checkedCount = card.items.count { item -> item.checked }
    val itemCount = card.items.size
    if (card.title.isEmpty()) return stringResource(R.string.untitled_list_card_description, checkedCount, itemCount)
    return stringResource(R.string.list_card_description, card.title, checkedCount, itemCount)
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

private fun Rect.toBoardUnits(density: Density) = Rect(topLeft.toBoardUnits(density), bottomRight.toBoardUnits(density))

private fun Card.isEmpty(): Boolean = when (type) {
    CardType.TEXT -> text.isEmpty()
    CardType.DRAWING -> strokes.isEmpty()
    CardType.LIST -> title.isEmpty() && items.isEmpty()
}

@Composable
private fun HouseMenu(onInvite: () -> Unit, onShowAbout: () -> Unit, onLeaveHouse: () -> Unit) {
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
                text = { Text(stringResource(R.string.invite)) },
                onClick = {
                    isExpanded = false
                    onInvite()
                },
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.about)) },
                onClick = {
                    isExpanded = false
                    onShowAbout()
                },
            )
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

// A new house has an empty fridge, so inviting is offered right there (D69).
@Composable
private fun EmptyFridge(onInvite: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        FridgeIllustration(Modifier.size(96.dp, 128.dp))
        Text(stringResource(R.string.empty_board_title), style = MaterialTheme.typography.titleLarge)
        Text(stringResource(R.string.empty_board_hint), style = MaterialTheme.typography.bodyLarge)
        FilledTonalButton(onClick = onInvite) {
            Text(stringResource(R.string.invite))
        }
    }
}

@Composable
private fun TrashBar(isFingerOver: Boolean, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val barColor = if (isFingerOver) colors.error else colors.errorContainer
    val contentColor = if (isFingerOver) colors.onError else colors.onErrorContainer
    Box(
        modifier = modifier
            .background(colors.secondaryContainer)
            .windowInsetsPadding(systemBarsAndCutout.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))
            .padding(horizontal = 16.dp, vertical = 4.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .background(barColor, RoundedCornerShape(24.dp)),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_delete),
                contentDescription = null,
                tint = contentColor,
            )
            Text(
                stringResource(R.string.trash),
                style = MaterialTheme.typography.labelLarge,
                color = contentColor,
            )
        }
    }
}

// Where a card is drawn on the screen: its top left corner and how much the board is zoomed.
private data class CardOnScreen(val topLeft: Offset, val scale: Float)

private data class DraggedCard(val cardId: String, val cardOnScreen: CardOnScreen)

private fun LayoutCoordinates?.toCardOnScreen(): CardOnScreen {
    if (this == null) return CardOnScreen(Offset.Zero, 1f)
    val topLeft = localToRoot(Offset.Zero)
    val topRight = localToRoot(Offset(size.width.toFloat(), 0f))
    val scale = (topRight.x - topLeft.x) / size.width
    return CardOnScreen(topLeft, scale)
}

// Drawn above the whole screen, so the dragged card can leave the fridge while the fridge clips the other cards.
@Composable
private fun DraggedCardCopy(
    card: Card,
    strokesBeingDrawn: List<Stroke>,
    cardOnScreen: CardOnScreen,
    isOverTrash: Boolean,
) {
    val trashScale by animateFloatAsState(if (isOverTrash) CARD_OVER_TRASH_SCALE else 1f, label = "card over trash")
    Box(
        modifier = Modifier
            .wrapContentSize(Alignment.TopStart, unbounded = true)
            .graphicsLayer {
                transformOrigin = TransformOrigin(0f, 0f)
                translationX = cardOnScreen.topLeft.x
                translationY = cardOnScreen.topLeft.y
                scaleX = cardOnScreen.scale
                scaleY = cardOnScreen.scale
            }
            .requiredSize(BoardRules.CARD_SIZE.dp)
            .graphicsLayer {
                scaleX = trashScale
                scaleY = trashScale
                alpha = trashScale
            },
    ) {
        CardNoteLook(card, userNames = emptyList(), strokesBeingDrawn, canBeJoined = false, isLifted = true)
    }
}
