package com.folio.reader.ui

import android.content.Context
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.folio.reader.data.BookStore
import com.folio.reader.data.ManualImport
import com.folio.reader.data.PdfScanner
import com.folio.reader.data.StorageAccess
import com.folio.reader.pdf.PdfMetadata
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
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

    /** Found books plus the ones the reader added by hand. */
    var books by mutableStateOf(merged())
        private set
    var scanning by mutableStateOf(false)
        private set
    var scanned by mutableStateOf(false)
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

    fun refresh() {
        if (scanning) return
        scanning = true
        loadAuthors(books)
        scope.launch {
            try {
                val result = withContext(Dispatchers.IO) { PdfScanner.scan(StorageAccess.roots(context)) }
                val now = System.currentTimeMillis()
                store.setCachedLibrary(result.map { it.absolutePath })
                store.setLastScan(now)
                found = result
                books = merged()
                lastScan = now
                scanned = true
                loadAuthors(books)
            } finally {
                scanning = false
            }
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
            val stamp = "${file.length()}:${file.lastModified()}"
            var author = store.cachedAuthor(path, stamp)
            if (author == null) {
                author = PdfMetadata.author(file) ?: ""
                store.setCachedAuthor(path, stamp, author)
            }
            if (author.isNotEmpty()) result[path] = author
        }
        return result
    }

    // ---- Books added by hand ----

    /** Adds a PDF the reader picked. Returns it, or null if it is not a PDF Folio can open. */
    suspend fun addManual(uri: Uri): File? {
        val file = withContext(Dispatchers.IO) { ManualImport.import(context, uri) } ?: return null
        store.addManualBook(file.absolutePath)
        books = merged()
        loadAuthors(listOf(file))
        return file
    }

    /** Only books that are in the library because the reader added them can be taken out again. */
    fun canRemove(file: File): Boolean {
        val path = file.absolutePath
        return path in store.manualBooks() && found.none { it.absolutePath == path }
    }

    fun removeManual(file: File) {
        val path = file.absolutePath
        store.removeManualBook(path)
        store.removeFromAllCollections(path)
        // A copy Folio made for itself is deleted; a file that lives elsewhere on the phone is left alone.
        if (file.parentFile == ManualImport.importedFolder(context)) {
            scope.launch(Dispatchers.IO) { file.delete() }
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
        val manual = store.manualBooks().map { File(it) }.filter { it.isFile }
        return (found + manual).distinctBy { it.absolutePath }
    }

    private companion object {
        const val AUTHOR_BATCH = 12
    }
}
