package com.folio.reader.pdf

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.util.LruCache
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

/** Book covers for the library: the first page of each PDF, drawn once and kept on disk. */
object Covers {

    private val gate = Semaphore(2)
    private val memory = LruCache<String, Bitmap>(40)

    suspend fun load(context: Context, file: File, widthPx: Int): Bitmap? = withContext(Dispatchers.IO) {
        val key = cacheKey(file)
        memory.get(key)?.let { return@withContext it }
        val onDisk = File(File(context.cacheDir, "covers"), "$key.jpg")
        val bitmap = readFromDisk(onDisk) ?: gate.withPermit {
            draw(file, widthPx)?.also { saveToDisk(it, onDisk) }
        }
        if (bitmap != null) memory.put(key, bitmap)
        bitmap
    }

    private fun readFromDisk(file: File): Bitmap? =
        if (file.isFile) runCatching { BitmapFactory.decodeFile(file.path) }.getOrNull() else null

    private fun saveToDisk(bitmap: Bitmap, target: File) {
        runCatching {
            target.parentFile?.mkdirs()
            FileOutputStream(target).use { bitmap.compress(Bitmap.CompressFormat.JPEG, 85, it) }
        }
    }

    private fun draw(file: File, widthPx: Int): Bitmap? =
        try {
            ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { descriptor ->
                val renderer = PdfRenderer(descriptor)
                try {
                    if (renderer.pageCount == 0) {
                        null
                    } else {
                        val page = renderer.openPage(0)
                        try {
                            val width = min(max(widthPx, 1), 480)
                            val ratio = page.height.toFloat() / max(page.width, 1)
                            val height = min(max((width * ratio).roundToInt(), 1), 960)
                            val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                            bitmap.eraseColor(Color.WHITE)
                            page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            bitmap
                        } finally {
                            page.close()
                        }
                    }
                } finally {
                    renderer.close()
                }
            }
        } catch (e: Throwable) {
            null
        }

    /** Changes when the file changes, so a replaced book gets a fresh cover. */
    private fun cacheKey(file: File): String {
        val text = "${file.absolutePath}|${file.length()}|${file.lastModified()}"
        val digest = MessageDigest.getInstance("MD5").digest(text.toByteArray())
        return digest.joinToString("") { "%02x".format(it) }
    }
}
