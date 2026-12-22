package com.folio.reader.pdf

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PageGeometryTest {

    @Test
    fun a4PageFillsTheWidthOfAPhoneScreen() {
        val size = fitSize(595, 842, 1080, 2000)

        assertEquals(1080, size.width)
        assertTrue("height was ${size.height}", size.height in 1527..1529)
    }

    @Test
    fun widePageIsLimitedByTheBoxHeight() {
        assertEquals(PixelSize(800, 400), fitSize(1000, 500, 2000, 400))
    }

    @Test
    fun keepsTheShapeOfThePage() {
        val pages = listOf(595 to 842, 842 to 595, 612 to 792, 1000 to 500, 10_000 to 5_000)

        for ((width, height) in pages) {
            val size = fitSize(width, height, 1080, 2000, zoom = 3f)

            assertEquals(
                "page ${width}x$height",
                width.toDouble() / height,
                size.width.toDouble() / size.height,
                0.01,
            )
        }
    }

    @Test
    fun zoomingInGivesALargerImage() {
        val fitted = fitSize(595, 842, 1080, 2000)
        val zoomed = fitSize(595, 842, 1080, 2000, zoom = 2f)

        assertEquals(2160, zoomed.width)
        assertTrue(zoomed.height > fitted.height)
    }

    @Test
    fun zoomBelowOneIsIgnored() {
        assertEquals(
            fitSize(595, 842, 1080, 2000),
            fitSize(595, 842, 1080, 2000, zoom = 0.5f),
        )
    }

    @Test
    fun neitherSideExceedsTheBitmapLimit() {
        val tall = fitSize(100, 10_000, 1000, 100_000, zoom = 5f)
        val wide = fitSize(10_000, 100, 100_000, 1000, zoom = 5f)

        assertEquals(MAX_BITMAP_SIDE, tall.height)
        assertTrue(tall.width <= MAX_BITMAP_SIDE)
        assertEquals(MAX_BITMAP_SIDE, wide.width)
        assertTrue(wide.height <= MAX_BITMAP_SIDE)
    }

    @Test
    fun pixelCountStaysWithinTheMemoryLimit() {
        val sizes = listOf(
            fitSize(1000, 1000, 4000, 4000),
            fitSize(595, 842, 1440, 3000, zoom = 4f),
            fitSize(3000, 3000, 10_000, 10_000, zoom = 10f),
        )

        for (size in sizes) {
            val pixels = size.width.toLong() * size.height

            assertTrue("too large: $size", pixels <= MAX_BITMAP_PIXELS * 1.01)
            // Only the memory limit shrinks these, so they should still come close to it.
            assertTrue("too small: $size", pixels >= MAX_BITMAP_PIXELS * 0.99)
        }
    }

    @Test
    fun zeroOrNegativePageSizesStillGiveAnImage() {
        val sizes = listOf(
            fitSize(0, 0, 1080, 2000),
            fitSize(-595, -842, 1080, 2000),
            fitSize(0, 842, 1080, 2000),
            fitSize(595, 0, 1080, 2000),
        )

        for (size in sizes) {
            assertTrue("$size", size.width >= 1 && size.height >= 1)
        }
    }

    @Test
    fun emptyBoxGivesAOnePixelImage() {
        assertEquals(PixelSize(1, 1), fitSize(595, 842, 0, 0))
    }
}
