package com.folio.reader.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DocumentPathsTest {

    private val root = "/storage/emulated/0"

    // Spelled out on purpose: these are the strings Android sends.
    private val externalStorage = "com.android.externalstorage.documents"
    private val downloadsProvider = "com.android.providers.downloads.documents"
    private val mediaProvider = "com.android.providers.media.documents"

    private fun mediaId(authority: String?, documentId: String?): Long? =
        DocumentPaths.mediaStoreId(authority, documentId)

    private fun external(documentId: String?, primaryRoot: String = root): String? =
        DocumentPaths.pathFromDocumentId(externalStorage, documentId, primaryRoot)

    private fun downloads(documentId: String?): String? =
        DocumentPaths.pathFromDocumentId(downloadsProvider, documentId, root)

    private fun safe(displayName: String?): String = DocumentPaths.safePdfName(displayName)

    @Test
    fun primaryVolumeIsTheInternalStorage() {
        assertEquals("/storage/emulated/0/Download/a.pdf", external("primary:Download/a.pdf"))
    }

    @Test
    fun aTrailingSlashOnTheRootIsNotDoubled() {
        assertEquals(
            "/storage/emulated/0/Download/a.pdf",
            external("primary:Download/a.pdf", "/storage/emulated/0/"),
        )
    }

    @Test
    fun primaryIsRecognisedInCapitals() {
        assertEquals("/storage/emulated/0/Download/a.pdf", external("PRIMARY:Download/a.pdf"))
    }

    @Test
    fun anSdCardHasItsOwnStorageFolder() {
        assertEquals("/storage/1A2B-3C4D/Books/a.pdf", external("1A2B-3C4D:Books/a.pdf"))
    }

    @Test
    fun keepsNestedFoldersSpacesAndDotsInsideNames() {
        assertEquals(
            "/storage/emulated/0/My Books/Sci Fi/Vol..2 of 3.pdf",
            external("primary:My Books/Sci Fi/Vol..2 of 3.pdf"),
        )
    }

    @Test
    fun rejectsIdsThatAreNotAVolumeAndAPath() {
        assertNull(external("Download/a.pdf"))
        assertNull(external("primary"))
        assertNull(external("primary:"))
        assertNull(external("1A2B-3C4D:"))
        assertNull(external(":Download/a.pdf"))
    }

    @Test
    fun rejectsDotDotSegmentsInThePath() {
        assertNull(external("primary:.."))
        assertNull(external("primary:../a.pdf"))
        assertNull(external("primary:Download/../../a.pdf"))
        assertNull(external("1A2B-3C4D:Books/.."))
    }

    @Test
    fun aRawDownloadIdCarriesTheRealPath() {
        assertEquals(
            "/storage/emulated/0/Download/a.pdf",
            downloads("raw:/storage/emulated/0/Download/a.pdf"),
        )
    }

    @Test
    fun otherDownloadIdsGiveNoPath() {
        assertNull(downloads("msf:123"))
        assertNull(downloads("123"))
        assertNull(downloads("raw:Download/a.pdf"))
    }

    @Test
    fun anUnknownOrMissingAuthorityGivesNoPath() {
        assertNull(DocumentPaths.pathFromDocumentId(mediaProvider, "primary:Download/a.pdf", root))
        assertNull(DocumentPaths.pathFromDocumentId(null, "primary:Download/a.pdf", root))
    }

    @Test
    fun aMissingDocumentIdGivesNoPath() {
        assertNull(external(null))
        assertNull(external(""))
        assertNull(downloads(null))
        assertNull(downloads(""))
    }

    @Test
    fun keepsANormalName() {
        assertEquals("Dune.pdf", safe("Dune.pdf"))
        assertEquals("O Alquimista (2).pdf", safe("O Alquimista (2).pdf"))
    }

    @Test
    fun addsTheExtensionWhenItIsMissing() {
        assertEquals("Dune.pdf", safe("Dune"))
        assertEquals("notes.txt.pdf", safe("notes.txt"))
    }

    @Test
    fun keepsAnUpperCaseExtension() {
        assertEquals("Dune.PDF", safe("Dune.PDF"))
    }

    @Test
    fun stripsFolders() {
        assertEquals("c.pdf", safe("a/b/c.pdf"))
        assertEquals("c.pdf", safe("a\\b\\c.pdf"))
        assertEquals("c.pdf", safe("../../c.pdf"))
    }

    @Test
    fun replacesCharactersThatFileSystemsRefuse() {
        assertEquals("a_b_c_d_e_f_g_h.pdf", safe("a:b*c?d\"e<f>g|h.pdf"))
    }

    @Test
    fun replacesControlCharacters() {
        assertEquals("a_b_c_d_e.pdf", safe("a\u0000b\tc\nd\u001fe.pdf"))
    }

    @Test
    fun usesBookWhenNothingUsableIsLeft() {
        for (name in listOf(null, "", "   ", ".", "..", "...", "folder/")) {
            assertEquals("name: $name", "book.pdf", safe(name))
        }
    }

    @Test
    fun dropsLeadingDotsSoTheBookIsNotHidden() {
        assertEquals("hidden.pdf", safe(".hidden.pdf"))
        assertEquals("hidden.pdf", safe("...hidden"))
    }

    @Test
    fun cutsAVeryLongNameAndKeepsTheExtension() {
        val cut = "a".repeat(76) + ".pdf"

        assertEquals(cut, safe("a".repeat(300) + ".pdf"))
        assertEquals(cut, safe("a".repeat(300)))
        assertEquals(cut, safe("a".repeat(77) + ".PDF"))
    }

    @Test
    fun aNameOfEightyCharactersIsKeptWhole() {
        val name = "a".repeat(76) + ".PDF"

        assertEquals(name, safe(name))
    }

    @Test
    fun cuttingALongNameLeavesNoSpaceBeforeTheExtension() {
        val start = "a".repeat(75)

        assertEquals("$start.pdf", safe(start + " " + "b".repeat(30) + ".pdf"))
    }

    @Test
    fun aVolumeWithOddCharactersGivesNoPath() {
        assertNull(external("..:data/x.pdf"))
        assertNull(external("a/..:x.pdf"))
        assertNull(external("my volume:x.pdf"))
    }

    @Test
    fun aRawDownloadPathWithADotDotSegmentGivesNoPath() {
        assertNull(downloads("raw:/storage/emulated/0/../x.pdf"))
        assertNull(downloads("raw:/storage/emulated/0/Download/.."))
    }

    @Test
    fun aRawDownloadPathMayHaveDotsInsideNames() {
        assertEquals(
            "/storage/emulated/0/Vol..2.pdf",
            downloads("raw:/storage/emulated/0/Vol..2.pdf"),
        )
    }

    @Test
    fun anMsfDownloadIdNamesAMediaRow() {
        assertEquals(123L, mediaId(downloadsProvider, "msf:123"))
    }

    @Test
    fun otherDownloadIdsNameNoMediaRow() {
        assertNull(mediaId(downloadsProvider, "raw:/x"))
        assertNull(mediaId(downloadsProvider, "123"))
        assertNull(mediaId(downloadsProvider, "document:45"))
    }

    @Test
    fun aMediaIdNamesItsRow() {
        assertEquals(45L, mediaId(mediaProvider, "document:45"))
        assertEquals(7L, mediaId(mediaProvider, "image:7"))
    }

    @Test
    fun anUnknownAuthorityOrAMalformedIdNamesNoMediaRow() {
        assertNull(mediaId("com.example.documents", "msf:123"))
        assertNull(mediaId(externalStorage, "primary:123"))
        assertNull(mediaId(null, "msf:123"))
        assertNull(mediaId(mediaProvider, null))
        assertNull(mediaId(mediaProvider, "45"))
        assertNull(mediaId(mediaProvider, ":45"))
        assertNull(mediaId(mediaProvider, "document:"))
        assertNull(mediaId(mediaProvider, "document:abc"))
    }
}
