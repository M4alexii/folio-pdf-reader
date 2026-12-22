package com.folio.reader.ui

import com.folio.reader.data.ImportResult

/** "Page 12 of 340" — pages are counted from 1 for the reader. */
fun pageOfLabel(page: Int, pageCount: Int): String = "Page ${page + 1} of $pageCount"

/** How far through the book a page is, from 0 to 100. */
fun percentRead(page: Int, pageCount: Int): Int =
    if (pageCount > 0) (((page + 1) * 100) / pageCount).coerceIn(0, 100) else 0

/** "Page 12 of 340 · 4%", as shown in the reader. */
fun pageProgressLabel(page: Int, pageCount: Int): String =
    "${pageOfLabel(page, pageCount)} · ${percentRead(page, pageCount)}%"

/** "4% read • Page 12 of 340", as shown under a book in the library. */
fun libraryProgressLabel(page: Int, pageCount: Int): String =
    "${percentRead(page, pageCount)}% read • ${pageOfLabel(page, pageCount)}"

/** What to tell the reader when a file they picked could not be added to the library. */
fun importFailureText(reason: ImportResult.Reason): String = when (reason) {
    ImportResult.Reason.NOT_A_PDF ->
        "That file is not a PDF, or it is damaged. Folio can only open PDF files."

    ImportResult.Reason.PASSWORD_PROTECTED ->
        "That PDF is locked with a password. Folio cannot open locked PDFs."

    ImportResult.Reason.NO_SPACE ->
        "There is not enough free space on the phone to copy that book. Free some space and try again."

    ImportResult.Reason.COULD_NOT_READ ->
        "Folio could not read that file. If it is kept in a cloud app such as Google Drive, " +
            "check the internet connection and try again."
}
