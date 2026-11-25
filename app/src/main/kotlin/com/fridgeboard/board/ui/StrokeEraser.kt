package com.fridgeboard.board.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.lerp
import com.fridgeboard.shared.board.Stroke
import com.fridgeboard.shared.board.StrokePoint
import kotlin.math.ceil

// How close to a stroke the finger must pass to erase it, in card units: about 6% of the card.
private const val ERASER_RADIUS = 12f

// The finger can jump far between two touch events, so its path is checked in steps short enough
// that no stroke can slip between them.
private const val STEP_LENGTH = ERASER_RADIUS / 2

// The strokes the finger passed over on its way from one position to the next, in card units.
fun strokesTouchedBetween(strokes: List<Stroke>, from: Offset, to: Offset): List<Stroke> {
    val fingerPositions = positionsAlong(from, to)
    return strokes.filter { stroke ->
        val strokePositions = stroke.points.map { point -> point.toOffset() }
        fingerPositions.any { fingerPosition -> isNear(strokePositions, fingerPosition) }
    }
}

private fun positionsAlong(from: Offset, to: Offset): List<Offset> {
    val distance = (to - from).getDistance()
    val stepCount = ceil(distance / STEP_LENGTH).toInt()
    if (stepCount == 0) return listOf(to)

    return (0..stepCount).map { step -> lerp(from, to, step.toFloat() / stepCount) }
}

private fun isNear(strokePositions: List<Offset>, fingerPosition: Offset): Boolean {
    // A tap leaves a stroke of one point, which has no segments.
    if (strokePositions.size == 1) {
        return (fingerPosition - strokePositions.single()).getDistance() <= ERASER_RADIUS
    }
    val segments = strokePositions.zipWithNext()
    return segments.any { (start, end) -> distanceToSegment(fingerPosition, start, end) <= ERASER_RADIUS }
}

private fun distanceToSegment(position: Offset, start: Offset, end: Offset): Float {
    val segment = end - start
    val segmentLengthSquared = segment.x * segment.x + segment.y * segment.y
    if (segmentLengthSquared == 0f) return (position - start).getDistance()

    val fromStart = position - start
    val fractionAlongSegment = (fromStart.x * segment.x + fromStart.y * segment.y) / segmentLengthSquared
    val closestPoint = start + segment * fractionAlongSegment.coerceIn(0f, 1f)
    return (position - closestPoint).getDistance()
}

private fun StrokePoint.toOffset(): Offset = Offset(x.toFloat(), y.toFloat())
