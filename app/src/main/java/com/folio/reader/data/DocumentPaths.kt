package com.folio.reader.data

/** Plain rules for turning what Android's file picker returns into file paths and file names. */
object DocumentPaths {

    const val EXTERNAL_STORAGE_AUTHORITY = "com.android.externalstorage.documents"
    const val DOWNLOADS_AUTHORITY = "com.android.providers.downloads.documents"

    /**
     * The real path behind a picked document, when Android tells us enough to know it.
     * Returns null for anything else (cloud files, for example), which then has to be copied.
     *
     * @param primaryRoot the phone's internal storage, for example `/storage/emulated/0`
     */
    fun pathFromDocumentId(authority: String?, documentId: String?, primaryRoot: String): String? {
        if (documentId.isNullOrEmpty()) return null
        return when (authority) {
            EXTERNAL_STORAGE_AUTHORITY -> {
                // "primary:Download/book.pdf" or "1A2B-3C4D:Books/book.pdf"
                val colon = documentId.indexOf(':')
                if (colon <= 0) return null
                val volume = documentId.substring(0, colon)
                val relative = documentId.substring(colon + 1)
                if (relative.isEmpty() || relative.split('/').any { it == ".." }) return null
                val root = if (volume.equals("primary", ignoreCase = true)) {
                    primaryRoot.trimEnd('/')
                } else {
                    "/storage/$volume"
                }
                "$root/$relative"
            }

            // "raw:/storage/emulated/0/Download/book.pdf"; other download ids give no path.
            DOWNLOADS_AUTHORITY ->
                if (documentId.startsWith("raw:/")) documentId.removePrefix("raw:") else null

            else -> null
        }
    }

    /** A safe name for a copied book: no folders, no odd characters, always ending in .pdf. */
    fun safePdfName(displayName: String?): String {
        val base = (displayName ?: "")
            .substringAfterLast('/')
            .substringAfterLast('\\')
            .replace(Regex("[\\u0000-\\u001f:*?\"<>|]"), "_")
            .trim()
            .trimStart('.')
        val named = base.ifEmpty { "book" }
        return if (named.endsWith(".pdf", ignoreCase = true)) named else "$named.pdf"
    }
}
