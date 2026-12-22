package com.folio.reader.pdf

import java.io.File
import java.io.RandomAccessFile

/**
 * Finds the author of a PDF, which Android's PdfRenderer cannot tell us.
 *
 * This is not a PDF parser. It looks at the two ends of the file, where the document information
 * and the XMP metadata normally are. An author kept in a compressed object stream, in an object of
 * its own (`/Author 12 0 R`) or far from both ends is not found.
 */
object PdfMetadata {

    private const val SCAN_BYTES = 512 * 1024
    private const val MAX_STRING_CHARS = 4096
    private const val MAX_AUTHOR_CHARS = 80
    private const val MAX_CREATOR_CHARS = 8 * 1024
    private const val AUTHOR_KEY = "/Author"
    private const val CREATOR_OPEN = "<dc:creator"
    private const val CREATOR_CLOSE = "</dc:creator>"
    private val LIST_ITEM = Regex("""<rdf:li(?:\s[^>]*)?>([^<]*)</rdf:li>""")
    private val NUMERIC_ENTITY = Regex("""&#(x[0-9A-Fa-f]{1,6}|[0-9]{1,7});""")

    /** The author stored in the PDF, or null when there is none Folio can read. Never throws. */
    fun author(file: File): String? = try {
        authorOrThrow(file)
    } catch (e: Throwable) {
        // Includes running out of memory on an odd file: no author is better than a crash.
        null
    }

    /**
     * Like [author], but lets a reading problem through, so the caller can tell "this PDF has no
     * author" (null) from "the file could not be read just now" (an exception) and try again later.
     */
    fun authorOrThrow(file: File): String? {
        val ends = readEnds(file)
        return if (ends.any { "/Encrypt" in it }) null else infoAuthor(ends) ?: xmpAuthor(ends)
    }

    /**
     * The start and the end of the file, or all of it when it is small. ISO-8859-1 turns every byte
     * into exactly one char, so these strings can be searched and still give the bytes back.
     */
    private fun readEnds(file: File): List<String> = RandomAccessFile(file, "r").use { input ->
        val length = input.length()
        if (length <= 2L * SCAN_BYTES) {
            listOf(readText(input, length.toInt()))
        } else {
            val head = readText(input, SCAN_BYTES)
            input.seek(length - SCAN_BYTES)
            listOf(head, readText(input, SCAN_BYTES))
        }
    }

    private fun readText(input: RandomAccessFile, count: Int): String {
        val bytes = ByteArray(count)
        input.readFully(bytes)
        return String(bytes, Charsets.ISO_8859_1)
    }

    /** The author from the document information dictionary. */
    private fun infoAuthor(ends: List<String>): String? =
        lastUsable(ends, AUTHOR_KEY) { text, at ->
            // A longer name such as /AuthorEvent has a letter here, so no string is found.
            stringAfter(text, at + AUTHOR_KEY.length)?.let { decode(it) }
        }

    /** The author from the XMP metadata. */
    private fun xmpAuthor(ends: List<String>): String? =
        lastUsable(ends, CREATOR_OPEN) { text, at -> firstListItem(text, at) }

    /**
     * Calls [read] wherever [mark] appears, the last place first because PDFs add newer information
     * at the end, and returns the first name that is not blank.
     */
    private fun lastUsable(ends: List<String>, mark: String, read: (String, Int) -> String?): String? {
        for (text in ends.asReversed()) {
            var at = text.lastIndexOf(mark)
            while (at >= 0) {
                val name = read(text, at)?.let { tidy(it) }
                if (name != null) return name
                at = text.lastIndexOf(mark, at - 1)
            }
        }
        return null
    }

    /** The bytes of the PDF string that follows [from], one char per byte, or null if none does. */
    private fun stringAfter(text: String, from: Int): String? {
        var i = from
        while (i < text.length && isPdfSpace(text[i])) i++
        return when (text.getOrNull(i)) {
            '(' -> literalString(text, i)
            '<' -> hexString(text, i)
            else -> null
        }
    }

    private fun isPdfSpace(c: Char): Boolean =
        c == ' ' || c == '\n' || c == '\r' || c == '\t' || c == '\u000C' || c == '\u0000'

    /** Reads the `( ... )` string that opens at [start]. */
    private fun literalString(text: String, start: Int): String? {
        val out = StringBuilder()
        var depth = 1
        var i = start + 1
        while (i < text.length && out.length < MAX_STRING_CHARS) {
            val c = text[i++]
            if (c == '\\') {
                i = readEscape(text, i, out)
                continue
            }
            if (c == '(') depth++
            if (c == ')') depth--
            if (depth == 0) return out.toString()
            out.append(c)
        }
        return null
    }

