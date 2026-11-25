package com.fridgeboard.board.ui

import androidx.compose.runtime.mutableStateListOf
import com.fridgeboard.shared.board.BoardRules
import com.fridgeboard.shared.board.StrokePoint
import java.util.UUID
import kotlin.math.hypot
import kotlin.math.roundToInt

// A point closer than this to the previous one adds nothing visible, only size
private const val MIN_POINT_DISTANCE = 3f

// Collects the points of the stroke being drawn, in card units. The list is Compose state, so the screen
// redraws the stroke as it grows.
class StrokeBuilder(firstPoint: StrokePoint? = null) {
    // Known from the first point, so the live stroke and the saved one are the same stroke for the others.
    val id: String = UUID.randomUUID().toString()

    private val collectedPoints = mutableStateListOf<StrokePoint>()

    val points: List<StrokePoint> get() = collectedPoints

    val isFull: Boolean get() = collectedPoints.size >= BoardRules.MAX_POINTS_PER_STROKE

    init {
        if (firstPoint != null) collectedPoints.add(firstPoint)
    }

    // A finger beyond the card is drawn at its edge, so the server never refuses the stroke for it.
    fun addPoint(x: Float, y: Float) {
        val point = StrokePoint(x = clampToCard(x), y = clampToCard(y))
        val lastPoint = collectedPoints.lastOrNull()
        if (lastPoint != null && distanceBetween(lastPoint, point) < MIN_POINT_DISTANCE) return

        collectedPoints.add(point)
    }

    private fun clampToCard(coordinate: Float): Int {
        val cardSize = BoardRules.CARD_SIZE.toInt()
        return coordinate.roundToInt().coerceIn(0, cardSize)
    }

    private fun distanceBetween(first: StrokePoint, second: StrokePoint): Float {
        val horizontalDistance = (second.x - first.x).toFloat()
        val verticalDistance = (second.y - first.y).toFloat()
        return hypot(horizontalDistance, verticalDistance)
    }
}
