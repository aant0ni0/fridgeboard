package com.fridgeboard.board.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke as LineStyle
import com.fridgeboard.shared.board.BoardRules
import com.fridgeboard.shared.board.Stroke
import com.fridgeboard.shared.board.StrokeColor
import com.fridgeboard.shared.board.StrokePoint

// Every drawing card uses the same width, in card units.
const val STROKE_WIDTH = 4f

// Strokes are stored in card units (0–CARD_SIZE), so they are scaled to the space they are drawn in:
// the small card on the board or the big drawing area of an open card.
fun DrawScope.drawStrokes(strokes: List<Stroke>) {
    for (stroke in strokes) {
        drawStroke(stroke.points, stroke.color, stroke.width)
    }
}

fun DrawScope.drawStroke(points: List<StrokePoint>, color: StrokeColor, width: Float) {
    if (points.isEmpty()) return

    val scale = size.width / BoardRules.CARD_SIZE
    val lineColor = color.toComposeColor()
    val lineWidth = width * scale

    // A single tap leaves one point, which is drawn as a dot.
    if (points.size == 1) {
        drawCircle(lineColor, radius = lineWidth / 2, center = points.single().toOffset(scale))
        return
    }

    val lineStyle = LineStyle(width = lineWidth, cap = StrokeCap.Round, join = StrokeJoin.Round)
    drawPath(smoothPath(points, scale), lineColor, style = lineStyle)
}

// Curves through the middles of neighbouring points, so a stroke looks smooth instead of broken into straight lines.
private fun smoothPath(points: List<StrokePoint>, scale: Float): Path {
    val path = Path()
    val firstPoint = points.first().toOffset(scale)
    path.moveTo(firstPoint.x, firstPoint.y)
    for (index in 1 until points.size) {
        val previousPoint = points[index - 1].toOffset(scale)
        val currentPoint = points[index].toOffset(scale)
        val middlePoint = (previousPoint + currentPoint) / 2f
        path.quadraticTo(previousPoint.x, previousPoint.y, middlePoint.x, middlePoint.y)
    }
    val lastPoint = points.last().toOffset(scale)
    path.lineTo(lastPoint.x, lastPoint.y)
    return path
}

private fun StrokePoint.toOffset(scale: Float) = Offset(x * scale, y * scale)
