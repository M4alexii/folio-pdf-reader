package com.folio.reader.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.folio.reader.pdf.PdfPages
import kotlin.math.ceil
import kotlin.math.min
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val MAX_ZOOM = 5f
private const val DOUBLE_TAP_ZOOM = 2.5f
private const val SHARPEST_RENDER = 3f

/** A tap this close to the left or right edge (as a share of the width) turns the page. */
private const val EDGE_ZONE = 0.22f

/**
 * Night reading: white paper becomes near-black (#101011) and black ink becomes warm white (#F2EEE6).
 * Every colour in between is turned around the same way.
 */
private val NightPage = ColorFilter.colorMatrix(
    ColorMatrix(
        floatArrayOf(
            -0.886f, 0f, 0f, 0f, 242f,
            0f, -0.871f, 0f, 0f, 238f,
            0f, 0f, -0.835f, 0f, 230f,
            0f, 0f, 0f, 1f, 0f,
        ),
    ),
)

/** Day reading: white paper takes the warm paper tone (#F7F2E6); ink stays as dark as it was. */
private val PaperPage = ColorFilter.colorMatrix(
    ColorMatrix(
        floatArrayOf(
            0.969f, 0f, 0f, 0f, 0f,
            0f, 0.949f, 0f, 0f, 0f,
            0f, 0f, 0.902f, 0f, 0f,
            0f, 0f, 0f, 1f, 0f,
        ),
    ),
)

/**
 * One page of the book. Pinch or double-tap to zoom, drag to move around while zoomed.
 * Taps near the left and right edges turn the page; a tap in the middle is reported to the caller.
 * Sideways swipes are left alone while not zoomed, so the pager around this page can turn pages.
 */
