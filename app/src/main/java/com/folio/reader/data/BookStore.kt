package com.folio.reader.data

/** What Folio remembers about one book. Page numbers are zero-based. */
data class BookRecord(
    val path: String,
    val lastPage: Int = 0,
    val pageCount: Int = 0,
    val lastOpened: Long = 0L,
    val bookmarks: List<Int> = emptyList(),
) {
    /** True once the book has been opened at least once. */
    val started: Boolean get() = lastOpened > 0L && pageCount > 0

    fun encode(): String = "$lastPage|$pageCount|$lastOpened|${bookmarks.joinToString(",")}"

    companion object {
        /** Reads a stored value back. Anything unreadable becomes a fresh, unread book. */
        fun decode(path: String, value: String?): BookRecord {
            val parts = value?.split("|") ?: return BookRecord(path)
            if (parts.size < 4) return BookRecord(path)
            val lastPage = parts[0].toIntOrNull()
            val pageCount = parts[1].toIntOrNull()
            val lastOpened = parts[2].toLongOrNull()
            if (lastPage == null || pageCount == null || lastOpened == null) return BookRecord(path)
            val bookmarks = parts[3].split(",")
                .mapNotNull { it.toIntOrNull() }
                .filter { it >= 0 }
                .distinct()
                .sorted()
            return BookRecord(
                path = path,
                lastPage = lastPage.coerceAtLeast(0),
                pageCount = pageCount.coerceAtLeast(0),
                lastOpened = lastOpened,
                bookmarks = bookmarks,
            )
        }
    }
}

/** The small part of SharedPreferences that Folio needs, so the logic can be tested without a phone. */
interface KeyValueStore {
    fun getString(key: String): String?
    fun putString(key: String, value: String?)
    fun getStringSet(key: String): Set<String>
    fun putStringSet(key: String, value: Set<String>)
}

/**
 * Reading progress, bookmarks, the dark-mode choice and the list of books found on the phone.
 * Each book is stored under its own key (the file path), so paths never need escaping.
 */
class BookStore(private val storage: KeyValueStore) {

    fun record(path: String): BookRecord =
        BookRecord.decode(path, storage.getString(BOOK_PREFIX + path))

    /** Remembers the page the reader is on. Bookmarks are kept. */
    fun saveProgress(path: String, page: Int, pageCount: Int, now: Long): BookRecord {
        val updated = record(path).copy(
            lastPage = page.coerceAtLeast(0),
            pageCount = pageCount.coerceAtLeast(0),
            lastOpened = now,
        )
        write(updated)
        return updated
    }

    /** Marks the page, or removes the mark if it is already there. */
    fun toggleBookmark(path: String, page: Int): BookRecord {
        val current = record(path)
        val marks = if (page in current.bookmarks) {
            current.bookmarks.filter { it != page }
        } else {
            (current.bookmarks + page).sorted()
        }
        val updated = current.copy(bookmarks = marks)
        write(updated)
        return updated
    }

    fun removeBookmark(path: String, page: Int): BookRecord {
        val current = record(path)
        val updated = current.copy(bookmarks = current.bookmarks.filter { it != page })
        write(updated)
        return updated
    }

    /** The reader's own choice, or null when they have not chosen and the phone's setting applies. */
    fun darkMode(): Boolean? = when (storage.getString(DARK_KEY)) {
        "1" -> true
        "0" -> false
        else -> null
    }

    fun setDarkMode(dark: Boolean) {
        storage.putString(DARK_KEY, if (dark) "1" else "0")
    }

    /** The books found by the last scan, so the library can appear before a new scan finishes. */
    fun cachedLibrary(): List<String> = storage.getStringSet(LIBRARY_KEY).sorted()

    fun setCachedLibrary(paths: List<String>) {
        storage.putStringSet(LIBRARY_KEY, paths.toSet())
    }

    // ---- The last search of the phone ----

    /** When the phone was last searched for PDFs, or 0 if never. */
    fun lastScan(): Long = storage.getString(LAST_SCAN_KEY)?.toLongOrNull() ?: 0L

    fun setLastScan(time: Long) {
        storage.putString(LAST_SCAN_KEY, time.toString())
    }

    // ---- Authors read from the PDFs ----

    /**
     * The author remembered for this exact version of the file: a name, "" when the PDF has none,
     * or null when it has not been looked up yet (or the file has changed since).
     */
    fun cachedAuthor(path: String, fileStamp: String): String? {
        val value = storage.getString(AUTHOR_PREFIX + path) ?: return null
        val cut = value.indexOf('\n')
        if (cut < 0 || value.substring(0, cut) != fileStamp) return null
        return value.substring(cut + 1)
    }

    fun setCachedAuthor(path: String, fileStamp: String, author: String?) {
        storage.putString(AUTHOR_PREFIX + path, fileStamp + "\n" + (author ?: ""))
    }

    /** The file stamp saved with the author, or null if this book's author was never looked up. */
    fun cachedStamp(path: String): String? {
        val value = storage.getString(AUTHOR_PREFIX + path) ?: return null
        val cut = value.indexOf('\n')
        return if (cut < 0) null else value.substring(0, cut)
    }

    // ---- Books that were moved or removed ----

