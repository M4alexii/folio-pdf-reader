package com.folio.reader.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LibrarySearchTest {

    private val now = 1_766_000_000_000L
    private val minute = 60_000L
    private val hour = 60 * minute
    private val day = 24 * hour

    private fun ago(elapsed: Long): String = timeAgo(now, now - elapsed)

    @Test
    fun searchKeyLowerCasesAndRemovesAccents() {
        assertEquals("coracao", searchKey("Coração"))
        assertEquals("elegie", searchKey("ÉLÉGIE"))
        assertEquals("sao tome", searchKey("São Tomé"))
        // The same word with the accents stored as separate characters.
        assertEquals("coracao", searchKey("Corac\u0327a\u0303o"))
    }

    @Test
    fun searchKeyTrimsTheEnds() {
        assertEquals("dune", searchKey("  Dune \t\n"))
    }

    @Test
    fun anEmptyOrBlankQueryMatchesEverything() {
        assertTrue(matchesSearch("Dune", "Frank Herbert", ""))
        assertTrue(matchesSearch("Dune", null, "   \t "))
        assertTrue(matchesSearch("", null, ""))
    }

    @Test
    fun caseAndAccentsAreIgnoredOnBothSides() {
        assertTrue(matchesSearch("Coração de Tinta", null, "coracao"))
        assertTrue(matchesSearch("Coracao de Tinta", null, "CORAÇÃO"))
        assertTrue(matchesSearch("Ensaio sobre a Cegueira", "Jose Saramago", "José"))
        assertTrue(matchesSearch("Ensaio sobre a Cegueira", "José Saramago", "jose"))
    }

    @Test
    fun everyWordMustBeInTheTitleOrTheAuthor() {
        assertTrue(matchesSearch("Dune", "Frank Herbert", "dune herbert"))
        assertTrue(matchesSearch("Dune", "Frank Herbert", "herbert dune"))
        assertFalse(matchesSearch("Dune", "Frank Herbert", "dune asimov"))
        assertFalse(matchesSearch("Dune", null, "dune herbert"))
    }

    @Test
    fun partOfAWordIsEnough() {
        assertTrue(matchesSearch("Sapiens", "Yuval Noah Harari", "sap"))
        assertTrue(matchesSearch("Sapiens", "Yuval Noah Harari", "pien rari"))
    }

    @Test
    fun extraSpacesBetweenWordsAreIgnored() {
        assertTrue(matchesSearch("Dune Messiah", "Frank Herbert", "  dune    messiah  "))
    }

    @Test
    fun aTypedWordDoesNotRunFromTheTitleIntoTheAuthor() {
        assertFalse(matchesSearch("Dune", "Frank Herbert", "dunefrank"))
    }

    @Test
    fun aMissingAuthorIsNotSearchedAsText() {
        assertTrue(matchesSearch("Dune", null, "dune"))
        assertFalse(matchesSearch("Dune", null, "null"))
    }

    @Test
    fun underAMinuteIsJustNow() {
        assertEquals("just now", ago(0L))
        assertEquals("just now", ago(minute - 1))
    }

    @Test
    fun timeAgoCountsMinutes() {
        assertEquals("1 min ago", ago(minute))
        assertEquals("1 min ago", ago(2 * minute - 1))
        assertEquals("2 mins ago", ago(2 * minute))
        assertEquals("59 mins ago", ago(59 * minute))
    }

    @Test
    fun timeAgoCountsHours() {
        assertEquals("1 hour ago", ago(hour))
        assertEquals("1 hour ago", ago(2 * hour - 1))
        assertEquals("2 hours ago", ago(2 * hour))
        assertEquals("23 hours ago", ago(23 * hour))
    }

    @Test
    fun timeAgoCountsDays() {
        assertEquals("1 day ago", ago(day))
        assertEquals("1 day ago", ago(2 * day - 1))
        assertEquals("3 days ago", ago(3 * day))
    }

    @Test
    fun aTimeInTheFutureIsJustNow() {
        assertEquals("just now", timeAgo(now, now + 5 * minute))
    }

    @Test
    fun footerShowsTheCountAndTheLastRescan() {
        assertEquals(
            "18 books found • Last rescan: 2 mins ago",
            libraryFooter(18, now - 2 * minute, now),
        )
    }

    @Test
    fun footerUsesTheSingularOnlyForOneBook() {
        assertEquals("1 book found • Last rescan: just now", libraryFooter(1, now, now))
        assertEquals("0 books found • Last rescan: just now", libraryFooter(0, now, now))
    }

    @Test
    fun footerLeavesOutTheRescanBeforeTheFirstSearch() {
        assertEquals("18 books found", libraryFooter(18, 0L, now))
        assertEquals("1 book found", libraryFooter(1, 0L, now))
        assertEquals("0 books found", libraryFooter(0, 0L, now))
    }
}
