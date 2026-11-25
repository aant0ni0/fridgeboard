package com.fridgeboard.board.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.fridgeboard.R
import com.fridgeboard.shared.board.BoardRules
import com.fridgeboard.shared.board.Stroke
import com.fridgeboard.shared.board.StrokeColor
import com.fridgeboard.shared.board.StrokePoint

// The drawing area of an open drawing card. The saved strokes are in their own graphics layer, so they are drawn
// again only when they change; the strokes still being drawn, one's own and the others', are redrawn as they grow.
@Composable
fun DrawingCanvas(
    strokes: List<Stroke>,
    strokesBeingDrawn: List<Stroke>,
    penColor: StrokeColor,
    onStrokeChanged: (strokeId: String, points: List<StrokePoint>) -> Unit,
    onStrokeFinished: (strokeId: String, points: List<StrokePoint>) -> Unit,
    modifier: Modifier = Modifier,
) {
    var strokeInProgress by remember { mutableStateOf<StrokeBuilder?>(null) }
    val currentPenColor by rememberUpdatedState(penColor)
    val currentOnStrokeChanged by rememberUpdatedState(onStrokeChanged)
    val currentOnStrokeFinished by rememberUpdatedState(onStrokeFinished)
    val description = stringResource(R.string.drawing_area)

    Box(
        modifier = modifier
            .aspectRatio(1f)
            .semantics { contentDescription = description }
            .pointerInput(Unit) {
                recordStrokes(
                    onStrokeStarted = { builder -> strokeInProgress = builder },
                    onStrokeChanged = { builder -> currentOnStrokeChanged(builder.id, builder.points.toList()) },
                    onStrokeFinished = { builder -> currentOnStrokeFinished(builder.id, builder.points.toList()) },
                    onFingerLifted = { strokeInProgress = null },
                )
            },
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer(),
        ) {
            drawStrokes(strokes)
        }
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawStrokes(strokesBeingDrawn)
            val builder = strokeInProgress ?: return@Canvas
            drawStroke(builder.points, currentPenColor, STROKE_WIDTH)
        }
    }
}

// Reads the finger directly from its first touch, so a stroke starts exactly where the finger lands and a tap
// leaves a dot. A stroke that reaches the point limit is finished and drawing goes on as a new stroke.
private suspend fun PointerInputScope.recordStrokes(
    onStrokeStarted: (StrokeBuilder) -> Unit,
    onStrokeChanged: (StrokeBuilder) -> Unit,
    onStrokeFinished: (StrokeBuilder) -> Unit,
    onFingerLifted: () -> Unit,
) {
    awaitEachGesture {
        val cardUnitsPerPixel = BoardRules.CARD_SIZE / size.width

        fun StrokeBuilder.addTouch(position: Offset) {
            addPoint(x = position.x * cardUnitsPerPixel, y = position.y * cardUnitsPerPixel)
        }

        val firstTouch = awaitFirstDown()
        firstTouch.consume()
        var builder = StrokeBuilder()
        builder.addTouch(firstTouch.position)
        onStrokeStarted(builder)

        while (true) {
            val event = awaitPointerEvent()
            val touch = event.changes.firstOrNull { change -> change.id == firstTouch.id } ?: break
            if (!touch.pressed) break

            touch.consume()
            // A full stroke is split only when the finger goes on, so lifting it never leaves an extra dot.
            if (builder.isFull) {
                onStrokeFinished(builder)
                builder = StrokeBuilder(firstPoint = builder.points.last())
                onStrokeStarted(builder)
            }
            builder.addTouch(touch.position)
            onStrokeChanged(builder)
        }

        onStrokeFinished(builder)
        onFingerLifted()
    }
}
