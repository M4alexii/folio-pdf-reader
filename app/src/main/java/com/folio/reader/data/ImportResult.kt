package com.folio.reader.data

import java.io.File

/** What happened when the reader picked a file to add to the library. */
sealed class ImportResult {

    /** The book is ready: either the file where it already was, or Folio's own copy of it. */
    data class Added(val file: File) : ImportResult()

    /** The file could not be added, and why. */
    data class Failed(val reason: Reason) : ImportResult()

    enum class Reason {
        /** Not a PDF, or a damaged one. */
        NOT_A_PDF,

        /** A PDF locked with a password. */
        PASSWORD_PROTECTED,

        /** The phone has no room for Folio's copy. */
        NO_SPACE,

        /** The file could not be read: offline cloud file, lost permission, or a provider error. */
        COULD_NOT_READ,
    }
}