    /** Decodes the escape whose backslash is just before [at], and returns where to read on. */
    private fun readEscape(text: String, at: Int, out: StringBuilder): Int {
        if (at >= text.length) return at
        val c = text[at]
        var next = at + 1
        when (c) {
            'n' -> out.append('\n')
            'r' -> out.append('\r')
            't' -> out.append('\t')
            'b' -> out.append('\b')
            'f' -> out.append('\u000C')
            // A backslash at the end of a line joins the two lines.
            '\n' -> Unit
            '\r' -> if (next < text.length && text[next] == '\n') next++
            in '0'..'7' -> {
                var value = c - '0'
                while (next < at + 3 && next < text.length && text[next] in '0'..'7') {
                    value = value * 8 + (text[next] - '0')
                    next++
                }
                out.append((value and 0xFF).toChar())
            }
            // Covers ( ) and \, and drops the backslash before anything else.
            else -> out.append(c)
        }
        return next
    }

    /** Reads the `< ... >` string that opens at [start]. */
    private fun hexString(text: String, start: Int): String? {
        // "<<" opens a dictionary, not a string.
        if (text.getOrNull(start + 1) == '<') return null

        val out = StringBuilder()
        var high = -1
        var i = start + 1
        while (i < text.length && out.length < MAX_STRING_CHARS) {
            val c = text[i++]
            if (c == '>') {
                if (high >= 0) out.append((high * 16).toChar())
                return out.toString()
            }
            if (isPdfSpace(c)) continue
            val digit = c.digitToIntOrNull(16) ?: return null
            if (high < 0) {
                high = digit
            } else {
                out.append((high * 16 + digit).toChar())
                high = -1
            }
        }
        return null
    }

    /** Turns the bytes of a PDF string into text, going by its byte order mark. */
    private fun decode(raw: String): String {
        val bytes = raw.toByteArray(Charsets.ISO_8859_1)
        return when {
            raw.startsWith("\u00FE\u00FF") -> String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE)
            raw.startsWith("\u00FF\u00FE") -> String(bytes, 2, bytes.size - 2, Charsets.UTF_16LE)
            raw.startsWith("\u00EF\u00BB\u00BF") -> String(bytes, 3, bytes.size - 3, Charsets.UTF_8)
            else -> raw
        }
    }

    /** The first entry of the `<dc:creator>` list that opens at [open]. */
    private fun firstListItem(text: String, open: Int): String? {
        // Only look a short way ahead, so a damaged file full of opening tags cannot keep this busy.
        val block = text.substring(open, minOf(text.length, open + MAX_CREATOR_CHARS))
        // A very long list of authors may close beyond that distance: its first name still counts.
        val close = block.indexOf(CREATOR_CLOSE)
        val list = if (close < 0) block else block.substring(0, close)
        val item = LIST_ITEM.find(list) ?: return null
        val bytes = item.groupValues[1].toByteArray(Charsets.ISO_8859_1)

        // Numbered characters such as &#233; first; &amp; goes last, so that "&amp;lt;" stays "&lt;".
        return NUMERIC_ENTITY.replace(String(bytes, Charsets.UTF_8)) { match ->
            val digits = match.groupValues[1]
            val code = if (digits.startsWith("x")) digits.substring(1).toIntOrNull(16) else digits.toIntOrNull()
            if (code != null && code >= 32 && Character.isValidCodePoint(code)) {
                String(Character.toChars(code))
            } else {
                match.value
            }
        }
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&apos;", "'")
            .replace("&amp;", "&")
    }

    /** One clean line of at most [MAX_AUTHOR_CHARS] chars, or null when nothing is left. */
    private fun tidy(raw: String): String? {
        val out = StringBuilder()
        var spaceDue = false
        for (c in raw) {
            // Whitespace first: tabs and line breaks are control characters too.
            if (c.isWhitespace()) {
                spaceDue = out.isNotEmpty()
            } else if (!c.isISOControl()) {
                if (spaceDue) out.append(' ')
                spaceDue = false
                out.append(c)
            }
        }

        var name = out.toString()
        if (name.length > MAX_AUTHOR_CHARS) {
            // Never keep only the first half of a two-char symbol.
            val split = name[MAX_AUTHOR_CHARS - 1].isHighSurrogate()
            val end = if (split) MAX_AUTHOR_CHARS - 1 else MAX_AUTHOR_CHARS
            name = name.substring(0, end).trimEnd()
        }
        return name.takeIf { it.isNotEmpty() }
    }
}