@Composable
fun ZoomablePage(
    pages: PdfPages,
    index: Int,
    dark: Boolean,
    isCurrent: Boolean,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onMiddleTap: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    var renderZoom by remember { mutableFloatStateOf(1f) }
    var bitmap by remember { mutableStateOf<ImageBitmap?>(null) }
    // True when this page could not be drawn at all (a damaged page, or the phone out of memory).
    var failed by remember { mutableStateOf(false) }

    val scope = rememberCoroutineScope()
    val pendingTap = remember { arrayOfNulls<Job>(1) }
    val previous by rememberUpdatedState(onPrevious)
    val next by rememberUpdatedState(onNext)
    val middleTap by rememberUpdatedState(onMiddleTap)

    // A page that scrolls out of view goes back to its normal size.
    LaunchedEffect(isCurrent) {
        if (!isCurrent) {
            scale = 1f
            offset = Offset.Zero
        }
    }

    // Once the fingers settle, redraw the page sharper to match the zoom.
    LaunchedEffect(scale) {
        if (scale > 1f) {
            delay(250)
            renderZoom = min(ceil(scale), SHARPEST_RENDER)
        } else {
            renderZoom = 1f
        }
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize().clipToBounds()) {
        val boxWidth = constraints.maxWidth
        val boxHeight = constraints.maxHeight

        LaunchedEffect(index, boxWidth, boxHeight, renderZoom) {
            val rendered = pages.render(index, boxWidth, boxHeight, renderZoom)
            if (rendered != null) {
                bitmap = rendered.asImageBitmap()
                failed = false
            } else if (bitmap == null && boxWidth > 0 && boxHeight > 0) {
                // A failed sharper redraw stays quiet, because the page already shows.
                failed = true
            }
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    val doubleTapWindow = viewConfiguration.doubleTapTimeoutMillis
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false)
                        // Null means the finger was dragged or pinched: not a tap.
                        val up = waitForUpOrCancellation() ?: return@awaitEachGesture
                        val x = up.position.x
                        val width = size.width.toFloat()
                        val zoomed = scale > 1f
                        when {
                            !zoomed && x < width * EDGE_ZONE -> {
                                pendingTap[0]?.cancel()
                                pendingTap[0] = null
                                previous()
                            }

                            !zoomed && x > width * (1f - EDGE_ZONE) -> {
                                pendingTap[0]?.cancel()
                                pendingTap[0] = null
                                next()
                            }

                            pendingTap[0]?.isActive == true -> {
                                // Second tap in the middle: zoom in on that spot, or back out.
                                pendingTap[0]?.cancel()
                                pendingTap[0] = null
                                if (scale > 1f) {
                                    scale = 1f
                                    offset = Offset.Zero
                                } else {
                                    val center = Offset(size.width / 2f, size.height / 2f)
                                    scale = DOUBLE_TAP_ZOOM
                                    offset = clampOffset(
                                        (up.position - center) * (1f - DOUBLE_TAP_ZOOM),
                                        DOUBLE_TAP_ZOOM,
                                        size,
                                    )
                                }
                            }

                            else -> {
                                // Wait a moment in case a second tap follows.
                                pendingTap[0] = scope.launch {
                                    delay(doubleTapWindow)
                                    pendingTap[0] = null
                                    middleTap()
                                }
                            }
                        }
                    }
                }
                .pointerInput(Unit) {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false)
                        // A finger that barely moves is still a tap, so a zoomed page only starts
                        // to follow one finger after it has clearly moved.
                        var moving = false
                        var travelled = Offset.Zero
                        do {
                            val event = awaitPointerEvent()
                            val fingers = event.changes.count { it.pressed }
                            if (fingers >= 2) {
                                moving = true
                            } else if (!moving && scale > 1f) {
                                travelled += event.calculatePan()
                                if (travelled.getDistance() >= viewConfiguration.touchSlop) moving = true
                            }
                            if (moving && (fingers >= 2 || scale > 1f)) {
                                val oldScale = scale
                                val newScale = (oldScale * event.calculateZoom()).coerceIn(1f, MAX_ZOOM)
                                val center = Offset(size.width / 2f, size.height / 2f)
                                val centroid = event.calculateCentroid(useCurrent = false)
                                val anchor = if (centroid.isSpecified) centroid - center else Offset.Zero
                                // Keep the point under the fingers where it is while zooming.
                                val moved = anchor - (anchor - offset) * (newScale / oldScale) + event.calculatePan()
                                scale = newScale
                                offset = if (newScale <= 1f) Offset.Zero else clampOffset(moved, newScale, size)
                                event.changes.forEach { if (it.positionChanged()) it.consume() }
                            }
                        } while (event.changes.any { it.pressed })
                    }
                },
        ) {
            val image = bitmap
            if (image != null) {
                Image(
                    bitmap = image,
                    contentDescription = "Page ${index + 1}",
                    contentScale = ContentScale.Fit,
                    colorFilter = if (dark) NightPage else PaperPage,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            scaleX = scale
                            scaleY = scale
                            translationX = offset.x
                            translationY = offset.y
                        },
                )
            } else if (failed) {
                // Say so, instead of a loading circle that would never stop.
                Text(
                    text = "This page can't be shown.\nSwipe to go on reading.",
                    modifier = Modifier.align(Alignment.Center).padding(32.dp),
                    style = MaterialTheme.typography.bodyLarge,
                    color = if (dark) FolioColors.NightInkSoft else FolioColors.InkSoft,
                    textAlign = TextAlign.Center,
                )
            } else {
                CircularProgressIndicator(
                    modifier = Modifier.align(Alignment.Center).size(28.dp),
                    strokeWidth = 2.dp,
                )
            }
        }
    }
}

/** Stops a zoomed page from being dragged off the screen. */
private fun clampOffset(offset: Offset, scale: Float, size: IntSize): Offset {
    val maxX = size.width * (scale - 1f) / 2f
    val maxY = size.height * (scale - 1f) / 2f
    return Offset(offset.x.coerceIn(-maxX, maxX), offset.y.coerceIn(-maxY, maxY))
}
