package com.folio.reader.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Stands in for SharedPreferences, so a second BookStore can read what the first one wrote. */
private class FakeKeyValueStore : KeyValueStore {
    private val strings = HashMap<String, String>()
    private val sets = HashMap<String, Set<String>>()

    override fun getString(key: String): String? = strings[key]

    override fun putString(key: String, value: String?) {
        if (value == null) strings.remove(key) else strings[key] = value
    }

    override fun getStringSet(key: String): Set<String> = sets[key] ?: emptySet()

    override fun putStringSet(key: String, value: Set<String>) {
        sets[key] = value.toSet()
    }
}

class BookStoreTest {

    private val storage = FakeKeyValueStore()
    private val store = BookStore(storage)
    private val path = "/storage/emulated/0/Books/Dune.pdf"

    /** What the app would see after being closed and opened again. */
    private fun reopened(): BookStore = BookStore(storage)

    @Test
    fun neverOpenedBookIsBlank() {
        val record = store.record(path)

        assertEquals(path, record.path)
        assertEquals(0, record.lastPage)
        assertEquals(emptyList<Int>(), record.bookmarks)
        assertFalse(record.started)
    }

    @Test
    fun progressSurvivesReopeningTheApp() {
        store.saveProgress(path, page = 41, pageCount = 300, now = 1_000L)

        val record = reopened().record(path)

        assertEquals(41, record.lastPage)
        assertEquals(300, record.pageCount)
        assertEquals(1_000L, record.lastOpened)
        assertTrue(record.started)
    }

    @Test
    fun saveProgressKeepsBookmarks() {
        store.toggleBookmark(path, 5)
        store.toggleBookmark(path, 9)

        val updated = store.saveProgress(path, page = 12, pageCount = 100, now = 2_000L)

        assertEquals(listOf(5, 9), updated.bookmarks)
        assertEquals(listOf(5, 9), reopened().record(path).bookmarks)
    }

    @Test
    fun toggleBookmarkKeepsPagesSorted() {
        store.toggleBookmark(path, 30)
        store.toggleBookmark(path, 4)
        val updated = store.toggleBookmark(path, 17)

        assertEquals(listOf(4, 17, 30), updated.bookmarks)
        assertEquals(listOf(4, 17, 30), reopened().record(path).bookmarks)
    }

    @Test
    fun toggleBookmarkASecondTimeRemovesThePage() {
        store.toggleBookmark(path, 4)
        store.toggleBookmark(path, 17)

        val updated = store.toggleBookmark(path, 4)

        assertEquals(listOf(17), updated.bookmarks)
        assertEquals(listOf(17), reopened().record(path).bookmarks)
    }

    @Test
    fun removeBookmarkDropsOnlyThatPage() {
        store.toggleBookmark(path, 4)
        store.toggleBookmark(path, 17)

        val updated = store.removeBookmark(path, 4)

        assertEquals(listOf(17), updated.bookmarks)
        assertEquals(listOf(17), reopened().record(path).bookmarks)
    }

    @Test
    fun removeBookmarkOfAnUnmarkedPageChangesNothing() {
        store.toggleBookmark(path, 17)

        val updated = store.removeBookmark(path, 4)

        assertEquals(listOf(17), updated.bookmarks)
    }

    @Test
    fun darkModeIsNullUntilChosen() {
        assertNull(store.darkMode())

        store.setDarkMode(true)
        assertEquals(true, reopened().darkMode())

        store.setDarkMode(false)
        assertEquals(false, reopened().darkMode())
    }

    @Test
    fun cachedLibraryIsReadBackAndReplaced() {
        assertEquals(emptyList<String>(), store.cachedLibrary())

        store.setCachedLibrary(listOf("/b/two.pdf", "/a/one.pdf"))
        assertEquals(listOf("/a/one.pdf", "/b/two.pdf"), reopened().cachedLibrary())

        store.setCachedLibrary(listOf("/c/three.pdf"))
        assertEquals(listOf("/c/three.pdf"), reopened().cachedLibrary())
    }

    @Test
    fun decodeFallsBackToAFreshRecordForUnreadableValues() {
        val unreadable = listOf(
            null,
            "",
            "garbage",
            "3|200|1000", // too short
            "x|200|1000|1,2", // bad last page
            "3|x|1000|1,2", // bad page count
            "3|200|x|1,2", // bad last opened
        )

        for (value in unreadable) {
            assertEquals("value: $value", BookRecord(path), BookRecord.decode(path, value))
        }
    }

    @Test
    fun decodeIgnoresJunkNegativeAndRepeatedBookmarks() {
        val record = BookRecord.decode(path, "3|200|1000|9,junk,-4,,2,9")

        assertEquals(listOf(2, 9), record.bookmarks)
        assertEquals(3, record.lastPage)
    }

    @Test
    fun encodeThenDecodeGivesTheSameRecord() {
        val record = BookRecord(
            path = path,
            lastPage = 7,
            pageCount = 250,
            lastOpened = 1_766_000_000_000L,
            bookmarks = listOf(0, 3, 249),
        )

        assertEquals(record, BookRecord.decode(path, record.encode()))
    }

    @Test
    fun encodeThenDecodeWorksWithoutBookmarks() {
        val record = BookRecord(path = path, lastPage = 7, pageCount = 250, lastOpened = 5L)

        assertEquals(record, BookRecord.decode(path, record.encode()))
    }

    @Test
    fun pathMayContainTheSeparatorCharacters() {
        val oddPath = "/storage/emulated/0/My Books/a|b, c|1,2.pdf"

        store.saveProgress(oddPath, page = 3, pageCount = 10, now = 50L)
        store.toggleBookmark(oddPath, 2)

        val record = reopened().record(oddPath)
        assertEquals(oddPath, record.path)
        assertEquals(3, record.lastPage)
        assertEquals(10, record.pageCount)
        assertEquals(listOf(2), record.bookmarks)
    }
}
