package com.fridgeboard.board.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import kotlin.math.min

private const val MAX_ZOOM = 3f

data class BoardViewport(
    val screenSize: Size,
    val boardSize: Size,
    val scale: Float = 1f,
    val offset: Offset = Offset.Zero,
) {
    fun zoomAndPan(zoomChange: Float, panChange: Offset, zoomCenter: Offset): BoardViewport {
        val newScale = (scale * zoomChange).coerceIn(fitScale(), fitScale() * MAX_ZOOM)
        // Moves the board so the point under the fingers stays under the fingers.
        val zoomedOffset = zoomCenter - (zoomCenter - offset) * (newScale / scale)
        return copy(scale = newScale, offset = keepBoardOnScreen(zoomedOffset + panChange, newScale))
    }

    fun fitWholeBoard(): BoardViewport {
        val wholeBoardScale = fitScale()
        return copy(scale = wholeBoardScale, offset = keepBoardOnScreen(Offset.Zero, wholeBoardScale))
    }

    fun visibleBoardArea(): Rect {
        val screenTopLeft = (Offset.Zero - offset) / scale
        val screenBottomRight = (Offset(screenSize.width, screenSize.height) - offset) / scale
        val wholeBoard = Rect(Offset.Zero, boardSize)
        return Rect(screenTopLeft, screenBottomRight).intersect(wholeBoard)
    }

    private fun fitScale(): Float = min(screenSize.width / boardSize.width, screenSize.height / boardSize.height)

    private fun keepBoardOnScreen(offset: Offset, scale: Float) = Offset(
        x = keepAxisOnScreen(offset.x, boardLength = boardSize.width * scale, screenLength = screenSize.width),
        y = keepAxisOnScreen(offset.y, boardLength = boardSize.height * scale, screenLength = screenSize.height),
    )

    private fun keepAxisOnScreen(position: Float, boardLength: Float, screenLength: Float): Float =
        if (boardLength <= screenLength) {
            (screenLength - boardLength) / 2
        } else {
            position.coerceIn(screenLength - boardLength, 0f)
        }
}
