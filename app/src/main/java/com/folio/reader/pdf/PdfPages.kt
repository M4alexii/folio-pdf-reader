package com.folio.reader.pdf

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.util.Log
import android.util.LruCache
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * One open PDF. Android's renderer can only draw one page at a time, so every draw waits its turn.
 */
class PdfPages private constructor(
    private val descriptor: ParcelFileDescriptor,
    private val renderer: PdfRenderer,
) {
    val pageCount: Int = renderer.pageCount

    private val lock = Mutex()
    private var closed = false

    private val cache = object : LruCache<String, Bitmap>(CACHE_BYTES) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }

    /**
     * Draws a page on white paper, sized to fit the box. Returns null if the page cannot be drawn.
     * A zoom above 1 gives a sharper image for when the reader has zoomed in.
     */
    suspend fun render(index: Int, boxWidth: Int, boxHeight: Int, zoom: Float = 1f): Bitmap? {
        if (index !in 0 until pageCount || boxWidth <= 0 || boxHeight <= 0) return null
        val key = "$index:$boxWidth:$boxHeight"
        val fitsCache = zoom <= 1f
        if (fitsCache) cache.get(key)?.let { return it }
        return withContext(Dispatchers.IO) {
            lock.withLock {
                if (closed) {
                    null
                } else {
                    val bitmap = draw(index, boxWidth, boxHeight, zoom)
                    if (bitmap != null && fitsCache) cache.put(key, bitmap)
                    bitmap
                }
            }
        }
    }

    private fun draw(index: Int, boxWidth: Int, boxHeight: Int, zoom: Float): Bitmap? =
        try {
            val page = renderer.openPage(index)
            try {
                val size = fitSize(page.width, page.height, boxWidth, boxHeight, zoom)
                val bitmap = Bitmap.createBitmap(size.width, size.height, Bitmap.Config.ARGB_8888)
                bitmap.eraseColor(Color.WHITE)
                page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                bitmap
            } finally {
                page.close()
            }
        } catch (e: Throwable) {
            // A damaged page or a phone short on memory: the reader is told, the app does not crash.
            Log.e("Folio", "Page ${index + 1} could not be drawn", e)
            null
        }

    /** Closes the file once any drawing in progress has finished. */
    fun closeAsync() {
        closer.launch {
            lock.withLock {
                if (!closed) {
                    closed = true
                    cache.evictAll()
                    runCatching { renderer.close() }
                    runCatching { descriptor.close() }
                }
            }
        }
    }

    companion object {
        private const val CACHE_BYTES = 48 * 1024 * 1024
        private val closer = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        /** Throws if the file is missing, damaged or password-protected. */
        fun open(file: File): PdfPages {
            val descriptor = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
            try {
                return PdfPages(descriptor, PdfRenderer(descriptor))
            } catch (e: Throwable) {
                runCatching { descriptor.close() }
                throw e
            }
        }
    }
}
