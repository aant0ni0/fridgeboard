package com.fridgeboard.board.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import kotlin.test.Test
import kotlin.test.assertEquals

class BoardViewportTest {
    private val screenSize = Size(width = 500f, height = 1000f)
    private val boardSize = Size(width = 1000f, height = 1600f)

    @Test
    fun `whole board fits the screen and is centered`() {
        val viewport = BoardViewport(screenSize, boardSize).fitWholeBoard()

        assertEquals(0.5f, viewport.scale)
        assertEquals(Offset(x = 0f, y = 100f), viewport.offset)
    }

    @Test
    fun `visible part of the fitted board is the whole board`() {
        val viewport = BoardViewport(screenSize, boardSize).fitWholeBoard()

        assertEquals(Rect(Offset.Zero, boardSize), viewport.visibleBoardArea())
    }

    @Test
    fun `zooming out stops at the whole board`() {
        val wholeBoard = BoardViewport(screenSize, boardSize).fitWholeBoard()

        val zoomedOut = wholeBoard.zoomAndPan(zoomChange = 0.1f, panChange = Offset.Zero, zoomCenter = Offset.Zero)

        assertEquals(wholeBoard, zoomedOut)
    }

    @Test
    fun `zooming in stops at three times the whole board`() {
        val wholeBoard = BoardViewport(screenSize, boardSize).fitWholeBoard()

        val zoomedIn = wholeBoard.zoomAndPan(zoomChange = 100f, panChange = Offset.Zero, zoomCenter = Offset.Zero)

        assertEquals(1.5f, zoomedIn.scale)
    }

    @Test
    fun `panning stops at the edge of the board`() {
        val zoomedIn = BoardViewport(screenSize, boardSize).fitWholeBoard()
            .zoomAndPan(zoomChange = 2f, panChange = Offset.Zero, zoomCenter = Offset.Zero)

        val pannedFarRight = zoomedIn.zoomAndPan(zoomChange = 1f, panChange = Offset(10_000f, 0f), Offset.Zero)
        val pannedFarLeft = zoomedIn.zoomAndPan(zoomChange = 1f, panChange = Offset(-10_000f, 0f), Offset.Zero)

        assertEquals(0f, pannedFarRight.offset.x)
        assertEquals(screenSize.width - boardSize.width * zoomedIn.scale, pannedFarLeft.offset.x)
    }

    @Test
    fun `point under the fingers stays in place while zooming`() {
        val zoomedIn = BoardViewport(screenSize, boardSize).fitWholeBoard()
            .zoomAndPan(zoomChange = 2f, panChange = Offset.Zero, zoomCenter = Offset.Zero)
        val fingers = Offset(250f, 500f)
        val boardPointUnderFingers = (fingers - zoomedIn.offset) / zoomedIn.scale

        val zoomedFurther = zoomedIn.zoomAndPan(zoomChange = 1.2f, panChange = Offset.Zero, zoomCenter = fingers)

        assertEquals(fingers, boardPointUnderFingers * zoomedFurther.scale + zoomedFurther.offset)
    }
}
