package com.folio.reader.data

import java.text.Normalizer

/** Lower-case and without accents, so "Coração" and "coracao" compare equal. */
fun searchKey(text: String): String =
    Normalizer.normalize(text, Normalizer.Form.NFD)
        .replace(Regex("\\p{M}+"), "")
        .lowercase()
        .trim()

/**
 * True when every word typed appears somewhere in the title or the author.
 * An empty search matches every book.
 */
fun matchesSearch(title: String, author: String?, query: String): Boolean {
    val words = searchKey(query).split(Regex("\\s+")).filter { it.isNotEmpty() }
    if (words.isEmpty()) return true
    val haystack = searchKey(title) + " " + searchKey(author ?: "")
    return words.all { it in haystack }
}

/** "just now", "2 mins ago", "1 hour ago", "3 days ago". */
fun timeAgo(now: Long, then: Long): String {
    val minutes = ((now - then) / 60_000L).coerceAtLeast(0L)
    val hours = minutes / 60
    val days = hours / 24
    return when {
        minutes < 1 -> "just now"
        minutes == 1L -> "1 min ago"
        minutes < 60 -> "$minutes mins ago"
        hours == 1L -> "1 hour ago"
        hours < 24 -> "$hours hours ago"
        days == 1L -> "1 day ago"
        else -> "$days days ago"
    }
}

/** "18 books found • Last rescan: 2 mins ago". The second part is left out before the first search. */
fun libraryFooter(count: Int, lastScan: Long, now: Long): String {
    val books = if (count == 1) "1 book found" else "$count books found"
    return if (lastScan <= 0L) books else "$books • Last rescan: ${timeAgo(now, lastScan)}"
}
