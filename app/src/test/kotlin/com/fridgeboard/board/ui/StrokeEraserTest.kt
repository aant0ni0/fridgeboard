package com.fridgeboard.board.ui

import androidx.compose.ui.geometry.Offset
import com.fridgeboard.shared.board.Stroke
import com.fridgeboard.shared.board.StrokeColor
import com.fridgeboard.shared.board.StrokePoint
import kotlin.test.Test
import kotlin.test.assertEquals

class StrokeEraserTest {
    // A line across the card from left to right, 100 units from the top.
    private val line = stroke("line", StrokePoint(x = 20, y = 100), StrokePoint(x = 180, y = 100))

    @Test
    fun `tap close to a stroke touches it`() {
        val tap = Offset(100f, 110f)

        assertEquals(listOf(line), strokesTouchedBetween(listOf(line), from = tap, to = tap))
    }

    @Test
    fun `tap far from a stroke does not touch it`() {
        val tap = Offset(100f, 130f)

        assertEquals(emptyList(), strokesTouchedBetween(listOf(line), from = tap, to = tap))
    }

    @Test
    fun `tap on a dot touches it`() {
        val dot = stroke("dot", StrokePoint(x = 50, y = 50))
        val tap = Offset(55f, 55f)

        assertEquals(listOf(dot), strokesTouchedBetween(listOf(dot), from = tap, to = tap))
    }

    @Test
    fun `fast swipe touches a stroke it jumps over`() {
        val above = Offset(100f, 20f)
        val below = Offset(100f, 180f)

        assertEquals(listOf(line), strokesTouchedBetween(listOf(line), from = above, to = below))
    }

    @Test
    fun `swipe touches only the strokes it crosses`() {
        val lowerLine = stroke("lower", StrokePoint(x = 20, y = 180), StrokePoint(x = 180, y = 180))
        val above = Offset(100f, 20f)
        val belowFirstLine = Offset(100f, 140f)

        val touchedStrokes = strokesTouchedBetween(listOf(line, lowerLine), from = above, to = belowFirstLine)

        assertEquals(listOf(line), touchedStrokes)
    }

    private fun stroke(id: String, vararg points: StrokePoint) = Stroke(
        id = id,
        points = points.toList(),
        color = StrokeColor.BLACK,
        width = 4f,
        z = 1,
    )
}
