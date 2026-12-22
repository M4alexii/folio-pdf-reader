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

    // ---- Books added by hand ----

    @Test
    fun manualBooksAreListedSortedAndSurviveReopening() {
        assertEquals(emptyList<String>(), store.manualBooks())

        store.addManualBook("/b/two.pdf")
        store.addManualBook("/a/one.pdf")

        assertEquals(listOf("/a/one.pdf", "/b/two.pdf"), reopened().manualBooks())
    }

    @Test
    fun addingAManualBookTwiceKeepsOneEntry() {
        store.addManualBook(path)
        store.addManualBook(path)

        assertEquals(listOf(path), reopened().manualBooks())
    }

    @Test
    fun removeManualBookDropsOnlyThatBook() {
        store.addManualBook("/a/one.pdf")
        store.addManualBook("/b/two.pdf")

        store.removeManualBook("/a/one.pdf")
        store.removeManualBook("/never/added.pdf")

        assertEquals(listOf("/b/two.pdf"), reopened().manualBooks())
    }

    @Test
    fun aNewScanDoesNotForgetManualBooks() {
        store.addManualBook(path)

        store.setCachedLibrary(emptyList())

        assertEquals(listOf(path), reopened().manualBooks())
    }

    // ---- Collections ----

    private fun createCollections(vararg names: String) {
        for (name in names) store.createCollection(name)
    }

    @Test
    fun collectionsKeepTheOrderTheyWereCreatedIn() {
        assertEquals(emptyList<String>(), store.collections())

        createCollections("Work", "Art", "Music")

        assertEquals(listOf("Work", "Art", "Music"), reopened().collections())
    }

    @Test
    fun createCollectionTidiesTheName() {
        val name = store.createCollection("  Science \t\n  Fiction  ")

        assertEquals("Science Fiction", name)
        assertEquals(listOf("Science Fiction"), reopened().collections())
    }

    @Test
    fun createCollectionRejectsBlankNames() {
        assertNull(store.createCollection(""))
        assertNull(store.createCollection("   \t\n "))

        assertEquals(emptyList<String>(), store.collections())
    }

    @Test
    fun createCollectionRejectsANameThatDiffersOnlyInCase() {
        createCollections("Sci-Fi")

        assertNull(store.createCollection("sci-fi"))
        assertNull(store.createCollection("  SCI-FI "))

        assertEquals(listOf("Sci-Fi"), store.collections())
    }

    @Test
    fun longCollectionNamesAreCut() {
        val name = store.createCollection("a".repeat(MAX_COLLECTION_NAME + 10))

        assertEquals("a".repeat(MAX_COLLECTION_NAME), name)
        assertEquals(listOf("a".repeat(MAX_COLLECTION_NAME)), reopened().collections())
    }

    @Test
    fun cuttingALongNameLeavesNoSpaceAtTheEnd() {
        val start = "b".repeat(MAX_COLLECTION_NAME - 1)

        assertEquals(start, store.createCollection("$start tail"))
    }

    @Test
    fun aBookCanBeInSeveralCollections() {
        createCollections("Work", "Art", "Music")

        store.setInCollection("Work", path, true)
        store.setInCollection("Music", path, true)

        assertEquals(listOf("Work", "Music"), reopened().collectionsOf(path))
        assertEquals(setOf(path), reopened().booksIn("Work"))
        assertEquals(emptySet<String>(), reopened().booksIn("Art"))
    }

    @Test
    fun setInCollectionFalseTakesOnlyThatBookOut() {
        createCollections("Work")
        store.setInCollection("Work", path, true)
        store.setInCollection("Work", "/other.pdf", true)

        store.setInCollection("Work", path, false)

        assertEquals(setOf("/other.pdf"), reopened().booksIn("Work"))
    }

    @Test
    fun setInCollectionOnAnUnknownCollectionDoesNothing() {
        createCollections("Work")

        store.setInCollection("Nope", path, true)
        store.setInCollection("work", path, true) // the name has to match exactly

        assertEquals(listOf("Work"), store.collections())
        assertEquals(emptySet<String>(), store.booksIn("Nope"))
        assertEquals(emptySet<String>(), store.booksIn("work"))
        assertEquals(emptyList<String>(), store.collectionsOf(path))
    }

    @Test
    fun renameCollectionKeepsItsBooksAndItsPlace() {
        createCollections("Work", "Art", "Music")
        store.setInCollection("Art", path, true)

        val renamed = store.renameCollection("Art", "  Paintings ")

        assertEquals("Paintings", renamed)
        assertEquals(listOf("Work", "Paintings", "Music"), reopened().collections())
        assertEquals(setOf(path), reopened().booksIn("Paintings"))
        assertEquals(emptySet<String>(), reopened().booksIn("Art"))
    }

    @Test
    fun renameCollectionRefusesUnusableNames() {
        createCollections("Work", "Art")
        store.setInCollection("Art", path, true)

        assertNull(store.renameCollection("Nope", "Fresh"))
        assertNull(store.renameCollection("Art", "   "))
        assertNull(store.renameCollection("Art", "Work"))
        assertNull(store.renameCollection("Art", "WORK"))

        assertEquals(listOf("Work", "Art"), store.collections())
        assertEquals(setOf(path), store.booksIn("Art"))
    }

    @Test
    fun renameCollectionAllowsAChangeOfCaseOnly() {
        createCollections("art")
        store.setInCollection("art", path, true)

        val renamed = store.renameCollection("art", "Art")

        assertEquals("Art", renamed)
        assertEquals(listOf("Art"), reopened().collections())
        assertEquals(setOf(path), reopened().booksIn("Art"))
    }

    @Test
    fun renameCollectionToTheSameNameChangesNothing() {
        createCollections("Art")
        store.setInCollection("Art", path, true)

        val renamed = store.renameCollection("Art", " Art  ")

        assertEquals("Art", renamed)
        assertEquals(listOf("Art"), reopened().collections())
        assertEquals(setOf(path), reopened().booksIn("Art"))
    }

    @Test
    fun deleteCollectionLeavesTheBooksThemselvesAlone() {
        store.saveProgress(path, page = 41, pageCount = 300, now = 1_000L)
        store.toggleBookmark(path, 7)
        createCollections("Work", "Art")
        store.setInCollection("Work", path, true)
        store.setInCollection("Art", path, true)

        store.deleteCollection("Work")

        val after = reopened()
        assertEquals(listOf("Art"), after.collections())
        assertEquals(listOf("Art"), after.collectionsOf(path))
        assertEquals(emptySet<String>(), after.booksIn("Work"))
        assertEquals(41, after.record(path).lastPage)
        assertEquals(listOf(7), after.record(path).bookmarks)
    }

    @Test
    fun removeFromAllCollectionsTakesTheBookOutOfEveryOne() {
        createCollections("Work", "Art")
        store.setInCollection("Work", path, true)
        store.setInCollection("Art", path, true)
        store.setInCollection("Art", "/other.pdf", true)

        store.removeFromAllCollections(path)

        val after = reopened()
        assertEquals(emptyList<String>(), after.collectionsOf(path))
        assertEquals(setOf("/other.pdf"), after.booksIn("Art"))
        assertEquals(listOf("Work", "Art"), after.collections())
    }

    @Test
    fun aPathWithOddCharactersCanBeInACollection() {
        val oddPath = "/storage/emulated/0/My Books/a|b, c: d #1.pdf"
        createCollections("Odd")

        store.setInCollection("Odd", oddPath, true)

        assertEquals(setOf(oddPath), reopened().booksIn("Odd"))
        assertEquals(listOf("Odd"), reopened().collectionsOf(oddPath))
    }

    @Test
    fun cuttingALongNameNeverSplitsAnEmoji() {
        val start = "c".repeat(MAX_COLLECTION_NAME - 1)

        assertEquals(start, store.createCollection("$start\uD83D\uDE00"))
    }

    // ---- The last search and the authors read from the PDFs ----

    @Test
    fun lastScanIsZeroUntilSetAndSurvivesReopening() {
        assertEquals(0L, store.lastScan())

        store.setLastScan(1_766_000_000_000L)

        assertEquals(1_766_000_000_000L, reopened().lastScan())
    }

    @Test
    fun cachedAuthorComesBackForTheSameVersionOfTheFile() {
        assertNull(store.cachedAuthor(path, "100:5"))

        store.setCachedAuthor(path, "100:5", "Frank Herbert")

        assertEquals("Frank Herbert", reopened().cachedAuthor(path, "100:5"))
    }

    @Test
    fun aPdfWithoutAnAuthorIsRememberedAsEmpty() {
        store.setCachedAuthor(path, "100:5", null)

        assertEquals("", reopened().cachedAuthor(path, "100:5"))
    }

    @Test
    fun cachedAuthorIsIgnoredOnceTheFileHasChanged() {
        store.setCachedAuthor(path, "100:5", "Frank Herbert")

        assertNull(reopened().cachedAuthor(path, "200:9"))
        assertNull(reopened().cachedAuthor(path, "100"))
    }

    @Test
    fun anAuthorMayContainLineBreaksAndBars() {
        val author = "Neil Gaiman |\nTerry Pratchett"

        store.setCachedAuthor(path, "100:5", author)

        assertEquals(author, reopened().cachedAuthor(path, "100:5"))
    }

    // ---- The saved format ----
    //
    // The keys and values below are what is already stored on readers' phones. Renaming a key or
    // changing a format still passes every test that writes and reads with the same code, but it
    // silently erases what people saved: their pages, bookmarks and collections. So these tests
    // spell everything out as literals. If one of them fails, make the new code read the old form
    // as well; do not just update the literal.

    @Test
    fun readsASavedBookRecord() {
        storage.putString("book:$path", "41|300|1000|5,9")

        assertEquals(BookRecord(path, 41, 300, 1_000L, listOf(5, 9)), store.record(path))
    }

    @Test
    fun readsASavedBookRecordWithoutBookmarks() {
        storage.putString("book:$path", "41|300|1000|")

        assertEquals(BookRecord(path, 41, 300, 1_000L), store.record(path))
    }

    @Test
    fun writesABookRecordInTheSavedFormat() {
        store.saveProgress(path, page = 41, pageCount = 300, now = 1_000L)
        assertEquals("41|300|1000|", storage.getString("book:$path"))

        store.toggleBookmark(path, 9)
        store.toggleBookmark(path, 5)
        assertEquals("41|300|1000|5,9", storage.getString("book:$path"))
    }

    @Test
    fun readsTheSavedDarkModeChoice() {
        storage.putString("dark", "1")
        assertEquals(true, store.darkMode())

        storage.putString("dark", "0")
        assertEquals(false, store.darkMode())
    }

    @Test
    fun writesTheDarkModeChoiceInTheSavedFormat() {
        store.setDarkMode(true)
        assertEquals("1", storage.getString("dark"))

        store.setDarkMode(false)
        assertEquals("0", storage.getString("dark"))
    }

    @Test
    fun readsTheSavedLibrary() {
        storage.putStringSet("library", setOf("/b/two.pdf", "/a/one.pdf"))

        assertEquals(listOf("/a/one.pdf", "/b/two.pdf"), store.cachedLibrary())
    }

    @Test
    fun writesTheLibraryInTheSavedFormat() {
        store.setCachedLibrary(listOf("/a/one.pdf", "/b/two.pdf"))

        assertEquals(setOf("/a/one.pdf", "/b/two.pdf"), storage.getStringSet("library"))
    }

    @Test
    fun readsTheSavedHandAddedBooks() {
        storage.putStringSet("manual", setOf("/b/two.pdf", "/a/one.pdf"))

        assertEquals(listOf("/a/one.pdf", "/b/two.pdf"), store.manualBooks())
    }

    @Test
    fun writesHandAddedBooksInTheSavedFormat() {
        store.addManualBook("/a/one.pdf")
        store.addManualBook("/b/two.pdf")

        assertEquals(setOf("/a/one.pdf", "/b/two.pdf"), storage.getStringSet("manual"))
    }

    @Test
    fun readsSavedCollectionsAndTheirBooks() {
        storage.putString("collections", "Work\nSci Fi")
        storage.putStringSet("collection:Sci Fi", setOf(path))

        assertEquals(listOf("Work", "Sci Fi"), store.collections())
        assertEquals(setOf(path), store.booksIn("Sci Fi"))
        assertEquals(listOf("Sci Fi"), store.collectionsOf(path))
    }

    @Test
    fun writesCollectionsAndTheirBooksInTheSavedFormat() {
        createCollections("Work", "Sci Fi")
        store.setInCollection("Sci Fi", path, true)

        assertEquals("Work\nSci Fi", storage.getString("collections"))
        assertEquals(setOf(path), storage.getStringSet("collection:Sci Fi"))
    }

    @Test
    fun readsTheSavedTimeOfTheLastScan() {
        storage.putString("lastScan", "1766000000000")

        assertEquals(1_766_000_000_000L, store.lastScan())
    }

    @Test
    fun writesTheTimeOfTheLastScanInTheSavedFormat() {
        store.setLastScan(1_766_000_000_000L)

        assertEquals("1766000000000", storage.getString("lastScan"))
    }

    @Test
    fun readsASavedAuthor() {
        storage.putString("author:$path", "v1:100:5\nFrank Herbert")

        assertEquals("Frank Herbert", store.cachedAuthor(path, "v1:100:5"))
        assertEquals("v1:100:5", store.cachedStamp(path))
    }

    @Test
    fun writesAnAuthorInTheSavedFormat() {
        store.setCachedAuthor(path, "v1:100:5", "Frank Herbert")
        assertEquals("v1:100:5\nFrank Herbert", storage.getString("author:$path"))

        store.setCachedAuthor(path, "v1:100:5", null)
        assertEquals("v1:100:5\n", storage.getString("author:$path"))
    }

    // ---- Books that were moved or removed ----

    private val movedPath = "/storage/emulated/0/Download/Dune.pdf"

    @Test
    fun moveBookCarriesThePageBookmarksAndAuthor() {
        store.saveProgress(path, page = 41, pageCount = 300, now = 1_000L)
        store.toggleBookmark(path, 7)
        store.setCachedAuthor(path, "v1:100:5", "Frank Herbert")

        assertTrue(store.moveBook(path, movedPath))

        val after = reopened()
        assertEquals(BookRecord(movedPath, 41, 300, 1_000L, listOf(7)), after.record(movedPath))
        assertEquals("Frank Herbert", after.cachedAuthor(movedPath, "v1:100:5"))
        assertEquals(BookRecord(path), after.record(path))
        assertNull(after.cachedStamp(path))
    }

    @Test
    fun moveBookCarriesEveryCollectionMembership() {
        createCollections("Work", "Art", "Music")
        store.setInCollection("Work", path, true)
        store.setInCollection("Art", path, true)
        store.setInCollection("Art", "/other.pdf", true)

        assertTrue(store.moveBook(path, movedPath))

        val after = reopened()
        assertEquals(setOf(movedPath), after.booksIn("Work"))
        assertEquals(setOf(movedPath, "/other.pdf"), after.booksIn("Art"))
        assertEquals(emptySet<String>(), after.booksIn("Music"))
        assertEquals(emptyList<String>(), after.collectionsOf(path))
    }

    @Test
    fun moveBookMovesTheCollectionsOfABookNeverOpened() {
        createCollections("Work")
        store.setInCollection("Work", path, true)

        assertTrue(store.moveBook(path, movedPath))

        assertEquals(setOf(movedPath), reopened().booksIn("Work"))
        assertNull(storage.getString("book:$movedPath"))
    }

    @Test
    fun moveBookDoesNothingWhenTheNewPlaceHasBeenRead() {
        store.saveProgress(path, page = 41, pageCount = 300, now = 1_000L)
        store.saveProgress(movedPath, page = 3, pageCount = 300, now = 2_000L)
        store.setCachedAuthor(path, "v1:100:5", "Frank Herbert")
        createCollections("Work")
        store.setInCollection("Work", path, true)

        assertFalse(store.moveBook(path, movedPath))

        val after = reopened()
        assertEquals(41, after.record(path).lastPage)
        assertEquals(3, after.record(movedPath).lastPage)
        assertEquals("v1:100:5", after.cachedStamp(path))
        assertNull(after.cachedStamp(movedPath))
        assertEquals(setOf(path), after.booksIn("Work"))
    }

    @Test
    fun moveBookToTheSamePathDoesNothing() {
        store.saveProgress(path, page = 41, pageCount = 300, now = 1_000L)

        assertFalse(store.moveBook(path, path))

        assertEquals(41, reopened().record(path).lastPage)
    }

    @Test
    fun forgetDropsThePageBookmarksAndAuthorOfThatBookOnly() {
        store.saveProgress(path, page = 41, pageCount = 300, now = 1_000L)
        store.toggleBookmark(path, 7)
        store.setCachedAuthor(path, "v1:100:5", "Frank Herbert")
        store.saveProgress("/other.pdf", page = 2, pageCount = 10, now = 1_000L)

        store.forget(path)

        val after = reopened()
        assertEquals(BookRecord(path), after.record(path))
        assertNull(after.cachedAuthor(path, "v1:100:5"))
        assertNull(after.cachedStamp(path))
        assertEquals(2, after.record("/other.pdf").lastPage)
    }

    @Test
    fun forgetLeavesCollectionsAndHandAddedBooksAlone() {
        createCollections("Work")
        store.setInCollection("Work", path, true)
        store.addManualBook(path)

        store.forget(path)

        assertEquals(setOf(path), reopened().booksIn("Work"))
        assertEquals(listOf(path), reopened().manualBooks())
    }

    @Test
    fun cachedStampIsTheStampSavedWithTheAuthor() {
        assertNull(store.cachedStamp(path))

        store.setCachedAuthor(path, "v1:100:5", null)

        assertEquals("v1:100:5", reopened().cachedStamp(path))
    }

    // The stamp is stored with the author, so its form is part of the saved format too.
    @Test
    fun fileStampNamesTheVersionLengthAndDate() {
        assertEquals("v1:100:5", fileStamp(100L, 5L))
    }

    @Test
    fun stampLengthReadsTheLengthBack() {
        val stamp = fileStamp(3_000_000_000L, 1_766_000_000_000L)

        assertEquals(3_000_000_000L, stampLength(stamp))
    }

    @Test
    fun stampLengthIsNullForAnythingElse() {
        val others = listOf(null, "", "100:5", "v2:100:5", "v1:100", "v1:100:5:9", "v1:abc:5")

        for (stamp in others) {
            assertNull("stamp: $stamp", stampLength(stamp))
        }
    }

    @Test
    fun aCollectionCreatedAgainAfterDeletingItStartsEmpty() {
        createCollections("Work")
        store.setInCollection("Work", path, true)
        store.deleteCollection("Work")

        createCollections("Work")

        assertEquals(listOf("Work"), reopened().collections())
        assertEquals(emptySet<String>(), reopened().booksIn("Work"))
    }
}
