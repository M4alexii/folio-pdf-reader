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

    private fun write(record: BookRecord) {
        storage.putString(BOOK_PREFIX + record.path, record.encode())
    }

    private companion object {
        const val BOOK_PREFIX = "book:"
        const val DARK_KEY = "dark"
        const val LIBRARY_KEY = "library"
    }
}
