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
import java.io.File
import java.io.FileOutputStream

/**
 * Adds a PDF the reader picked themselves, for books the automatic search does not find.
 * A file that already sits on the phone's storage is used where it is; anything else
 * (a cloud file, for example) is copied into Folio's own storage.
 */
object ManualImport {

    private const val IMPORT_FOLDER = "imported"

    /** Where copies of picked PDFs are kept. */
    fun importedFolder(context: Context): File = File(context.filesDir, IMPORT_FOLDER)

    /**
     * Returns the PDF to add to the library, or null when the picked file is not a PDF Folio can open.
     * Reads files, so call it away from the main thread.
     */
    fun import(context: Context, uri: Uri): File? {
        val direct = directFile(context, uri)
        if (direct != null && isReadablePdf(direct)) return direct

        val copy = copyIntoApp(context, uri) ?: return null
        if (isReadablePdf(copy)) return copy
        copy.delete()
        return null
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

    private fun copyIntoApp(context: Context, uri: Uri): File? {
        var target: File? = null
        try {
            val folder = importedFolder(context)
            folder.mkdirs()
            val file = freeName(folder, DocumentPaths.safePdfName(displayName(context, uri)))
            val input = context.contentResolver.openInputStream(uri) ?: return null
            target = file
            input.use { source ->
                FileOutputStream(file).use { source.copyTo(it) }
            }
            if (file.length() == 0L) {
                file.delete()
                return null
            }
            return file
        } catch (e: Exception) {
            // Never leave half a book behind.
            target?.delete()
            return null
        }
    }

    private fun displayName(context: Context, uri: Uri): String? {
        val fromProvider: String? = try {
            context.contentResolver
                .query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }
        } catch (e: Exception) {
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

    private fun isReadablePdf(file: File): Boolean =
        try {
            ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { descriptor ->
                val renderer = PdfRenderer(descriptor)
                try {
                    renderer.pageCount > 0
                } finally {
                    renderer.close()
                }
            }
        } catch (e: Throwable) {
            false
        }
}
