package com.folio.reader.data

import android.content.ContentResolver
import android.content.ContentUris
import android.content.Context
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.system.ErrnoException
import android.system.OsConstants
import android.util.Log
import com.folio.reader.data.ImportResult.Reason
import java.io.File
import java.io.FileOutputStream
import java.io.IOException

/**
 * Adds a PDF the reader picked themselves, for books the automatic search does not find.
 * A file that already sits on the phone's storage is used where it is; anything else
 * (a cloud file, for example) is copied into Folio's own storage.
 */
object ManualImport {

    private const val TAG = "Folio"
    private const val IMPORT_FOLDER = "imported"
    private const val HOUR_MILLIS = 60L * 60L * 1000L

    /** Where copies of picked PDFs are kept. */
    fun importedFolder(context: Context): File = File(context.filesDir, IMPORT_FOLDER)

    /**
     * Works out which file to add to the library, or why the picked file cannot be added.
     * Reads files and may copy a whole book, so call it away from the main thread.
     */
    fun import(context: Context, uri: Uri): ImportResult {
        val direct = directFile(context, uri)
        if (direct != null) {
            // The file is on the phone already: use it where it is, or say what is wrong with it.
            val problem = pdfProblem(direct) ?: return ImportResult.Added(direct)
            return ImportResult.Failed(problem)
        }

        val copy = try {
            copyIntoApp(context, uri)
        } catch (e: Exception) {
            Log.w(TAG, "Could not copy $uri", e)
            return ImportResult.Failed(if (isNoSpace(e)) Reason.NO_SPACE else Reason.COULD_NOT_READ)
        }
        val problem = pdfProblem(copy) ?: return ImportResult.Added(copy)
        if (!copy.delete()) Log.w(TAG, "Could not delete $copy")
        return ImportResult.Failed(problem)
    }

    /**
     * Deletes copies that are in no library: left behind when the app was closed in the middle of
     * adding a book. Recent files are left alone, since one of them may be being written right now.
     */
    fun deleteLeftovers(context: Context, listed: Set<String>) {
        val before = System.currentTimeMillis() - HOUR_MILLIS
        val files = importedFolder(context).listFiles() ?: return
        for (file in files) {
            if (file.absolutePath !in listed && file.lastModified() < before && !file.delete()) {
                Log.w(TAG, "Could not delete leftover copy $file")
            }
        }
    }

    /** The picked file where it already is on the phone, if Folio can find out where that is. */
    @Suppress("DEPRECATION")
    private fun directFile(context: Context, uri: Uri): File? {
        val path: String? = try {
            when {
                uri.scheme == ContentResolver.SCHEME_FILE -> uri.path
                DocumentsContract.isDocumentUri(context, uri) -> {
                    val authority = uri.authority
                    val documentId = DocumentsContract.getDocumentId(uri)
                    DocumentPaths.pathFromDocumentId(
                        authority = authority,
                        documentId = documentId,
                        primaryRoot = Environment.getExternalStorageDirectory().absolutePath,
                    ) ?: mediaLibraryPath(context, DocumentPaths.mediaStoreId(authority, documentId))
                }
                else -> null
            }
        } catch (e: Exception) {
            // Not a problem in itself: the file is copied instead.
            Log.w(TAG, "Could not find where $uri is kept", e)
            null
        }
        if (path == null) return null
        val file = File(path)
        return if (file.isFile && file.canRead()) file else null
    }

    /**
     * Android's picker names files in its Downloads and Documents views by a number, not a path.
     * The phone's media library knows the path for that number. Without this the book would be
     * copied, and then show up twice: the copy, and the original the automatic search finds.
     */
    @Suppress("DEPRECATION")
    private fun mediaLibraryPath(context: Context, id: Long?): String? {
        if (id == null) return null
        val row = ContentUris.withAppendedId(MediaStore.Files.getContentUri("external"), id)
        return context.contentResolver
            .query(row, arrayOf(MediaStore.MediaColumns.DATA), null, null, null)
            ?.use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }
    }

    /** Copies the picked file into Folio's storage. Throws when it cannot be read or written. */
    private fun copyIntoApp(context: Context, uri: Uri): File {
        val folder = importedFolder(context)
        if (!folder.isDirectory && !folder.mkdirs()) throw IOException("Cannot create $folder")
        val file = freeName(folder, DocumentPaths.safePdfName(displayName(context, uri)))
        val input = context.contentResolver.openInputStream(uri) ?: throw IOException("No data for $uri")
        try {
            input.use { source ->
                FileOutputStream(file).use { source.copyTo(it) }
            }
            if (file.length() == 0L) throw IOException("$uri is empty")
            return file
        } catch (e: Exception) {
            // Never leave half a book behind.
            file.delete()
            throw e
        }
    }

    private fun isNoSpace(error: Throwable): Boolean =
        generateSequence(error) { it.cause }
            .any { it is ErrnoException && it.errno == OsConstants.ENOSPC }

    private fun displayName(context: Context, uri: Uri): String? {
        val fromProvider: String? = try {
            context.contentResolver
                .query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }
        } catch (e: Exception) {
            Log.w(TAG, "Could not read the name of $uri", e)
            null
        }
        return fromProvider ?: uri.lastPathSegment
    }

    /** "Dune.pdf", or "Dune (2).pdf" if that name is taken. */
    private fun freeName(folder: File, name: String): File {
        val first = File(folder, name)
        if (!first.exists()) return first
        val base = name.substringBeforeLast('.')
        var number = 2
        while (true) {
            val candidate = File(folder, "$base ($number).pdf")
            if (!candidate.exists()) return candidate
            number++
        }
    }

    /** Null when Folio can open the file; otherwise what is wrong with it. */
    private fun pdfProblem(file: File): Reason? =
        try {
            ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { descriptor ->
                val renderer = PdfRenderer(descriptor)
                try {
                    if (renderer.pageCount > 0) null else Reason.NOT_A_PDF
                } finally {
                    renderer.close()
                }
            }
        } catch (e: SecurityException) {
            // What Android reports for a PDF that needs a password.
            Log.w(TAG, "$file needs a password", e)
            Reason.PASSWORD_PROTECTED
        } catch (e: Throwable) {
            Log.w(TAG, "$file is not a PDF Folio can open", e)
            Reason.NOT_A_PDF
        }
}
