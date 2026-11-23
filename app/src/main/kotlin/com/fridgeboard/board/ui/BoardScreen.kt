package com.fridgeboard.board.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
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
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.fridgeboard.BuildConfig
import com.fridgeboard.R
import com.fridgeboard.board.data.ConnectionState
import com.fridgeboard.house.ui.InviteDialog
import com.fridgeboard.shared.board.BoardRules
import com.fridgeboard.shared.board.Card
import com.fridgeboard.sync.SyncStatus

private val FridgeBackground = Color(0xFF9E9E9E)
private val BoardBackground = Color(0xFFF5F5F5)
private val CardUserColor = Color(0xFF1565C0)

@Composable
fun BoardScreen(inviteCode: String, viewModel: BoardViewModel = hiltViewModel()) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    var isInviteShown by rememberSaveable { mutableStateOf(false) }

    val message = uiState.message
    if (message != null) {
        val text = message.toText()
        LaunchedEffect(message) {
            snackbarHostState.showSnackbar(text)
            viewModel.messageShown()
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        containerColor = FridgeBackground,
    ) { innerPadding ->
        Box(modifier = Modifier.padding(innerPadding)) {
            Board(
                cards = uiState.cards,
                cardUserNames = uiState.cardUserNames,
                isReadOnly = uiState.isReadOnly,
                onAddCard = viewModel::addCard,
                onStartMovingCard = viewModel::startMovingCard,
                onDragCard = viewModel::dragCard,
                onMoveCard = viewModel::moveCard,
                onCancelMovingCard = viewModel::cancelMovingCard,
                onOpenCard = viewModel::openCard,
            )
            if (BuildConfig.DEBUG) {
                DiagnosticsPanel(
                    connectionState = uiState.connectionState,
                    syncStatus = uiState.syncStatus,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(16.dp),
                )
            }
            if (uiState.onlineNames.isNotEmpty()) {
                Text(
                    text = stringResource(R.string.online_members, uiState.onlineNames.joinToString()),
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(24.dp),
                )
            }
            if (uiState.isReadOnly) {
                Text(
                    text = stringResource(R.string.view_only_without_connection),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    // At the bottom, where the list of people online and the add button are empty without a connection.
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 32.dp)
                        .background(MaterialTheme.colorScheme.errorContainer)
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
            FilledTonalButton(
                onClick = { isInviteShown = true },
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(16.dp),
            ) {
                Text(stringResource(R.string.invite))
            }
        }
    }

    if (isInviteShown) {
        InviteDialog(inviteCode = inviteCode, onClose = { isInviteShown = false })
    }

    val openCard = uiState.openCard
    if (openCard != null) {
        CardEditDialog(
            card = openCard,
            onTextChange = viewModel::changeOpenCardText,
            onClose = viewModel::closeCardAndSaveText,
            onColorChange = viewModel::changeOpenCardColor,
            onDelete = viewModel::deleteOpenCard,
        )
    }
}

// One board unit is drawn as 1 dp, so the layout is the same on every screen (D7).
@Composable
private fun Board(
    cards: List<Card>,
    cardUserNames: Map<String, String>,
    isReadOnly: Boolean,
    onAddCard: (visibleCenter: Offset) -> Unit,
    onStartMovingCard: (cardId: String) -> Unit,
    onDragCard: (cardId: String, x: Float, y: Float) -> Unit,
    onMoveCard: (cardId: String, x: Float, y: Float) -> Unit,
    onCancelMovingCard: (cardId: String) -> Unit,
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
                isReadOnly = isReadOnly,
                currentViewport = { viewport },
                onStartMovingCard = onStartMovingCard,
                onDragCard = onDragCard,
                onMoveCard = onMoveCard,
                onCancelMovingCard = onCancelMovingCard,
                onOpenCard = onOpenCard,
            )
        }

        if (!isReadOnly) {
            val addCardDescription = stringResource(R.string.add_card)
            FloatingActionButton(
                onClick = { onAddCard(viewport.visibleBoardCenter().toBoardUnits(density)) },
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(16.dp)
                    .semantics { contentDescription = addCardDescription },
            ) {
                Text(text = "+", style = MaterialTheme.typography.headlineMedium)
            }
        }
    }
}

// The viewport is read inside graphicsLayer, so zooming and panning do not recompose the cards.
@Composable
private fun BoardSurface(
    cards: List<Card>,
    cardUserNames: Map<String, String>,
    isReadOnly: Boolean,
    currentViewport: () -> BoardViewport,
    onStartMovingCard: (cardId: String) -> Unit,
    onDragCard: (cardId: String, x: Float, y: Float) -> Unit,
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
            .background(BoardBackground),
    ) {
        cards.forEach { card ->
            key(card.id) {
                val userName = cardUserNames[card.id]
                CardNote(
                    card = card,
                    userName = userName,
                    isTouchable = !isReadOnly && userName == null,
                    onStartMove = { onStartMovingCard(card.id) },
                    onDrag = { x, y -> onDragCard(card.id, x, y) },
                    onMove = { x, y -> onMoveCard(card.id, x, y) },
                    onCancelMove = { onCancelMovingCard(card.id) },
                    onOpen = { onOpenCard(card.id) },
                )
            }
        }
    }
}

// userName is set when someone else is using the card: it gets a border with their name.
@Composable
private fun CardNote(
    card: Card,
    userName: String?,
    isTouchable: Boolean,
    onStartMove: () -> Unit,
    onDrag: (x: Float, y: Float) -> Unit,
    onMove: (x: Float, y: Float) -> Unit,
    onCancelMove: () -> Unit,
    onOpen: () -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    var isDragged by remember { mutableStateOf(false) }
    var dragDistance by remember { mutableStateOf(Offset.Zero) }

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

    val shownX = BoardRules.clampX(card.x + dragDistance.x)
    val shownY = BoardRules.clampY(card.y + dragDistance.y)

    Box(
        modifier = Modifier
            .offset(shownX.dp, shownY.dp)
            .zIndex(if (isDragged) 1f else 0f)
            .size(BoardRules.CARD_SIZE.dp)
            .shadow(elevation = if (isDragged) 12.dp else 4.dp)
            .background(card.color.toComposeColor())
            .then(if (userName != null) Modifier.border(3.dp, CardUserColor) else Modifier)
            // Restarts when the card changes, so a drag always starts from its current position.
            .pointerInput(card, isTouchable) {
                if (!isTouchable) return@pointerInput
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
                            onDrag(card.x + dragDistance.x, card.y + dragDistance.y)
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
            .pointerInput(card.id, isTouchable) {
                if (!isTouchable) return@pointerInput
                detectTapGestures(onTap = { onOpen() })
            }
            .padding(16.dp),
    ) {
        Text(text = card.text, style = MaterialTheme.typography.headlineSmall, color = Color.Black)
        if (userName != null) {
            Text(
                text = userName,
                style = MaterialTheme.typography.labelLarge,
                color = Color.White,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .background(CardUserColor)
                    .padding(horizontal = 6.dp, vertical = 2.dp),
            )
        }
    }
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
