package com.folio.reader.data

import java.io.File

/** Finds every PDF under the given storage folders. */
object PdfScanner {

    private const val MAX_DEPTH = 14

    fun scan(roots: List<File>): List<File> {
        val found = ArrayList<File>()
        val seen = HashSet<String>()
        for (root in roots) walk(root, 0, false, found, seen)
        return found.sortedBy { it.name.lowercase() }
    }

    /** The storage folders that could not be read at all (not mounted, or access was taken away). */
    fun unreadable(roots: List<File>): List<File> = roots.filter { it.listFiles() == null }

    fun isPdfName(name: String): Boolean = name.endsWith(".pdf", ignoreCase = true)

    /**
     * @param inTopAndroid true while looking directly inside a storage's top-level `Android` folder
     */
    private fun walk(
        dir: File,
        depth: Int,
        inTopAndroid: Boolean,
        found: MutableList<File>,
        seen: MutableSet<String>,
    ) {
        if (depth > MAX_DEPTH) return
        val children = dir.listFiles() ?: return
        for (child in children) {
            val name = child.name
            if (name.startsWith(".")) continue
            if (child.isDirectory) {
                // Android/data and Android/obb hold other apps' private files, never books.
                // Android/media is searched: that is where WhatsApp keeps documents it receives.
                if (inTopAndroid && (name == "data" || name == "obb")) continue
                walk(child, depth + 1, depth == 0 && name == "Android", found, seen)
            } else if (isPdfName(name) && child.length() > 0L) {
                if (seen.add(child.absolutePath)) found.add(child)
            }
        }
    }
}
