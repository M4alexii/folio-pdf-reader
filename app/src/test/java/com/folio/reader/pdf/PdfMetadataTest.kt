package com.folio.reader.pdf

import java.io.File
import java.io.IOException
import java.nio.charset.Charset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class PdfMetadataTest {

    @get:Rule
    val folder = TemporaryFolder()

    @Test
    fun readsAPlainLiteralAuthor() {
        assertEquals("Jane Austen", authorOf("/Author (Jane Austen)"))
        assertEquals("Jane Austen", authorOf("/Author(Jane Austen)"))
        assertEquals("Jane Austen", authorOf("/Author\r\n(Jane Austen)"))
    }

    @Test
    fun keepsNestedParentheses() {
        assertEquals("Ann (Annie (A.)) Smith", authorOf("/Author (Ann (Annie (A.)) Smith)"))
    }

    @Test
    fun decodesTheLetterEscapes() {
        // \n \r \t and \f end up as spaces. \b is a control character, so it goes.
        assertEquals("A B C DE F", authorOf("""/Author (A\nB\rC\tD\bE\fF)"""))
    }

    @Test
    fun decodesEscapedParenthesesAndBackslashes() {
        assertEquals("(a) b\\c ) d (", authorOf("""/Author (\(a\) b\\c \) d \()"""))
        assertEquals("q", authorOf("""/Author (\q)"""))
    }

    @Test
    fun decodesOctalEscapes() {
        assertEquals("ABC", authorOf("""/Author (\101\102\103)"""))
        assertEquals("José", authorOf("""/Author (Jos\351)"""))
        // Two digits: \53 is a plus sign and \40 a space.
        assertEquals("a+b c", authorOf("""/Author (a\53b\40c)"""))
        // One digit: \7 is a bell, a control character, so it goes.
        assertEquals("XY", authorOf("""/Author (X\7Y)"""))
        // Never more than three digits, and 8 is not an octal digit.
        assertEquals("A2 -8", authorOf("""/Author (\1012 \558)"""))
    }

    @Test
    fun joinsLinesSplitByABackslash() {
        assertEquals("Garcia", authorOf("/Author (Gar\\\ncia)"))
        assertEquals("Garcia", authorOf("/Author (Gar\\\r\ncia)"))
        assertEquals("Garcia", authorOf("/Author (Gar\\\rcia)"))
    }

    @Test
    fun readsAHexString() {
        assertEquals("Jane Austen", authorOf("/Author <4A616E652041757374656E>"))
        assertEquals("Jane Austen", authorOf("/Author<4a616e65\n20 41 75 73 74 65 6e >"))
    }

    @Test
    fun padsAnOddHexDigitWithZero() {
        assertEquals("Jop", authorOf("/Author <4A6F7>"))
    }

    @Test
    fun doesNotTakeADictionaryOrOtherTextForAHexString() {
        assertNull(authorOf("/Author << /First (Jane) >>"))
        assertNull(authorOf("/Author <Jane>"))
    }

    @Test
    fun readsUtf16InALiteralString() {
        assertEquals("José Saramago", PdfMetadata.author(utf16Literal("José Saramago")))
        assertEquals("Clarice Lispector", PdfMetadata.author(utf16Literal("Clarice Lispector")))
    }

    @Test
    fun readsUtf16InAHexString() {
        assertEquals("José Saramago", authorOf("/Author <FEFF${hex("José Saramago")}>"))
        assertEquals("Clarice Lispector", authorOf("/Author <FEFF${hex("Clarice Lispector")}>"))
    }

    @Test
    fun goesByTheOtherByteOrderMarks() {
        assertEquals("José", authorOf("/Author <FFFE${hex("José", Charsets.UTF_16LE)}>"))
        assertEquals("José", authorOf("/Author <EFBBBF${hex("José", Charsets.UTF_8)}>"))
    }

    @Test
    fun readsLatin1WithoutAByteOrderMark() {
        assertEquals("Gabriel García Márquez", authorOf("/Author (Gabriel García Márquez)"))
    }

    @Test
    fun findsTheAuthorAtTheStartOfABigBook() {
        val file = pdf("%PDF-1.7\n<< /Author (Head Author) >>\n" + filler(1400) + "\n%%EOF\n")

        assertEquals("Head Author", PdfMetadata.author(file))
    }

    @Test
    fun findsTheAuthorAtTheEndOfABigBook() {
        val file = pdf("%PDF-1.7\n" + filler(1400) + "\n<< /Author (Tail Author) >>\n%%EOF\n")

        assertEquals("Tail Author", PdfMetadata.author(file))
    }

    @Test
    fun theAuthorAtTheEndOfABigBookBeatsTheOneAtTheStart() {
        val file = pdf("<< /Author (Old) >>\n" + filler(1400) + "\n<< /Author (New) >>\n")

        assertEquals("New", PdfMetadata.author(file))
    }

    @Test
    fun doesNotReadTheMiddleOfABigBook() {
        val file = pdf("%PDF-1.7\n" + filler(700) + "<< /Author (Middle) >>" + filler(700))

        assertNull(PdfMetadata.author(file))
    }

    @Test
    fun theLastAuthorWins() {
        assertEquals("Second", authorOf("/Author (First) >>\n<< /Author (Second)"))
    }

    @Test
    fun aLaterUnusableAuthorDoesNotHideTheEarlierOne() {
        for (later in listOf("()", "(   )", "<>", "<FEFF>", "<FEFF0020>", "12 0 R")) {
            assertEquals(later, "Kept", authorOf("/Author (Kept) >>\n<< /Author $later"))
        }
    }

    @Test
    fun ignoresLongerNamesThatStartWithAuthor() {
        assertNull(authorOf("/AuthorEvent (Not a person)"))
        assertNull(authorOf("/Authors (Not a person)"))
        assertEquals("Jane", authorOf("/Author (Jane) /AuthorEvent (DocOpen)"))
    }

    @Test
    fun givesNothingForAnEncryptedFile() {
        val file = pdf("<< /Author (Jane) >>\ntrailer\n<< /Encrypt 5 0 R >>\n%%EOF\n")

        assertNull(PdfMetadata.author(file))
    }

    @Test
    fun fallsBackToTheFirstXmpCreator() {
        val xml = xmp("<rdf:li>José Saramago</rdf:li>\n<rdf:li>Someone Else</rdf:li>")

        assertEquals("José Saramago", PdfMetadata.author(xmpPdf(xml)))
    }

    @Test
    fun unescapesXmlEntitiesInXmp() {
        val xml = xmp(
            "<rdf:li xml:lang=\"x-default\">A &amp; B &lt;&quot;C&apos;&gt; &amp;lt;</rdf:li>",
        )

        assertEquals("A & B <\"C'> &lt;", PdfMetadata.author(xmpPdf(xml)))
    }

    @Test
    fun theDocumentInformationBeatsXmp() {
        val xml = xmp("<rdf:li>From XMP</rdf:li>")

        assertEquals("From Info", PdfMetadata.author(xmpPdf(xml, "/Author (From Info)")))
        assertEquals("From XMP", PdfMetadata.author(xmpPdf(xml, "/Author ()")))
    }

    @Test
    fun theLastXmpCreatorBlockWins() {
        val xml = xmp("<rdf:li>Old</rdf:li>") + "\n" + xmp("<rdf:li>New</rdf:li>")

        assertEquals("New", PdfMetadata.author(xmpPdf(xml)))
    }

    @Test
    fun givesNothingWhenThereIsNoAuthor() {
        assertNull(authorOf(""))
        assertNull(PdfMetadata.author(xmpPdf(xmp(""))))
    }

    @Test
    fun givesNothingForAnEmptyMissingOrUnreadableFile() {
        assertNull(PdfMetadata.author(pdf("")))
        assertNull(PdfMetadata.author(File(folder.root, "missing.pdf")))
        assertNull(PdfMetadata.author(folder.newFolder()))
    }

    @Test
    fun givesNothingForADamagedEntry() {
        for (body in listOf("/Author", "/Author (Jane", "/Author (Jane\\", "/Author <4A61")) {
            assertNull(body, PdfMetadata.author(pdf(body)))
        }
    }

    @Test
    fun squeezesWhitespaceAndDropsControlCharacters() {
        assertEquals("Jane Austen", authorOf("/Author ( \t Jane \r\n\n  Austen\t )"))
        assertEquals("Jane", authorOf("/Author (Ja\u0001ne\u0000)"))
    }

    @Test
    fun cutsAVeryLongAuthorToEightyCharacters() {
        assertEquals("a".repeat(80), authorOf("/Author (${"a".repeat(500)})"))
    }

    @Test
    fun doesNotCutATwoCharSymbolInHalf() {
        // The 80th and 81st chars are the two halves of one emoji.
        val name = "a".repeat(79) + "\uD83D\uDE00"

        assertEquals("a".repeat(79), authorOf("/Author <FEFF${hex(name)}>"))
    }

    @Test
    fun authorOrThrowReadsWhatAuthorReads() {
        val named = pdf("<< /Author (Jane) >>")

        assertEquals("Jane", PdfMetadata.authorOrThrow(named))
        assertEquals("Jane", PdfMetadata.author(named))
        assertNull(PdfMetadata.authorOrThrow(pdf("%PDF-1.4\n%%EOF\n")))
        assertNull(PdfMetadata.authorOrThrow(pdf("")))
        assertNull(PdfMetadata.authorOrThrow(pdf("<< /Author (Jane) >> << /Encrypt 5 0 R >>")))
    }

    @Test
    fun authorOrThrowThrowsWhereAuthorGivesNothing() {
        for (file in listOf(File(folder.root, "missing.pdf"), folder.newFolder())) {
            assertThrows(IOException::class.java) { PdfMetadata.authorOrThrow(file) }
            assertNull(PdfMetadata.author(file))
        }
    }

    @Test
    fun usesAnXmpCreatorThatEndsWithinEightKilobytes() {
        val xml = xmp(" ".repeat(8_000) + "<rdf:li>Near Enough</rdf:li>")

        assertEquals("Near Enough", PdfMetadata.author(xmpPdf(xml)))
    }

    @Test
    fun doesNotUseAnXmpListItemFartherThanEightKilobytes() {
        val xml = xmp(" ".repeat(8_200) + "<rdf:li>Too Far</rdf:li>")

        assertNull(PdfMetadata.author(xmpPdf(xml)))
    }

    @Test(timeout = 10_000)
    fun thousandsOfCreatorTagsThatNeverCloseAreDealtWithQuickly() {
        // Nearly 1 MB, so all of it is searched. Looking to the end from every tag would take far longer.
        val file = pdf("%PDF-1.7\n" + "<dc:creator>".repeat(80_000) + "\n%%EOF\n")

        assertNull(PdfMetadata.author(file))
    }

    /** The author read from a small PDF whose information dictionary holds [info]. */
    private fun authorOf(info: String): String? = PdfMetadata.author(
        pdf("%PDF-1.4\n1 0 obj\n<< /Title (A book) $info >>\nendobj\n<< /Info 1 0 R >>\n%%EOF\n"),
    )

    /** A file holding one byte for each char of [text]. */
    private fun pdf(text: String): File = pdf(text.toByteArray(Charsets.ISO_8859_1))

    private fun pdf(bytes: ByteArray): File = folder.newFile().apply { writeBytes(bytes) }

    /** A PDF with UTF-16BE bytes written as they are between the parentheses. */
    private fun utf16Literal(author: String): File = pdf(
        "%PDF-1.4\n<< /Author (".toByteArray(Charsets.ISO_8859_1) +
            byteArrayOf(0xFE.toByte(), 0xFF.toByte()) +
            author.toByteArray(Charsets.UTF_16BE) +
            ") >>\n%%EOF\n".toByteArray(Charsets.ISO_8859_1),
    )

    private fun hex(text: String, charset: Charset = Charsets.UTF_16BE): String =
        text.toByteArray(charset).joinToString("") { "%02X".format(it) }

    private fun filler(kilobytes: Int): String = "x".repeat(kilobytes * 1024)

    private fun xmp(items: String): String =
        "<x:xmpmeta><rdf:RDF><rdf:Description>\n" +
            "<dc:creator>\n<rdf:Seq>\n$items\n</rdf:Seq>\n</dc:creator>\n" +
            "</rdf:Description></rdf:RDF></x:xmpmeta>"

    /** XMP is UTF-8, unlike the bytes of the other files here. */
    private fun xmpPdf(xml: String, info: String = ""): File =
        pdf("%PDF-1.7\n<< $info >>\n$xml\n%%EOF\n".toByteArray(Charsets.UTF_8))
}
