package com.folio.reader.data

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class PdfScannerTest {

    @get:Rule
    val tmp = TemporaryFolder()

    /** Creates a file under the temporary root, making its parent folders first. */
    private fun create(relativePath: String, content: String = "%PDF-1.4"): File {
        val file = File(tmp.root, relativePath)
        file.parentFile?.mkdirs()
        file.writeText(content)
        return file
    }

    private fun scannedNames(): List<String> = PdfScanner.scan(listOf(tmp.root)).map { it.name }

    @Test
    fun findsPdfsInNestedFoldersWithLowerOrUpperCaseExtension() {
        create("top.pdf")
        create("Books/novel.PDF")
        create("Books/Science/Physics/deep.pdf")

        assertEquals(listOf("deep.pdf", "novel.PDF", "top.pdf"), scannedNames())
    }

    @Test
    fun ignoresOtherFilesAndEmptyPdfs() {
        create("keep.pdf")
        create("notes.txt")
        create("book.epub")
        create("partial.pdf.tmp")
        create("empty.pdf", content = "")
        File(tmp.root, "folder.pdf").mkdirs()

        assertEquals(listOf("keep.pdf"), scannedNames())
    }

    @Test
    fun ignoresHiddenFilesAndFolders() {
        create("visible.pdf")
        create(".hidden.pdf")
        create(".thumbnails/cached.pdf")
        create("Books/.trash/deleted.pdf")

        assertEquals(listOf("visible.pdf"), scannedNames())
    }

    @Test
    fun skipsOtherAppsPrivateFoldersOnlyAtTheTopOfARoot() {
        create("Android/data/com.example/private.pdf")
        create("Android/obb/com.example/game.pdf")
        create("Books/Android/data/guide.pdf")

        assertEquals(listOf("guide.pdf"), scannedNames())
    }

    @Test
    fun findsDocumentsReceivedByWhatsAppUnderAndroidMedia() {
        create("Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Documents/received.pdf")
        create("Android/data/com.whatsapp/files/private.pdf")

        assertEquals(listOf("received.pdf"), scannedNames())
    }

    @Test
    fun sortsByFileNameIgnoringCaseAndFolder() {
        create("a/cherry.pdf")
        create("b/Banana.pdf")
        create("z/apple.pdf")
        create("Date.pdf")

        assertEquals(listOf("apple.pdf", "Banana.pdf", "cherry.pdf", "Date.pdf"), scannedNames())
    }

    @Test
    fun scanningTheSameRootTwiceDoesNotDuplicateBooks() {
        val book = create("Books/novel.pdf")

        val found = PdfScanner.scan(listOf(tmp.root, tmp.root))

        assertEquals(listOf(book.absolutePath), found.map { it.absolutePath })
    }

    @Test
    fun isPdfNameLooksOnlyAtTheExtension() {
        assertTrue(PdfScanner.isPdfName("book.pdf"))
        assertTrue(PdfScanner.isPdfName("BOOK.PDF"))
        assertTrue(PdfScanner.isPdfName("my book.v2.Pdf"))
        assertFalse(PdfScanner.isPdfName("book.pdfx"))
        assertFalse(PdfScanner.isPdfName("book.pdf.txt"))
        assertFalse(PdfScanner.isPdfName("bookpdf"))
        assertFalse(PdfScanner.isPdfName(""))
    }

    @Test
    fun aPdfDirectlyInsideTheTopAndroidFolderIsFound() {
        create("Android/loose.pdf")

        assertEquals(listOf("loose.pdf"), scannedNames())
    }

    @Test
    fun hiddenFoldersInsideAndroidMediaAreStillSkipped() {
        create("Android/media/com.whatsapp/.Statuses/status.pdf")
        create("Android/media/com.whatsapp/received.pdf")

        assertEquals(listOf("received.pdf"), scannedNames())
    }

    @Test
    fun onlyDataAndObbRightInsideTheTopAndroidFolderAreSkipped() {
        create("data/own.pdf")
        create("Android/media/com.example/data/shared.pdf")

        assertEquals(listOf("own.pdf", "shared.pdf"), scannedNames())
    }

    @Test
    fun rootsThatCannotBeListedAreUnreadable() {
        val missing = File(tmp.root, "not-mounted")
        val plainFile = create("book.pdf")

        assertEquals(
            listOf(missing, plainFile),
            PdfScanner.unreadable(listOf(tmp.root, missing, plainFile)),
        )
    }

    @Test
    fun normalFoldersAreNotUnreadable() {
        create("Books/novel.pdf")
        val empty = File(tmp.root, "empty")
        empty.mkdirs()

        assertEquals(emptyList<File>(), PdfScanner.unreadable(listOf(tmp.root, empty)))
    }
}
