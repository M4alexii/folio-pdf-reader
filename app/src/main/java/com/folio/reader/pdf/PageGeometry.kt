package com.folio.reader.pdf

import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** No page image is ever wider or taller than this. */
const val MAX_BITMAP_SIDE = 4096

/** No page image ever holds more pixels than this (about 32 MB in memory). */
const val MAX_BITMAP_PIXELS = 8_000_000

data class PixelSize(val width: Int, val height: Int)

/**
 * The size to draw a page at so it fits inside the box without changing its shape.
 * A zoom above 1 asks for a sharper image, up to the memory limits above.
 */
fun fitSize(pageWidth: Int, pageHeight: Int, boxWidth: Int, boxHeight: Int, zoom: Float = 1f): PixelSize {
    val pw = max(pageWidth, 1).toFloat()
    val ph = max(pageHeight, 1).toFloat()
    var scale = min(boxWidth / pw, boxHeight / ph) * max(zoom, 1f)
    scale = min(scale, min(MAX_BITMAP_SIDE / pw, MAX_BITMAP_SIDE / ph))
    val pixels = pw * ph * scale * scale
    if (pixels > MAX_BITMAP_PIXELS) scale *= sqrt(MAX_BITMAP_PIXELS / pixels)
    return PixelSize(
        width = max((pw * scale).roundToInt(), 1),
        height = max((ph * scale).roundToInt(), 1),
    )
}
