package com.folio.reader.ui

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
