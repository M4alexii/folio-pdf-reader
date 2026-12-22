package com.folio.reader.ui

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.folio.reader.data.BookStore
import com.folio.reader.data.ImportResult
import com.folio.reader.data.ManualImport
import com.folio.reader.data.PdfScanner
import com.folio.reader.data.StorageAccess
import com.folio.reader.data.fileStamp
import com.folio.reader.data.stampLength
import com.folio.reader.pdf.PdfMetadata
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The books on the phone, their authors, the collections they are sorted into and what the
 * reader is searching for. Starts from the last scan's list so the library appears at once.
 */
class LibraryState(
    private val context: Context,
    private val store: BookStore,
    private val scope: CoroutineScope,
) {
    /** What the automatic search found last time. */
    private var found: List<File> = store.cachedLibrary().map { File(it) }

    /** Books the reader added by hand whose file is no longer where it was. Set by [merged]. */
    var missing by mutableStateOf<List<File>>(emptyList())
        private set

    /** Found books plus the ones the reader added by hand. */
    var books by mutableStateOf(merged())
        private set
    var scanning by mutableStateOf(false)
        private set
    var scanned by mutableStateOf(false)
        private set

    /** True when the phone's storage could not be read at all, so "no books" would be a wrong answer. */
    var scanFailed by mutableStateOf(false)
        private set

    /** How many picked files are being added right now. */
    var importing by mutableIntStateOf(0)
        private set

    /** Something the reader must be told. The library screen shows it, then calls [noticeShown]. */
    var notice by mutableStateOf<String?>(null)
        private set

    /** When the phone was last searched, or 0 if never. */
    var lastScan by mutableStateOf(store.lastScan())
        private set

    /** Authors read from the PDFs, by file path. Books without one are simply absent. */
    var authors by mutableStateOf<Map<String, String>>(emptyMap())
        private set

    /** What is typed in the search box. */
    var query by mutableStateOf("")

    /** Collection names in the order they were created. */
    var collections by mutableStateOf(store.collections())
        private set

    /** For each collection, the paths of the books in it. */
    var membership by mutableStateOf(loadMembership())
        private set

    /** The collection being shown, or null for all books. */
    var selectedCollection by mutableStateOf<String?>(null)

    private var cleanedLeftovers = false

    fun noticeShown() {
        notice = null
    }

    fun refresh() {
        if (scanning) return
        scanning = true
        loadAuthors(books)
        if (!cleanedLeftovers) {
            cleanedLeftovers = true
            val listed = store.manualBooks().toSet()
            scope.launch(Dispatchers.IO) { ManualImport.deleteLeftovers(context, listed) }
        }
        scope.launch {
            try {
                val roots = StorageAccess.roots(context)
                val result = withContext(Dispatchers.IO) {
                    if (roots.isNotEmpty() && PdfScanner.unreadable(roots).size == roots.size) {
                        null
                    } else {
                        PdfScanner.scan(roots).also { carryOverMovedBooks(it) }
                    }
                }
                if (result == null) {
                    // Keep the last list rather than replace it with "no books".
                    Log.w(TAG, "The phone's storage could not be read: $roots")
                    scanFailed = true
                    return@launch
                }
                val now = System.currentTimeMillis()
                store.setCachedLibrary(result.map { it.absolutePath })
                store.setLastScan(now)
                found = result
                books = merged()
                reloadCollections()
                lastScan = now
                scanFailed = false
                scanned = true
                loadAuthors(books)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Looking for books failed", e)
                scanFailed = true
            } finally {
                scanning = false
            }
        }
    }

    /**
     * A book that was moved to another folder keeps its page, bookmarks and collections: when a
     * file from the last search is gone and exactly one new file has the same name (and, when
     * known, the same size), its reading record moves with it.
     */
    private fun carryOverMovedBooks(result: List<File>) {
        val before = store.cachedLibrary().toSet()
        if (before.isEmpty()) return
        val after = result.map { it.absolutePath }.toSet()
        val freshByName = (after - before).groupBy { File(it).name }
        for (old in before - after) {
            val target = freshByName[File(old).name]?.singleOrNull() ?: continue
            val knownSize = stampLength(store.cachedStamp(old))
            if (knownSize != null && knownSize != File(target).length()) continue
            if (store.moveBook(old, target)) Log.i(TAG, "$old is now $target; its reading record moved with it")
        }
    }

    /** Reads each book's author once and remembers it, so later starts do not open the files again. */
    private fun loadAuthors(files: List<File>) {
        if (files.isEmpty()) return
        scope.launch {
            // A few books at a time, so authors show up as they are read instead of all at the end.
            for (batch in files.chunked(AUTHOR_BATCH)) {
                val read = withContext(Dispatchers.IO) { readAuthors(batch) }
                if (read.isNotEmpty()) authors = authors + read
            }
        }
    }

    private fun readAuthors(files: List<File>): Map<String, String> {
        val result = HashMap<String, String>()
        for (file in files) {
            val path = file.absolutePath
            val stamp = fileStamp(file.length(), file.lastModified())
            var author = store.cachedAuthor(path, stamp)
            if (author == null) {
                author = try {
                    PdfMetadata.authorOrThrow(file) ?: ""
                } catch (e: Throwable) {
                    // Not remembered, so it is tried again next time instead of staying "no author".
                    Log.w(TAG, "Could not read the author of $path", e)
                    continue
                }
                store.setCachedAuthor(path, stamp, author)
            }
            if (author.isNotEmpty()) result[path] = author
        }
        return result
    }

    // ---- Books added by hand ----

    /**
     * Adds a PDF the reader picked. Returns it, or null if it could not be added, in which case
     * [notice] says why. The work runs in the library's own scope, so a slow copy still ends with
     * the book in the library even if the reader has moved to another screen in the meantime.
     */
    suspend fun addManual(uri: Uri): File? = scope.async {
        importing++
        try {
            val result = withContext(Dispatchers.IO) {
                ManualImport.import(context, uri).also {
                    // Listed here, on the copying thread: a finished copy is never left out of the library.
                    if (it is ImportResult.Added) store.addManualBook(it.file.absolutePath)
                }
            }
            when (result) {
                is ImportResult.Added -> {
                    val file = result.file
                    // Make sure the new book is in view when the reader comes back to the library.
                    query = ""
                    selectedCollection?.let { store.setInCollection(it, file.absolutePath, true) }
                    books = merged()
                    reloadCollections()
                    loadAuthors(listOf(file))
                    file
                }

                is ImportResult.Failed -> {
                    notice = importFailureText(result.reason)
                    null
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            // Caught here so that one bad file cannot stop the library's other work.
            Log.e(TAG, "Adding $uri failed", e)
            notice = "Folio could not add that file. Please try again."
            null
        } finally {
            importing--
        }
    }.await()

    /** Only books that are in the library because the reader added them can be taken out again. */
    fun canRemove(file: File): Boolean {
        val path = file.absolutePath
        return path in store.manualBooks() && found.none { it.absolutePath == path }
    }

    fun removeManual(file: File) {
        val path = file.absolutePath
        store.removeManualBook(path)
        store.removeFromAllCollections(path)
        // A copy Folio made for itself is deleted, along with its page and bookmarks, so a later
        // book with the same name starts fresh. A file that lives elsewhere on the phone is left alone.
        if (file.parentFile == ManualImport.importedFolder(context)) {
            store.forget(path)
            scope.launch(Dispatchers.IO) {
                if (!file.delete()) Log.w(TAG, "Could not delete $file")
            }
        }
        books = merged()
        reloadCollections()
    }

    /** Stops listing the hand-added books whose files are gone. Their page and bookmarks are kept. */
    fun forgetMissing() {
        for (file in missing) {
            store.removeManualBook(file.absolutePath)
            store.removeFromAllCollections(file.absolutePath)
        }
        books = merged()
        reloadCollections()
    }

    // ---- Collections ----

    /** Returns the tidied name, or null if the name is empty or already used. */
    fun createCollection(name: String): String? {
        val created = store.createCollection(name)
        if (created != null) reloadCollections()
        return created
    }

    fun renameCollection(oldName: String, newName: String): String? {
        val renamed = store.renameCollection(oldName, newName)
        if (renamed != null) {
            if (selectedCollection == oldName) selectedCollection = renamed
            reloadCollections()
        }
        return renamed
    }

    fun deleteCollection(name: String) {
        store.deleteCollection(name)
        if (selectedCollection == name) selectedCollection = null
        reloadCollections()
    }

    fun setInCollection(name: String, file: File, member: Boolean) {
        store.setInCollection(name, file.absolutePath, member)
        reloadCollections()
    }

    fun collectionsOf(file: File): Set<String> {
        val path = file.absolutePath
        return membership.filterValues { path in it }.keys
    }

    private fun reloadCollections() {
        collections = store.collections()
        membership = loadMembership()
    }

    private fun loadMembership(): Map<String, Set<String>> =
        store.collections().associateWith { store.booksIn(it) }

    private fun merged(): List<File> {
        val (present, gone) = store.manualBooks().map { File(it) }.partition { it.isFile }
        if (gone.isNotEmpty()) Log.w(TAG, "Hand-added books not found: $gone")
        missing = gone
        return (found + present).distinctBy { it.absolutePath }
    }

    private companion object {
        const val TAG = "Folio"
        const val AUTHOR_BATCH = 12
    }
}
