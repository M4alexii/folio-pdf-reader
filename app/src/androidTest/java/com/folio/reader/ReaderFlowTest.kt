package com.folio.reader

import android.app.Activity
import android.app.Instrumentation
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.util.Log
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeTimeoutException
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.isOn
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.printToString
import androidx.compose.ui.test.swipeLeft
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.folio.reader.data.BookStore
import com.folio.reader.data.DocumentPaths
import com.folio.reader.data.ImportResult
import com.folio.reader.data.ManualImport
import com.folio.reader.data.PdfScanner
import com.folio.reader.data.SharedPrefsStore
import com.folio.reader.data.StorageAccess
import java.io.File
import java.io.FileOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.FixMethodOrder
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters

/**
 * Reads real PDFs on an emulator, the way a person would.
 *
 * CI runs the tests one at a time, in order, each in its own process with the app stopped before it.
 * - [step0_welcomeScreen] has to run before CI gives the app access to the phone's files.
 * - [step1_readBookmarkAndDarkMode] and [step2_resumesAfterRestart] are one story told in two
 *   processes, and so are [step3_collectionsAndManualBook] and [step4_collectionsAfterRestart]:
 *   what the second one finds has survived a real restart.
 * - The others only need the file access that CI and step 1 grant, and bring their own books.
 */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class ReaderFlowTest {

    @get:Rule
    val compose = createEmptyComposeRule()

    private val instrumentation: Instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context: Context = instrumentation.targetContext

    /** What the app remembers, read from the same place as the app itself. */
    private val preferences = context.getSharedPreferences(MainActivity.PREFS_NAME, Context.MODE_PRIVATE)
    private val store = BookStore(SharedPrefsStore(preferences))

    @Suppress("DEPRECATION")
    private val downloads = File(Environment.getExternalStorageDirectory(), "Download")
    private val bookFile = File(downloads, "$BOOK_TITLE.pdf")
    private val screenshots = File(downloads, "folio-e2e")

    /** Where pictures go while the app cannot write to Download. Step 1 moves them over. */
    private val earlyScreenshots = File(context.getExternalFilesDir(null), "folio-e2e")

    /** The scan finds the first of these. The second is in a hidden folder, which the scan skips. */
    private val shelfFile = File(downloads, "$SHELF_TITLE.pdf")
    private val hiddenFolder = File(downloads, ".folio-e2e-hidden")
    private val manualFile = File(hiddenFolder, "$MANUAL_TITLE.pdf")

    /** Only the second of these names its author. */
    private val alphaFile = File(downloads, "$ALPHA_TITLE.pdf")
    private val betaFile = File(downloads, "$BETA_TITLE.pdf")

    /** Where the phone's media library puts [MEDIA_NAME]. */
    private val mediaFile = File(downloads, MEDIA_NAME)
    private val brokenFile = File(downloads, "$BROKEN_TITLE.pdf")

    /** Files this test put in the phone's media library, to be taken out again. */
    private val mediaRows = ArrayList<Uri>()

    @Test
    fun step0_welcomeScreen() {
        step("0.1 the app has no access to files yet") {
            assertFalse(
                "the app already has all-files access: CI has to run step 0 before granting it",
                StorageAccess.hasAccess(context),
            )
        }

        val scenario = step("0.2 launch the app") { ActivityScenario.launch(MainActivity::class.java) }
        scenario.use {
            step("0.2 the welcome screen asks for access") {
                waitForNode(WELCOME)
                compose.onNode(hasText("Folio needs permission to access your files.")).assertExists()
                // Not clicked: it opens Android's settings, where this test cannot follow.
                compose.onNode(hasText("Grant All Files Access") and IS_BUTTON).assertExists()
                saveScreenshot("0-welcome")
            }
            step("0.3 the library opens once access is given") {
                allowAllFiles()
                // As when Android's settings cover the app and the reader then comes back to it.
                scenario.moveToState(Lifecycle.State.STARTED)
                scenario.moveToState(Lifecycle.State.RESUMED)
                waitForNode(SEARCH_BOX)
                waitForNoNode(WELCOME)
            }
        }
    }

    @Test
    fun step1_readBookmarkAndDarkMode() {
        step("1.1 allow access to all files") {
            allowAllFiles()
            // The first time an app goes full screen, Android dims the screen to explain how to
            // leave. That would spoil the colour checks, so tell it this was already explained.
            shell("settings put secure immersive_mode_confirmations confirmed")
        }
        moveEarlyScreenshots()
        step("1.2 forget saved pages and settings") {
            assertTrue("the app's preferences could not be cleared", preferences.edit().clear().commit())
        }
        step("1.3 create the test PDF") { createBook() }

        val scenario = step("1.4 launch the app") { ActivityScenario.launch(MainActivity::class.java) }
        scenario.use {
            step("1.4 find the book in the library") {
                waitForNode(hasText(BOOK_TITLE), SCAN_TIMEOUT)
                saveScreenshot("1-library")
                press(hasText(BOOK_TITLE))
            }
            step("1.5 the book opens on page 1") { waitForPage(1) }
            step("1.6 swipe to page 2") {
                compose.onNode(PAGER).performTouchInput {
                    swipeLeft(startX = width * 0.8f, endX = width * 0.2f)
                }
                waitForPage(2)
            }
            step("1.7 tap the page to bring the menu back") { showBars() }
            step("1.8 bookmark page 2") {
                press(ADD_BOOKMARK)
                waitForNode(REMOVE_BOOKMARK)
            }
            step("1.9 the page is dark ink on warm paper in light mode") {
                waitForPageColours(night = false)
                saveScreenshot("2-page2-light")
            }
            step("1.10 dark mode turns the page to light ink on dark paper") {
                press(DARK_MODE)
                waitForNode(LIGHT_MODE)
                waitForPageColours(night = true)
                saveScreenshot("3-dark")
            }
            step("1.11 light mode brings the original colours back") {
                press(LIGHT_MODE)
                waitForNode(DARK_MODE)
                waitForPageColours(night = false)
                saveScreenshot("4-light-again")
            }
            step("1.12 taps near the edges turn the page") {
                tapPage(across = 0.9f)
                waitForPage(3)
                waitForSavedPage(3)
                tapPage(across = 0.1f)
                waitForPage(2)
                waitForSavedPage(2)
                showBars()
            }
            step("1.13 the slider goes to page 5") {
                slideTo(5)
                waitForSavedPage(5)
                press(ADD_BOOKMARK)
                waitForNode(REMOVE_BOOKMARK)
            }
            step("1.14 the bookmark list goes to page 2") {
                press(BOOKMARKS)
                waitForNode(hasText("Page 5"))
                press(hasText("Page 2"))
                waitForNoNode(hasText("Page 5"))
                waitForPage(2)
            }
            step("1.15 the bookmark list removes the bookmark on page 5") {
                press(BOOKMARKS)
                press(hasContentDescription("Delete bookmark on page 5"))
                waitForNoNode(hasText("Page 5"))
                compose.onNode(hasText("Page 2")).assertExists()
                press(CLOSE)
                waitForNoNode(CLOSE)
            }
            step("1.16 the ribbon removes the bookmark on page 2") {
                press(REMOVE_BOOKMARK)
                waitForNode(ADD_BOOKMARK)
                assertEquals("bookmarks left", emptyList<Int>(), store.record(bookFile.absolutePath).bookmarks)
            }
            step("1.17 leave the book on page 4, bookmarked, in dark mode") {
                slideTo(3)
                tapPage(across = 0.9f)
                waitForPage(4)
                waitForSavedPage(4)
                showBars()
                press(ADD_BOOKMARK)
                waitForNode(REMOVE_BOOKMARK)
                press(DARK_MODE)
                waitForNode(LIGHT_MODE)
            }
        }
    }

    @Test
    fun step2_resumesAfterRestart() {
        try {
            step("2.0 the PDF from step 1 is still there") {
                assertTrue("$bookFile is missing: step 1 has to run first", bookFile.isFile)
            }

            val scenario = step("2.1 launch the app again") { ActivityScenario.launch(MainActivity::class.java) }
            scenario.use {
                step("2.1 the library shows the saved progress, in dark mode") {
                    waitForNode(hasText(BOOK_TITLE), SCAN_TIMEOUT)
                    waitForNode(hasText("Page 4 of 5", substring = true))
                    waitForNode(LIGHT_MODE)
                    saveScreenshot("5-library-after-restart")
                }
                step("2.2 the book opens straight on page 4") {
                    press(hasText(BOOK_TITLE))
                    // Checked the moment the indicator appears: it must never start on another page.
                    waitForNode(PAGE_INDICATOR)
                    compose.onNode(PAGE_INDICATOR).assertTextContains("Page 4 of 5", substring = true)
                }
                step("2.3 the page is still in night colours") { waitForPageColours(night = true) }
                step("2.4 page 4 is still bookmarked, and only page 4") {
                    waitForNode(REMOVE_BOOKMARK)
                    press(BOOKMARKS)
                    waitForNode(hasText("Page 4"))
                    assertFalse("the bookmark removed from page 2 is back", exists(hasText("Page 2")))
                    assertFalse("the bookmark removed from page 5 is back", exists(hasText("Page 5")))
                    saveScreenshot("6-bookmarks")
                    press(CLOSE)
                    waitForNoNode(CLOSE)
                }
                step("2.5 back to light mode") {
                    press(LIGHT_MODE)
                    waitForNode(DARK_MODE)
                    waitForPageColours(night = false)
                }
            }
        } finally {
            // The later steps start in light mode even if this one stopped halfway.
            store.setDarkMode(false)
            finishSaving()
            delete(bookFile)
        }
    }

    /** Leaves its books and its collection behind on purpose: step 4 looks for them after a restart. */
    @Test
    fun step3_collectionsAndManualBook() {
        step("3.1 create one book to be found and one to be added by hand") {
            requireAccess()
            removeShelf()
            createBook(shelfFile, pageCount = 2)
            createBook(manualFile, pageCount = 2)
        }
        step("3.2 add the hidden book by hand") {
            // Otherwise the library would show it anyway, and adding it would prove nothing.
            val scanned = PdfScanner.scan(StorageAccess.roots(context)).map { it.absolutePath }
            assertTrue("the scan found $manualFile, which is in a hidden folder", manualFile.absolutePath !in scanned)
            // Step 6 covers what Android's file picker hands over, and step 7 the button itself.
            val result = ManualImport.import(context, Uri.fromFile(manualFile))
            assertEquals("the file added by hand", ImportResult.Added(manualFile), result)
            store.addManualBook(manualFile.absolutePath)
        }

        val scenario = step("3.3 launch the app") { ActivityScenario.launch(MainActivity::class.java) }
        scenario.use {
            step("3.3 the library shows both books") {
                waitForBooks(shown = listOf(SHELF_TITLE, MANUAL_TITLE))
                saveScreenshot("7-library-two-books")
            }
            step("3.4 create a collection") {
                press(hasText("+ New collection"))
                enterCollectionName(COLLECTION, confirm = "Create")
                waitForNode(chip(COLLECTION))
            }
            step("3.5 put the hand-added book in the collection") {
                // While the menu is open the name is there twice: on the chip and on this row.
                val row = hasText(COLLECTION) and isToggleable()
                openMenuOf(MANUAL_TITLE)
                press(row)
                waitForNode(row and isOn())
                press(DONE)
                waitForNoNode(DONE)
            }
            step("3.6 a book the scan found cannot be removed from the library") {
                openMenuOf(SHELF_TITLE)
                assertFalse("its menu offers to remove it", exists(REMOVE_FROM_LIBRARY))
                press(DONE)
                waitForNoNode(DONE)
            }
            step("3.7 the collection shows only its own book") {
                press(chip(COLLECTION))
                waitForNode(chip(COLLECTION) and isSelected())
                waitForBooks(shown = listOf(MANUAL_TITLE), hidden = listOf(SHELF_TITLE))
                saveScreenshot("8-collection-fantasy")
            }
            step("3.8 All shows both books again") {
                press(chip("All"))
                waitForBooks(shown = listOf(SHELF_TITLE, MANUAL_TITLE))
            }
        }
    }

    @Test
    fun step4_collectionsAfterRestart() {
        val both = listOf(SHELF_TITLE, MANUAL_TITLE)
        try {
            step("4.0 the books from step 3 are still there") {
                assertTrue("$shelfFile is missing: step 3 has to run first", shelfFile.isFile)
                assertTrue("$manualFile is missing: step 3 has to run first", manualFile.isFile)
            }

            val scenario = step("4.1 launch the app again") { ActivityScenario.launch(MainActivity::class.java) }
            scenario.use {
                step("4.1 the hand-added book and its collection survived the restart") {
                    // See both books first, so that one of them going away means something.
                    waitForBooks(shown = both)
                    press(chip(COLLECTION))
                    waitForBooks(shown = listOf(MANUAL_TITLE), hidden = listOf(SHELF_TITLE))
                    saveScreenshot("9-collection-after-restart")
                }
                step("4.2 rename the collection") {
                    press(EDIT_COLLECTION)
                    press(hasText("Rename"))
                    enterCollectionName(RENAMED_COLLECTION, confirm = "Rename")
                    waitForNode(chip(RENAMED_COLLECTION) and isSelected())
                    waitForNoNode(chip(COLLECTION))
                    waitForBooks(shown = listOf(MANUAL_TITLE), hidden = listOf(SHELF_TITLE))
                }
                step("4.3 delete the collection and keep its books") {
                    press(EDIT_COLLECTION)
                    press(hasText("Delete"))
                    waitForNoNode(chip(RENAMED_COLLECTION))
                    waitForNode(chip("All") and isSelected())
                    waitForBooks(shown = both)
                    settle()
                    assertTrue("$shelfFile was deleted with the collection", shelfFile.isFile)
                    assertTrue("$manualFile was deleted with the collection", manualFile.isFile)
                }
                step("4.4 create a collection from a book's own menu") {
                    openMenuOf(MANUAL_TITLE)
                    press(hasText("New collection…"))
                    enterCollectionName(COLLECTION, confirm = "Create")
                    waitForNode(chip(COLLECTION))
                    assertEquals("books in $COLLECTION", setOf(manualFile.absolutePath), store.booksIn(COLLECTION))
                }
                step("4.5 removing a hand-added book leaves the reader's own file alone") {
                    openMenuOf(MANUAL_TITLE)
                    press(REMOVE_FROM_LIBRARY)
                    waitForBooks(shown = listOf(SHELF_TITLE), hidden = listOf(MANUAL_TITLE))
                    // Folio deletes in the background, so give a wrong delete the time to happen.
                    settle()
                    assertTrue("$manualFile was deleted from the phone", manualFile.isFile)
                    assertFalse("it is still listed", manualFile.absolutePath in store.manualBooks())
                    assertEquals("books in $COLLECTION", emptySet<String>(), store.booksIn(COLLECTION))
                }
            }
        } finally {
            removeShelf()
        }
    }

    @Test
    fun step5_searchAndAuthors() {
        val both = listOf(ALPHA_TITLE, BETA_TITLE)
        try {
            val expected = step("5.1 create one book without an author and one with") {
                requireAccess()
                delete(alphaFile, betaFile)
                val before = booksOnPhone()
                createBook(alphaFile, pageCount = 2)
                createBook(betaFile, pageCount = 2)
                // Android's PDF writer cannot name an author, so it is added at the end of the file. The
                // PDF may not open after that, which is fine: only its card in the library matters here.
                betaFile.appendText("\n9 0 obj\n<< /Author ($AUTHOR) >>\nendobj\n")
                before + 2
            }

            val scenario = step("5.2 launch the app") { ActivityScenario.launch(MainActivity::class.java) }
            scenario.use {
                step("5.2 the library shows both books, an author and the number of books") {
                    waitForBooks(shown = both)
                    waitForNode(hasText(BETA_TITLE) and hasText(AUTHOR))
                    // The exact text, because "12 books found" also contains "2 books found".
                    waitForNode(LIBRARY_FOOTER and hasText("$expected books found • Last rescan: just now"))
                    saveScreenshot("10-library-authors")
                }
                step("5.3 search by title") {
                    compose.onNode(SEARCH_BOX).performTextInput("beta")
                    waitForBooks(shown = listOf(BETA_TITLE), hidden = listOf(ALPHA_TITLE))
                    saveScreenshot("11-search")
                    clearSearch()
                    waitForBooks(shown = both)
                }
                step("5.4 search by author, in capitals") {
                    compose.onNode(SEARCH_BOX).performTextInput("JANE")
                    waitForBooks(shown = listOf(BETA_TITLE), hidden = listOf(ALPHA_TITLE))
                    clearSearch()
                    waitForBooks(shown = both)
                }
                step("5.5 search for something no book has") {
                    compose.onNode(SEARCH_BOX).performTextInput("zzz")
                    waitForNode(hasText("No books match \"zzz\"."))
                    waitForBooks(shown = emptyList(), hidden = both)
                    clearSearch()
                    waitForBooks(shown = both)
                }
            }
        } finally {
            delete(alphaFile, betaFile)
        }
    }

    /** What the app does with each kind of address Android's file picker hands over. No screen needed. */
    @Test
    fun step6_importPaths() {
        try {
            step("6.1 start without files from an earlier run") {
                requireAccess()
                removeImports()
            }
            val row = step("6.2 a PDF whose address gives no path") {
                val uri = addToDownloads(MEDIA_NAME, "application/pdf", pdfBytes())
                assertTrue("the media library did not put $MEDIA_NAME at $mediaFile", mediaFile.isFile)
                val first = importPdf(uri, original = mediaFile)
                if (first != mediaFile) {
                    // Copied into the app. A second copy must never overwrite the first.
                    val second = importPdf(uri, original = mediaFile)
                    assertEquals("the second copy", "${first.nameWithoutExtension} (2).pdf", second.name)
                    assertEquals("pages in the first copy", 2, pagesIn(first))
                }
                uri
            }
            step("6.3 a file that only looks like a PDF") {
                val before = importedNames()
                val uri = addToDownloads(FAKE_NAME, "application/pdf", NOT_A_PDF)
                val result = ManualImport.import(context, uri)
                assertEquals("a text file", ImportResult.Failed(ImportResult.Reason.NOT_A_PDF), result)
                assertEquals("files in the app's own folder", before, importedNames())
            }
            step("6.4 the picker's own addresses for a file on the phone") {
                // Used where it is, not copied: with a copy the book would show up twice. Every app can
                // see these three providers, so Folio knows their addresses without being granted them.
                val id = ContentUris.parseId(row)
                val addresses = listOf(
                    DocumentPaths.EXTERNAL_STORAGE_AUTHORITY to "primary:Download/$MEDIA_NAME",
                    DocumentPaths.DOWNLOADS_AUTHORITY to "msf:$id",
                    DocumentPaths.MEDIA_AUTHORITY to "document:$id",
                )
                for ((authority, document) in addresses) {
                    val result = ManualImport.import(context, DocumentsContract.buildDocumentUri(authority, document))
                    assertEquals("$document from $authority", ImportResult.Added(mediaFile), result)
                }
            }
        } finally {
            removeImports()
        }
    }

    /** The + button, with a stand-in for Android's file picker, which a test cannot drive. */
    @Test
    fun step7_addButton() {
        val picker = PickerStub()
        instrumentation.addMonitor(picker)
        try {
            step("7.1 start without files from an earlier run") {
                requireAccess()
                removeImports()
            }

            val scenario = step("7.2 launch the app") { ActivityScenario.launch(MainActivity::class.java) }
            scenario.use {
                step("7.2 the picked book opens") {
                    // Without the .pdf ending the scan cannot find it, so only the button can list it.
                    picker.answer = addToDownloads(PICKED_TITLE, "application/octet-stream", pdfBytes())
                    press(ADD_PDF)
                    waitForNode(pageIndicatorShowing("Page 1 of 2"))
                }
                val copy = File(ManualImport.importedFolder(context), "$PICKED_TITLE.pdf")
                step("7.3 the picked book is in the library") {
                    press(BACK)
                    waitForBooks(shown = listOf(PICKED_TITLE))
                    assertTrue("$copy does not exist", copy.isFile)
                    assertTrue("$copy is not listed as added by hand", copy.absolutePath in store.manualBooks())
                    saveScreenshot("12-added-by-hand")
                }
                step("7.4 removing it also deletes the app's own copy") {
                    openMenuOf(PICKED_TITLE)
                    press(REMOVE_FROM_LIBRARY)
                    waitForNoNode(hasText(PICKED_TITLE))
                    waitFor(NODE_TIMEOUT, { "$copy was not deleted" }) { !copy.exists() }
                    assertFalse("it is still listed", copy.absolutePath in store.manualBooks())
                    assertFalse("its page is still remembered", store.record(copy.absolutePath).started)
                }
                step("7.5 a file that is not a PDF is refused, with the reason") {
                    val before = importedNames()
                    picker.answer = addToDownloads(FAKE_NAME, "application/pdf", NOT_A_PDF)
                    press(ADD_PDF)
                    waitForNode(NOT_A_PDF_NOTICE)
                    saveScreenshot("13-not-a-pdf")
                    press(hasText("OK"))
                    waitForNoNode(NOT_A_PDF_NOTICE)
                    waitForNode(SEARCH_BOX)
                    assertEquals("files in the app's own folder", before, importedNames())
                }
            }
        } finally {
            instrumentation.removeMonitor(picker)
            removeImports()
        }
    }

    @Test
    fun step8_brokenBook() {
        try {
            step("8.1 create a file that only looks like a PDF") {
                requireAccess()
                brokenFile.writeBytes(NOT_A_PDF)
            }

            val scenario = step("8.2 launch the app") { ActivityScenario.launch(MainActivity::class.java) }
            scenario.use {
                step("8.2 opening it says what is wrong") {
                    waitForNode(hasText(BROKEN_TITLE), SCAN_TIMEOUT)
                    press(hasText(BROKEN_TITLE))
                    waitForNode(hasText("Folio can't open this PDF.", substring = true))
                    saveScreenshot("14-broken-book")
                }
                step("8.3 back to the library") {
                    press(hasText("Back to library"))
                    waitForNode(SEARCH_BOX)
                    waitForBooks(shown = listOf(BROKEN_TITLE))
                }
            }
        } finally {
            delete(brokenFile)
        }
    }

    // ---- Steps ----

    /** Runs one step. If it fails, the error says which step it was and what was on the screen. */
    private inline fun <T> step(name: String, block: () -> T): T {
        Log.i(TAG, "Step $name")
        try {
            return block()
        } catch (e: Throwable) {
            Log.e(TAG, "Step $name failed", e)
            writeScreenshot("failed-" + name.substringBefore(' '))
            throw AssertionError("FAILED AT STEP $name: ${e.message}\nOn screen:\n${describeScreen()}", e)
        }
    }

    private fun allowAllFiles() {
        val answer = shell("appops set --uid ${context.packageName} MANAGE_EXTERNAL_STORAGE allow")
        assertTrue("no all-files access; appops answered '$answer'", StorageAccess.hasAccess(context))
    }

    private fun requireAccess() {
        assertTrue("no all-files access: CI or step 1 has to grant it first", StorageAccess.hasAccess(context))
    }

    /** Waits for something that can be pressed, and presses it. */
    private fun press(matcher: SemanticsMatcher) {
        waitForNode(matcher)
        compose.onNode(matcher).performClick()
    }

    // ---- Steps in the reader ----

    /** Taps halfway down the page, this far from its left edge as a share of the width. */
    private fun tapPage(across: Float) {
        compose.onNode(PAGER).performTouchInput { click(Offset(width * across, centerY)) }
    }

    /** Turning a page puts the menu away. Waits until it is gone, then taps the middle to get it back. */
    private fun showBars() {
        waitForNoNode(BACK)
        compose.waitForIdle()
        tapPage(across = 0.5f)
        waitForNode(BACK)
        compose.waitForIdle()
    }

    /** Moves the slider the way a screen reader does. Its value is the page counted from 0. */
    private fun slideTo(page: Int) {
        compose.onNode(hasContentDescription("Page slider"))
            .performSemanticsAction(SemanticsActions.SetProgress) { setProgress -> setProgress((page - 1).toFloat()) }
        waitForPage(page)
    }

    private fun waitForPage(page: Int) = waitForNode(pageIndicatorShowing("Page $page of $PAGE_COUNT"))

    private fun pageIndicatorShowing(text: String): SemanticsMatcher =
        PAGE_INDICATOR and hasText(text, substring = true)

    /** The page the app will open the test book on next time. */
    private fun waitForSavedPage(page: Int) {
        val path = bookFile.absolutePath
        waitFor(NODE_TIMEOUT, { "the saved page is ${store.record(path).lastPage + 1}, not $page" }) {
            store.record(path).lastPage == page - 1
        }
    }

    // ---- Steps in the library ----

    private fun openMenuOf(title: String) {
        press(hasContentDescription("Options for $title"))
        waitForNode(DONE)
    }

    private fun chip(name: String): SemanticsMatcher = hasText(name) and isSelectable()

    /** Fills in the collection name dialog, whatever it held before, and confirms it. */
    private fun enterCollectionName(name: String, confirm: String) {
        waitForNode(COLLECTION_NAME_FIELD)
        compose.onNode(COLLECTION_NAME_FIELD).performTextReplacement(name)
        press(hasText(confirm) and isEnabled())
        waitForNoNode(COLLECTION_NAME_FIELD)
    }

    /** Empties the search box with its own button, which goes away once the box is empty. */
    private fun clearSearch() {
        val clear = hasContentDescription("Clear search")
        press(clear)
        waitForNoNode(clear)
    }

    /** Every book the library should list now: what the scan finds, and hand-added books it does not. */
    private fun booksOnPhone(): Int {
        val found = PdfScanner.scan(StorageAccess.roots(context)).map { it.absolutePath }
        val added = store.manualBooks().filter { File(it).isFile }
        return (found + added).toSet().size
    }

    // ---- Files ----

    /** Each page has a black box above the middle and nothing but paper in the middle. */
    private fun createBook(file: File = bookFile, pageCount: Int = PAGE_COUNT) {
        file.parentFile?.mkdirs()
        val black = Paint().apply {
            color = Color.BLACK
            textSize = 18f
        }
        val document = PdfDocument()
        try {
            for (number in 1..pageCount) {
                val info = PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, number).create()
                val page = document.startPage(info)
                // Kept left of the centre line, so only the box can satisfy the colour checks.
                page.canvas.drawText("Folio test book - page $number", 40f, 60f, black)
                page.canvas.drawRect(
                    PAGE_WIDTH * 0.4f,
                    PAGE_HEIGHT * 0.2f,
                    PAGE_WIDTH * 0.6f,
                    PAGE_HEIGHT * 0.4f,
                    black,
                )
                document.finishPage(page)
            }
            FileOutputStream(file).use { document.writeTo(it) }
        } finally {
            document.close()
        }
        assertTrue("$file was not written", file.length() > 0L)
    }

    /** A two-page book that is not on the phone's storage yet. */
    private fun pdfBytes(): ByteArray {
        val file = File(context.cacheDir, "folio-e2e-source.pdf")
        createBook(file, pageCount = 2)
        val bytes = file.readBytes()
        delete(file)
        return bytes
    }

    private fun pagesIn(file: File): Int =
        ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { descriptor ->
            PdfRenderer(descriptor).use { it.pageCount }
        }

    /** Puts a file in the phone's Download folder through its media library, and returns its address. */
    private fun addToDownloads(name: String, type: String, content: ByteArray): Uri {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, type)
        }
        val row = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            ?: throw AssertionError("the media library did not accept $name")
        mediaRows.add(row)
        val output = resolver.openOutputStream(row) ?: throw AssertionError("$row cannot be written")
        output.use { it.write(content) }
        return row
    }

    /** Imports a two-page PDF and checks what must hold wherever the app decides to keep it. */
    private fun importPdf(uri: Uri, original: File): File {
        val result = ManualImport.import(context, uri)
        val file = (result as? ImportResult.Added)?.file ?: throw AssertionError("$uri was not added: $result")
        Log.i(TAG, "$uri became $file")
        val copied = file.parentFile == ManualImport.importedFolder(context)
        assertTrue("$uri became $file, neither $original nor a copy in the app", copied || file == original)
        assertEquals("pages in $file", 2, pagesIn(file))
        return file
    }

    private fun importedFiles(): List<File> =
        ManualImport.importedFolder(context).listFiles().orEmpty().toList()

    private fun importedNames(): Set<String> = importedFiles().map { it.name }.toSet()

    /** Takes away everything steps 3 and 4 add: before them, in case an earlier run failed, and after. */
    private fun removeShelf() {
        store.removeManualBook(manualFile.absolutePath)
        store.deleteCollection(COLLECTION)
        store.deleteCollection(RENAMED_COLLECTION)
        finishSaving()
        delete(shelfFile, manualFile, hiddenFolder)
    }

    /** Takes away everything steps 6 and 7 add, from the phone and from the app. */
    private fun removeImports() {
        for (row in mediaRows) {
            try {
                context.contentResolver.delete(row, null, null)
            } catch (e: Exception) {
                Log.w(TAG, "Could not delete $row", e)
            }
        }
        mediaRows.clear()
        delete(mediaFile, File(downloads, FAKE_NAME), File(downloads, PICKED_TITLE))
        for (copy in importedFiles().filter { it.name.startsWith("folio-e2e") }) {
            store.removeManualBook(copy.absolutePath)
            store.forget(copy.absolutePath)
            delete(copy)
        }
        finishSaving()
    }

    /** The store saves in the background. Waits for that, because the process ends right after a test. */
    private fun finishSaving() {
        preferences.edit().commit()
    }

    private fun delete(vararg files: File) {
        for (file in files) {
            if (file.exists() && !file.delete()) Log.w(TAG, "Could not delete $file")
        }
    }

    // ---- Waiting ----

    private fun exists(matcher: SemanticsMatcher): Boolean =
        compose.onAllNodes(matcher).fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty()

    /** Lets the app run until [condition] holds. If it never does, [problem] says what was wrong. */
    private fun waitFor(timeoutMillis: Long, problem: () -> String, condition: () -> Boolean) {
        try {
            compose.waitUntil(timeoutMillis, condition)
        } catch (e: ComposeTimeoutException) {
            throw AssertionError("${problem()} (after $timeoutMillis ms)", e)
        }
    }

    private fun waitForNode(matcher: SemanticsMatcher, timeoutMillis: Long = NODE_TIMEOUT) =
        waitFor(timeoutMillis, { "nothing matched (${matcher.description})" }) { exists(matcher) }

    private fun waitForNoNode(matcher: SemanticsMatcher) =
        waitFor(NODE_TIMEOUT, { "(${matcher.description}) was still there" }) { !exists(matcher) }

    /** Waits until the library shows every book in [shown] and none of the books in [hidden]. */
    private fun waitForBooks(shown: List<String>, hidden: List<String> = emptyList()) {
        val problem = {
            val present = (shown + hidden).filter { exists(hasText(it)) }
            "expected books $shown and not $hidden, but the library shows $present"
        }
        waitFor(SCAN_TIMEOUT, problem) {
            shown.all { exists(hasText(it)) } && hidden.none { exists(hasText(it)) }
        }
    }

    /** Gives background work and the display a second to catch up, while the app keeps running. */
    private fun settle() {
        val ready = SystemClock.uptimeMillis() + SETTLE_MILLIS
        waitFor(NODE_TIMEOUT, { "the app did not keep running" }) { SystemClock.uptimeMillis() >= ready }
    }

    /**
     * Looks at the real pixels down the centre of the screen. The middle of the screen is blank
     * paper and the box is somewhere above it, so by day that is warm, bright paper with something
     * dark above it, and at night it is dark paper with something bright above it.
     */
    private fun waitForPageColours(night: Boolean) {
        val wanted = if (night) "dark paper with a bright box" else "warm, bright paper with a dark box"
        var seen: CentreLine? = null
        waitFor(COLOUR_TIMEOUT, { "expected $wanted, but the last look was ${seen ?: "no screenshot"}" }) {
            compose.waitForIdle()
            val line = readCentreLine()
            seen = line
            when {
                line == null -> false
                night -> line.paper <= DARK && line.brightestAbove >= BRIGHT
                // The paper is #F7F2E6. Plain white has too much red and blue to pass.
                else -> line.paperRed in 240..252 && line.paperBlue in 220..238 && line.darkestAbove <= DARK
            }
        }
    }

    // ---- Screen ----

    /** Brightness and colour from 0 (black) to 255 (white). */
    private data class CentreLine(
        val paper: Int,
        val paperRed: Int,
        val paperBlue: Int,
        val darkestAbove: Int,
        val brightestAbove: Int,
    )

    private fun readCentreLine(): CentreLine? {
        val screen = takeScreenshot() ?: return null
        val x = screen.width / 2
        val top = screen.height * 15 / 100
        val bottom = screen.height * 45 / 100
        var darkest = 255
        var brightest = 0
        for (y in top..bottom) {
            val value = brightness(screen.getPixel(x, y))
            darkest = minOf(darkest, value)
            brightest = maxOf(brightest, value)
        }
        val centre = screen.getPixel(x, screen.height / 2)
        screen.recycle()
        return CentreLine(brightness(centre), Color.red(centre), Color.blue(centre), darkest, brightest)
    }

    private fun brightness(pixel: Int): Int =
        (Color.red(pixel) + Color.green(pixel) + Color.blue(pixel)) / 3

    /** The whole screen in a form whose pixels can be read, or null if Android gave no picture. */
    private fun takeScreenshot(): Bitmap? {
        val shot: Bitmap = instrumentation.uiAutomation.takeScreenshot() ?: return null
        val readable: Bitmap? = shot.copy(Bitmap.Config.ARGB_8888, false)
        shot.recycle()
        return readable
    }

    private fun saveScreenshot(name: String) {
        settle()
        writeScreenshot(name)
    }

    /** Pictures are only for people to look at, so a failed save is logged and nothing more. */
    private fun writeScreenshot(name: String) {
        try {
            val screen = takeScreenshot()
            if (screen == null) {
                Log.w(TAG, "No screenshot for $name")
                return
            }
            val folder = if (StorageAccess.hasAccess(context)) screenshots else earlyScreenshots
            folder.mkdirs()
            FileOutputStream(File(folder, "$name.png")).use {
                screen.compress(Bitmap.CompressFormat.PNG, 100, it)
            }
            screen.recycle()
        } catch (e: Throwable) {
            Log.w(TAG, "Could not save screenshot $name", e)
        }
    }

    /** Puts the pictures step 0 took with the others, so that CI only has one folder to collect. */
    private fun moveEarlyScreenshots() {
        try {
            for (picture in earlyScreenshots.listFiles().orEmpty()) {
                picture.copyTo(File(screenshots, picture.name), overwrite = true)
                picture.delete()
            }
        } catch (e: Exception) {
            Log.w(TAG, "Could not move the pictures in $earlyScreenshots", e)
        }
    }

    private fun describeScreen(): String =
        try {
            compose.onAllNodes(isRoot()).printToString(maxDepth = Int.MAX_VALUE).take(MAX_DESCRIPTION)
        } catch (e: Throwable) {
            "(could not be read: ${e.message})"
        }

    /** Runs a command as adb would and waits for it to finish. */
    private fun shell(command: String): String {
        val output = instrumentation.uiAutomation.executeShellCommand(command)
        return ParcelFileDescriptor.AutoCloseInputStream(output).use { it.readBytes().decodeToString().trim() }
    }

    /** Answers the app's request for Android's file picker with [answer], without opening the picker. */
    private class PickerStub : Instrumentation.ActivityMonitor() {
        @Volatile
        var answer: Uri? = null

        override fun onStartActivity(intent: Intent): Instrumentation.ActivityResult? =
            if (intent.action == Intent.ACTION_OPEN_DOCUMENT) {
                Instrumentation.ActivityResult(Activity.RESULT_OK, Intent().setData(answer))
            } else {
                null
            }
    }

    private companion object {
        const val TAG = "ReaderFlowTest"
        const val BOOK_TITLE = "folio-e2e-book"
        const val SHELF_TITLE = "folio-e2e-shelf"
        const val MANUAL_TITLE = "folio-e2e-manual"
        const val COLLECTION = "Fantasy"
        const val RENAMED_COLLECTION = "Sagas"
        const val ALPHA_TITLE = "folio-e2e-alpha"
        const val BETA_TITLE = "folio-e2e-beta"
        const val AUTHOR = "Jane Tester"
        const val MEDIA_NAME = "folio-e2e-media.pdf"
        const val FAKE_NAME = "folio-e2e-fake.pdf"
        const val PICKED_TITLE = "folio-e2e-picked"
        const val BROKEN_TITLE = "folio-e2e-broken"

        const val PAGE_COUNT = 5
        const val PAGE_WIDTH = 595
        const val PAGE_HEIGHT = 842

        const val SCAN_TIMEOUT = 30_000L
        const val NODE_TIMEOUT = 15_000L
        const val COLOUR_TIMEOUT = 15_000L
        const val SETTLE_MILLIS = 1_000L
        const val MAX_DESCRIPTION = 8_000

        const val DARK = 60
        const val BRIGHT = 200

        val NOT_A_PDF = "This is a text file, whatever its name says.\n".toByteArray()

        val IS_BUTTON = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button)
        val WELCOME = hasText("Welcome to Folio")

        // The library
        val SEARCH_BOX = hasTestTag("searchBooks")
        val LIBRARY_FOOTER = hasTestTag("libraryFooter")
        val ADD_PDF = hasContentDescription("Add a PDF")
        val EDIT_COLLECTION = hasContentDescription("Edit collection")
        val COLLECTION_NAME_FIELD = hasTestTag("collectionName")
        val REMOVE_FROM_LIBRARY = hasText("Remove from library")
        val DONE = hasText("Done")
        val NOT_A_PDF_NOTICE =
            hasText("That file is not a PDF, or it is damaged. Folio can only open PDF files.")

        // The reader
        val PAGER = hasTestTag("pager")
        val PAGE_INDICATOR = hasTestTag("pageIndicator")
        val BACK = hasContentDescription("Back")
        val ADD_BOOKMARK = hasContentDescription("Bookmark this page")
        val REMOVE_BOOKMARK = hasContentDescription("Remove bookmark")
        val BOOKMARKS = hasContentDescription("Bookmarks")
        val CLOSE = hasText("Close")
        val DARK_MODE = hasContentDescription("Dark mode")
        val LIGHT_MODE = hasContentDescription("Light mode")
    }
}
