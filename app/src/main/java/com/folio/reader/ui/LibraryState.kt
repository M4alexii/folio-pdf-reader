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
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The books on the phone and the collections they are sorted into.
 * Starts from the last scan's list so the library appears at once.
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
        scope.launch {
            try {
                val result = withContext(Dispatchers.IO) { PdfScanner.scan(StorageAccess.roots(context)) }
                store.setCachedLibrary(result.map { it.absolutePath })
                found = result
                books = merged()
                scanned = true
            } finally {
                scanning = false
            }
        }
    }

    // ---- Books added by hand ----

    /** Adds a PDF the reader picked. Returns it, or null if it is not a PDF Folio can open. */
    suspend fun addManual(uri: Uri): File? {
        val file = withContext(Dispatchers.IO) { ManualImport.import(context, uri) } ?: return null
        store.addManualBook(file.absolutePath)
        books = merged()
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
}
