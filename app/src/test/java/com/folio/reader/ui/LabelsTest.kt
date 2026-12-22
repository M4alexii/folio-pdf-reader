package com.folio.reader.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class LabelsTest {

    @Test
    fun pageLabelCountsFromOne() {
        assertEquals("Page 1 of 340", pageOfLabel(0, 340))
        assertEquals("Page 212 of 340", pageOfLabel(211, 340))
    }

    @Test
    fun percentReadIncludesThePageOnScreen() {
        assertEquals(62, percentRead(211, 340))
        assertEquals(50, percentRead(0, 2))
    }

    @Test
    fun percentReadRoundsDown() {
        assertEquals(0, percentRead(0, 340))
        assertEquals(66, percentRead(1, 3))
        assertEquals(99, percentRead(338, 340))
    }

    @Test
    fun theLastPageIsAHundredPercent() {
        assertEquals(100, percentRead(339, 340))
        assertEquals(100, percentRead(0, 1))
    }

    @Test
    fun aBookWithoutPagesIsAtZero() {
        assertEquals(0, percentRead(0, 0))
        assertEquals(0, percentRead(5, 0))
    }

    @Test
    fun percentStaysBetweenZeroAndAHundred() {
        assertEquals(100, percentRead(500, 340))
        assertEquals(0, percentRead(-5, 340))
    }

    @Test
    fun readerLabelShowsPageThenPercent() {
        assertEquals("Page 212 of 340 · 62%", pageProgressLabel(211, 340))
    }

    @Test
    fun libraryLabelShowsPercentThenPage() {
        assertEquals("62% read • Page 212 of 340", libraryProgressLabel(211, 340))
    }
}
