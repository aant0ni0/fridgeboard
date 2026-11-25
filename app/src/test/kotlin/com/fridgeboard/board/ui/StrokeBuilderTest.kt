package com.fridgeboard.board.ui

import com.fridgeboard.shared.board.BoardRules
import com.fridgeboard.shared.board.StrokePoint
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class StrokeBuilderTest {
    @Test
    fun `points are rounded to whole card units`() {
        val builder = StrokeBuilder()

        builder.addPoint(x = 10.4f, y = 20.6f)

        assertEquals(listOf(StrokePoint(x = 10, y = 21)), builder.points)
    }

    @Test
    fun `point beyond the card is moved to its edge`() {
        val builder = StrokeBuilder()

        builder.addPoint(x = -15f, y = 250f)

        assertEquals(listOf(StrokePoint(x = 0, y = 200)), builder.points)
    }

    @Test
    fun `point too close to the previous one is skipped`() {
        val builder = StrokeBuilder()

        builder.addPoint(x = 10f, y = 10f)
        builder.addPoint(x = 11f, y = 11f)
        builder.addPoint(x = 14f, y = 10f)

        assertEquals(listOf(StrokePoint(x = 10, y = 10), StrokePoint(x = 14, y = 10)), builder.points)
    }

    @Test
    fun `stroke is full at the point limit`() {
        val builder = StrokeBuilder()

        repeat(BoardRules.MAX_POINTS_PER_STROKE - 1) { step -> builder.addPoint(x = 0f, y = step * 5f % 200f) }
        assertFalse(builder.isFull)

        builder.addPoint(x = 100f, y = 100f)
        assertTrue(builder.isFull)
    }

    @Test
    fun `stroke can go on from the last point of a full one`() {
        val builder = StrokeBuilder(firstPoint = StrokePoint(x = 50, y = 60))

        assertEquals(listOf(StrokePoint(x = 50, y = 60)), builder.points)
    }
}
