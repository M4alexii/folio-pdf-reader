package com.folio.reader.data

/** Plain rules for turning what Android's file picker returns into file paths and file names. */
object DocumentPaths {

    const val EXTERNAL_STORAGE_AUTHORITY = "com.android.externalstorage.documents"
    const val DOWNLOADS_AUTHORITY = "com.android.providers.downloads.documents"
    const val MEDIA_AUTHORITY = "com.android.providers.media.documents"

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
                if (!volume.all { it.isLetterOrDigit() || it == '-' }) return null
                if (relative.isEmpty() || hasParentStep(relative)) return null
                val root = if (volume.equals("primary", ignoreCase = true)) {
                    primaryRoot.trimEnd('/')
                } else {
                    "/storage/$volume"
                }
                "$root/$relative"
            }

            // "raw:/storage/emulated/0/Download/book.pdf"; other download ids give no path.
            DOWNLOADS_AUTHORITY -> {
                val path = documentId.removePrefix("raw:")
                if (documentId.startsWith("raw:/") && !hasParentStep(path)) path else null
            }

            else -> null
        }
    }

    /**
     * The media-library row behind ids such as `msf:123` (the picker's Downloads folder) or
     * `document:123` (its Documents, Images... views). Null when the id is not of that kind.
     */
    fun mediaStoreId(authority: String?, documentId: String?): Long? {
        if (documentId == null) return null
        val colon = documentId.indexOf(':')
        if (colon <= 0) return null
        val kind = documentId.substring(0, colon)
        val number = documentId.substring(colon + 1).toLongOrNull() ?: return null
        return when (authority) {
            DOWNLOADS_AUTHORITY -> if (kind == "msf") number else null
            MEDIA_AUTHORITY -> number
            else -> null
        }
    }

    /** A safe name for a copied book: no folders, no odd characters, not too long, always ending in .pdf. */
    fun safePdfName(displayName: String?): String {
        val base = (displayName ?: "")
            .substringAfterLast('/')
            .substringAfterLast('\\')
            .replace(Regex("[\\u0000-\\u001f:*?\"<>|]"), "_")
            .trim()
            .trimStart('.')
        val named = base.ifEmpty { "book" }
        val withExtension = if (named.endsWith(".pdf", ignoreCase = true)) named else "$named.pdf"
        if (withExtension.length <= MAX_FILE_NAME) return withExtension
        var cut = withExtension.dropLast(4).take(MAX_FILE_NAME - 4)
        // Never leave half of an emoji at the end of a name that had to be cut.
        if (cut.isNotEmpty() && cut.last().isHighSurrogate()) cut = cut.dropLast(1)
        return cut.trimEnd() + ".pdf"
    }

    private fun hasParentStep(path: String): Boolean = path.split('/').any { it == ".." }

    /** Short enough for any phone's file system, even with accented or non-Latin letters. */
    private const val MAX_FILE_NAME = 80
}
