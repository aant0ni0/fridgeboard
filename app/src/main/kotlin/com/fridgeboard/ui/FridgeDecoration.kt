package com.fridgeboard.ui

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp

private val Enamel = Color(0xFFFAF8F3)
private val DoorEdge = Color(0xFFCFD8CE)
private val HandleShade = Color(0xFF81958A)

fun Modifier.fridgeDoorFinish(): Modifier = drawWithCache {
    val enamelFinish = Brush.horizontalGradient(
        0f to DoorEdge,
        0.018f to Enamel,
        0.5f to Color(0xFFFFFEFA),
        0.982f to Enamel,
        1f to DoorEdge,
    )
    onDrawBehind { drawFridgeDoor(enamelFinish) }
}

@Composable
fun FridgeIllustration(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        drawFridgeDoor(Brush.horizontalGradient(listOf(Enamel, Color.White, Enamel)))
        drawPaperNote(Offset(size.width * 0.21f, size.height * 0.18f), Color(0xFFFFE9A6))
        drawPaperNote(Offset(size.width * 0.55f, size.height * 0.34f), Color(0xFFF3CDCF))
        drawPaperNote(Offset(size.width * 0.24f, size.height * 0.61f), Color(0xFFCEE3EE))
    }
}

private fun DrawScope.drawFridgeDoor(enamelFinish: Brush) {
    val radius = CornerRadius(size.width * 0.045f)
    drawRoundRect(brush = enamelFinish, cornerRadius = radius)
    drawRoundRect(
        color = DoorEdge,
        cornerRadius = radius,
        style = Stroke(width = (size.width * 0.002f).coerceAtLeast(0.5.dp.toPx())),
    )
    val handlePosition = Offset(size.width * 0.025f, size.height * 0.42f)
    val handleSize = Size(size.width * 0.022f, size.height * 0.15f)
    val handleRadius = CornerRadius(handleSize.width / 2)
    drawRoundRect(
        color = HandleShade.copy(alpha = 0.18f),
        topLeft = handlePosition + Offset(handleSize.width * 0.2f, handleSize.width * 0.2f),
        size = handleSize,
        cornerRadius = handleRadius,
    )
    val handleFinish = Brush.horizontalGradient(
        colors = listOf(HandleShade, Color(0xFFF3F5EF), HandleShade),
        startX = handlePosition.x,
        endX = handlePosition.x + handleSize.width,
    )
    drawRoundRect(handleFinish, topLeft = handlePosition, size = handleSize, cornerRadius = handleRadius)
}

private fun DrawScope.drawPaperNote(position: Offset, color: Color) {
    val paperSize = Size(size.width * 0.27f, size.width * 0.27f)
    val radius = CornerRadius(size.width * 0.018f)
    drawRoundRect(
        color = HandleShade.copy(alpha = 0.14f),
        topLeft = position + Offset(0f, size.width * 0.012f),
        size = paperSize,
        cornerRadius = radius,
    )
    drawRoundRect(color, topLeft = position, size = paperSize, cornerRadius = radius)
    drawRedMagnet(
        center = position + Offset(paperSize.width / 2, paperSize.height * 0.12f),
        radius = size.width * 0.024f,
    )
}

@Composable
fun NoteMagnet(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        drawRedMagnet(center = center, radius = size.minDimension * 0.39f)
    }
}

private fun DrawScope.drawRedMagnet(center: Offset, radius: Float) {
    drawCircle(
        color = Color(0xFF562A22).copy(alpha = 0.24f),
        radius = radius * 1.06f,
        center = center + Offset(radius * 0.12f, radius * 0.24f),
    )
    drawCircle(
        color = Color(0xFF8B2525),
        radius = radius,
        center = center + Offset(0f, radius * 0.1f),
    )
    val redFinish = Brush.radialGradient(
        colors = listOf(Color(0xFFF47864), Color(0xFFD6473E), Color(0xFFAD2D2C)),
        center = center - Offset(radius * 0.35f, radius * 0.4f),
        radius = radius * 1.8f,
    )
    drawCircle(brush = redFinish, radius = radius, center = center)
    drawOval(
        color = Color.White.copy(alpha = 0.35f),
        topLeft = center - Offset(radius * 0.55f, radius * 0.65f),
        size = Size(radius * 0.85f, radius * 0.3f),
    )
}
