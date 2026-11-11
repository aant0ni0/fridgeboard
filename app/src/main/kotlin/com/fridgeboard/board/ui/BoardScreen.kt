package com.fridgeboard.board.ui

import androidx.compose.foundation.background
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.fridgeboard.shared.board.BoardRules
import com.fridgeboard.shared.board.Card
import com.fridgeboard.shared.board.CardColor

private val FridgeBackground = Color(0xFF9E9E9E)
private val BoardBackground = Color(0xFFF5F5F5)

@Composable
fun BoardScreen(viewModel: BoardViewModel = hiltViewModel()) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    Board(cards = uiState.cards)
}

// One board unit is drawn as 1 dp, so the layout is the same on every screen (D7).
@Composable
private fun Board(cards: List<Card>) {
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(FridgeBackground)
            .clipToBounds(),
    ) {
        val screenSize = Size(constraints.maxWidth.toFloat(), constraints.maxHeight.toFloat())
        val boardSize = with(LocalDensity.current) {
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
            BoardSurface(cards, currentViewport = { viewport })
        }
    }
}

// The viewport is read inside graphicsLayer, so zooming and panning do not recompose the cards.
@Composable
private fun BoardSurface(cards: List<Card>, currentViewport: () -> BoardViewport) {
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
                CardNote(card, Modifier.offset(card.x.dp, card.y.dp))
            }
        }
    }
}

@Composable
private fun CardNote(card: Card, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .size(BoardRules.CARD_SIZE.dp)
            .shadow(elevation = 4.dp)
            .background(card.color.toComposeColor())
            .padding(16.dp),
    ) {
        Text(text = card.text, style = MaterialTheme.typography.headlineSmall, color = Color.Black)
    }
}

private fun CardColor.toComposeColor(): Color = when (this) {
    CardColor.YELLOW -> Color(0xFFFFF59D)
    CardColor.PINK -> Color(0xFFF8BBD0)
    CardColor.BLUE -> Color(0xFFBBDEFB)
    CardColor.GREEN -> Color(0xFFC8E6C9)
}
