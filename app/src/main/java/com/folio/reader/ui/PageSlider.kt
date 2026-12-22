package com.folio.reader.ui

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.unit.dp

/**
 * The thin line with a round handle at the bottom of the reader. Drag or tap it to go to a page.
 * [onValueChange] is called while the finger moves and [onValueChangeFinished] when it lifts.
 */
@Composable
fun PageSlider(
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // Gold by day, pale cream at night.
    val accent = MaterialTheme.colorScheme.tertiary
    val track = MaterialTheme.colorScheme.outline
    val change by rememberUpdatedState(onValueChange)
    val finished by rememberUpdatedState(onValueChangeFinished)

    val start = valueRange.start
    val end = valueRange.endInclusive
    val span = (end - start).coerceAtLeast(0.0001f)
    val fraction = ((value - start) / span).coerceIn(0f, 1f)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(48.dp)
            .semantics {
                contentDescription = "Page slider"
                // One step per page, so a screen reader moves a page at a time.
                progressBarRangeInfo = ProgressBarRangeInfo(
                    current = value.coerceIn(start, end),
                    range = start..end,
                    steps = ((end - start).toInt() - 1).coerceAtLeast(0),
                )
                setProgress { target ->
                    change(target.coerceIn(start, end))
                    finished()
                    true
                }
            }
            .pointerInput(start, end) {
                val handle = HANDLE_RADIUS.toPx()
                awaitEachGesture {
                    val down = awaitFirstDown()
                    down.consume()
                    try {
                        change(valueAt(down.position.x, size.width.toFloat(), handle, start, span))
                        drag(down.id) { moved ->
                            moved.consume()
                            change(valueAt(moved.position.x, size.width.toFloat(), handle, start, span))
                        }
                    } finally {
                        // Also when the slider goes away in the middle of a drag.
                        finished()
                    }
                }
            }
            .drawBehind {
                val handle = HANDLE_RADIUS.toPx()
                val y = size.height / 2f
                val left = handle
                val right = size.width - handle
                val x = left + (right - left) * fraction
                val stroke = 3.dp.toPx()
                drawLine(track, Offset(left, y), Offset(right, y), strokeWidth = stroke, cap = StrokeCap.Round)
                drawLine(accent, Offset(left, y), Offset(x, y), strokeWidth = stroke, cap = StrokeCap.Round)
                drawCircle(accent, radius = handle * 0.9f, center = Offset(x, y))
            },
    )
}

private val HANDLE_RADIUS = 9.dp

/** The value under a finger at [x] on a slider [width] wide. */
private fun valueAt(x: Float, width: Float, handle: Float, start: Float, span: Float): Float {
    val usable = (width - 2 * handle).coerceAtLeast(1f)
    val fraction = ((x - handle) / usable).coerceIn(0f, 1f)
    return start + fraction * span
}
