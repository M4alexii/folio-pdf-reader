package com.folio.reader.data

import java.io.File

/** Finds every PDF under the given storage folders. */
object PdfScanner {

    private const val MAX_DEPTH = 14

    fun scan(roots: List<File>): List<File> {
        val found = ArrayList<File>()
        val seen = HashSet<String>()
        for (root in roots) walk(root, 0, found, seen)
        return found.sortedBy { it.name.lowercase() }
    }

    fun isPdfName(name: String): Boolean = name.endsWith(".pdf", ignoreCase = true)

    private fun walk(dir: File, depth: Int, found: MutableList<File>, seen: MutableSet<String>) {
        if (depth > MAX_DEPTH) return
        val children = dir.listFiles() ?: return
        for (child in children) {
            val name = child.name
            if (name.startsWith(".")) continue
            if (child.isDirectory) {
                // The top-level Android folder holds other apps' private data, not books.
                if (depth == 0 && name == "Android") continue
                walk(child, depth + 1, found, seen)
            } else if (isPdfName(name) && child.length() > 0L) {
                if (seen.add(child.absolutePath)) found.add(child)
            }
        }
    }
}