    /**
     * A book's file was moved to another folder: carry its page, bookmarks, author and collections
     * over to the new place. Does nothing if the new place already has a reading record of its own.
     * Returns true when the record was moved.
     */
    fun moveBook(oldPath: String, newPath: String): Boolean {
        if (oldPath == newPath) return false
        val oldValue = storage.getString(BOOK_PREFIX + oldPath)
        if (record(newPath).started) return false

        if (oldValue != null) storage.putString(BOOK_PREFIX + newPath, oldValue)
        val author = storage.getString(AUTHOR_PREFIX + oldPath)
        if (author != null) storage.putString(AUTHOR_PREFIX + newPath, author)
        for (name in collections()) {
            val books = booksIn(name)
            if (oldPath in books) storage.putStringSet(COLLECTION_PREFIX + name, books - oldPath + newPath)
        }
        // A book the reader added by hand stays listed under its new place, not as a missing file.
        val manual = storage.getStringSet(MANUAL_KEY)
        if (oldPath in manual) storage.putStringSet(MANUAL_KEY, manual - oldPath + newPath)
        forget(oldPath)
        return true
    }

    /** Drops everything remembered about a book that is gone for good: page, bookmarks and author. */
    fun forget(path: String) {
        storage.putString(BOOK_PREFIX + path, null)
        storage.putString(AUTHOR_PREFIX + path, null)
    }

    // ---- Books the reader added by hand ----

    /** PDFs the reader picked themselves. They stay in the library whatever a scan finds. */
    fun manualBooks(): List<String> = storage.getStringSet(MANUAL_KEY).sorted()

    fun addManualBook(path: String) {
        storage.putStringSet(MANUAL_KEY, storage.getStringSet(MANUAL_KEY) + path)
    }

    fun removeManualBook(path: String) {
        storage.putStringSet(MANUAL_KEY, storage.getStringSet(MANUAL_KEY) - path)
    }

    // ---- Collections ----

    /** Collection names, in the order they were created. */
    fun collections(): List<String> =
        storage.getString(COLLECTIONS_KEY)?.split("\n")?.filter { it.isNotEmpty() } ?: emptyList()

    /** Returns the tidied name, or null if it is empty or a collection with that name already exists. */
    fun createCollection(rawName: String): String? {
        val name = cleanCollectionName(rawName) ?: return null
        val existing = collections()
        if (existing.any { it.equals(name, ignoreCase = true) }) return null
        writeCollections(existing + name)
        return name
    }

    /** Renames a collection and keeps its books. Returns the new name, or null if it cannot be used. */
    fun renameCollection(oldName: String, rawNewName: String): String? {
        val newName = cleanCollectionName(rawNewName) ?: return null
        val existing = collections()
        if (oldName !in existing) return null
        if (newName == oldName) return oldName
        if (existing.any { it != oldName && it.equals(newName, ignoreCase = true) }) return null
        val books = booksIn(oldName)
        storage.putStringSet(COLLECTION_PREFIX + oldName, emptySet())
        storage.putStringSet(COLLECTION_PREFIX + newName, books)
        writeCollections(existing.map { if (it == oldName) newName else it })
        return newName
    }

    /** Deletes the collection. The books themselves are untouched. */
    fun deleteCollection(name: String) {
        storage.putStringSet(COLLECTION_PREFIX + name, emptySet())
        writeCollections(collections().filter { it != name })
    }

    fun booksIn(name: String): Set<String> = storage.getStringSet(COLLECTION_PREFIX + name)

    /** A book can be in several collections. */
    fun collectionsOf(path: String): List<String> = collections().filter { path in booksIn(it) }

    fun setInCollection(name: String, path: String, member: Boolean) {
        if (name !in collections()) return
        val current = booksIn(name)
        storage.putStringSet(COLLECTION_PREFIX + name, if (member) current + path else current - path)
    }

    fun removeFromAllCollections(path: String) {
        for (name in collections()) setInCollection(name, path, false)
    }

    private fun writeCollections(names: List<String>) {
        storage.putString(COLLECTIONS_KEY, names.joinToString("\n"))
    }

    private fun write(record: BookRecord) {
        storage.putString(BOOK_PREFIX + record.path, record.encode())
    }

    private companion object {
        const val BOOK_PREFIX = "book:"
        const val DARK_KEY = "dark"
        const val LIBRARY_KEY = "library"
        const val LAST_SCAN_KEY = "lastScan"
        const val AUTHOR_PREFIX = "author:"
        const val MANUAL_KEY = "manual"
        const val COLLECTIONS_KEY = "collections"
        const val COLLECTION_PREFIX = "collection:"
    }
}

/**
 * Identifies one version of a file: it changes when the file's size or date changes.
 * The leading version lets a future, better reader look at unchanged books again.
 */
fun fileStamp(length: Long, lastModified: Long): String = "v1:$length:$lastModified"

/** The file size inside a [fileStamp], or null if the stamp is missing or in another form. */
fun stampLength(stamp: String?): Long? {
    val parts = stamp?.split(":") ?: return null
    if (parts.size != 3 || parts[0] != "v1") return null
    return parts[1].toLongOrNull()
}

/** The longest name a collection can have. */
const val MAX_COLLECTION_NAME = 40

/** Trims a typed collection name and squeezes runs of spaces; null when nothing is left. */
fun cleanCollectionName(raw: String): String? {
    var name = raw.replace(Regex("\\s+"), " ").trim().take(MAX_COLLECTION_NAME)
    // Never leave half of an emoji at the end of a name that had to be cut.
    if (name.isNotEmpty() && name.last().isHighSurrogate()) name = name.dropLast(1)
    return name.trim().ifEmpty { null }
}
