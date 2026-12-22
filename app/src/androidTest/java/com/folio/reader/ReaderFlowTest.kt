package com.folio.reader

import android.app.Instrumentation
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.util.Log
import androidx.compose.ui.test.ComposeTimeoutException
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.printToString
import androidx.compose.ui.test.swipeLeft
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.folio.reader.data.StorageAccess
import java.io.File
import java.io.FileOutputStream
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Reads a real PDF on an emulator, the way a person would.
 *
 * The two tests are one story told in two processes. CI runs them one at a time, in order, and
 * stops the app in between, so [step2_resumesAfterRestart] proves that the page and the bookmark
 * survive a real restart.
 */
@RunWith(AndroidJUnit4::class)
class ReaderFlowTest {

    @get:Rule
    val compose = createEmptyComposeRule()

    private val instrumentation: Instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context: Context = instrumentation.targetContext

    @Suppress("DEPRECATION")
    private val downloads = File(Environment.getExternalStorageDirectory(), "Download")
    private val bookFile = File(downloads, "$BOOK_TITLE.pdf")
    private val screenshots = File(downloads, "folio-e2e")

    @Test
    fun step1_readBookmarkAndDarkMode() {
        step("1.1 allow access to all files") {
            val answer = shell("appops set --uid ${context.packageName} MANAGE_EXTERNAL_STORAGE allow")
            assertTrue("no all-files access; appops answered '$answer'", StorageAccess.hasAccess(context))
            // The first time an app goes full screen, Android dims the screen to explain how to
            // leave. That would spoil the colour checks, so tell it this was already explained.
            shell("settings put secure immersive_mode_confirmations confirmed")
        }
        step("1.2 forget saved pages and settings") {
            val cleared = context.getSharedPreferences(MainActivity.PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .clear()
                .commit()
            assertTrue("the app's preferences could not be cleared", cleared)
        }
        step("1.3 create the test PDF") { createBook() }

        val scenario = step("1.4 launch the app") { ActivityScenario.launch(MainActivity::class.java) }
        scenario.use {
            step("1.4 find the book in the library") {
                waitForNode(hasText(BOOK_TITLE), SCAN_TIMEOUT)
                saveScreenshot("1-library")
                compose.onNode(hasText(BOOK_TITLE)).performClick()
            }
            step("1.5 the book opens on page 1") {
                waitForNode(pageIndicatorShowing("Page 1 of 5"))
            }
            step("1.6 swipe to page 2") {
                compose.onNode(PAGER).performTouchInput {
                    swipeLeft(startX = width * 0.8f, endX = width * 0.2f)
                }
                waitForNode(pageIndicatorShowing("Page 2 of 5"))
            }
            step("1.7 tap the page to bring the menu back") { showBars() }
            step("1.8 bookmark page 2") {
                compose.onNode(hasContentDescription("Bookmark this page")).performClick()
                waitForNode(hasContentDescription("Remove bookmark"))
            }
            step("1.9 the page is black on white in light mode") {
                waitForPageColours(inverted = false)
                saveScreenshot("2-page2-light")
            }
            step("1.10 dark mode turns the page white on black") {
                compose.onNode(hasContentDescription("Dark mode")).performClick()
                waitForNode(hasContentDescription("Light mode"))
                waitForPageColours(inverted = true)
                saveScreenshot("3-dark")
            }
            step("1.11 light mode brings the original colours back") {
                compose.onNode(hasContentDescription("Light mode")).performClick()
                waitForNode(hasContentDescription("Dark mode"))
                waitForPageColours(inverted = false)
                saveScreenshot("4-light-again")
            }
        }
    }

    @Test
    fun step2_resumesAfterRestart() {
        step("2.0 the PDF from step 1 is still there") {
            assertTrue("$bookFile is missing: step 1 has to run first", bookFile.isFile)
        }

        val scenario = step("2.1 launch the app again") { ActivityScenario.launch(MainActivity::class.java) }
        scenario.use {
            step("2.1 the library shows the saved progress") {
                waitForNode(hasText(BOOK_TITLE), SCAN_TIMEOUT)
                waitForNode(hasText("Page 2 of 5", substring = true))
                saveScreenshot("5-library-after-restart")
            }
            step("2.2 the book opens straight on page 2") {
                compose.onNode(hasText(BOOK_TITLE)).performClick()
                // Checked the moment the indicator appears: it must never start on another page.
                waitForNode(PAGE_INDICATOR)
                compose.onNode(PAGE_INDICATOR).assertTextContains("Page 2 of 5", substring = true)
            }
            step("2.3 page 2 is still bookmarked") {
                showBars()
                compose.onNode(hasContentDescription("Remove bookmark")).assertExists()
            }
            step("2.4 the bookmark list shows page 2") {
                compose.onNode(hasContentDescription("Bookmarks")).performClick()
                waitForNode(hasText("Page 2"))
                saveScreenshot("6-bookmarks")
            }
        }

        if (!bookFile.delete()) Log.w(TAG, "Could not delete $bookFile")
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

    /** Shows the menu bars if a swipe has put them away. */
    private fun showBars() {
        val back = hasContentDescription("Back")
        compose.waitForIdle()
        if (!exists(back)) {
            compose.onNode(PAGER).performTouchInput { click(center) }
            waitForNode(back)
        }
        compose.waitForIdle()
    }

    /** Five pages, each with a black box above the middle and nothing but paper in the middle. */
    private fun createBook() {
        downloads.mkdirs()
        val black = Paint().apply {
            color = Color.BLACK
            textSize = 18f
        }
        val document = PdfDocument()
        try {
            for (number in 1..PAGE_COUNT) {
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
            FileOutputStream(bookFile).use { document.writeTo(it) }
        } finally {
            document.close()
        }
        assertTrue("$bookFile was not written", bookFile.length() > 0L)
    }

    // ---- Waiting ----

    private fun pageIndicatorShowing(text: String): SemanticsMatcher =
        PAGE_INDICATOR and hasText(text, substring = true)

    private fun exists(matcher: SemanticsMatcher): Boolean =
        compose.onAllNodes(matcher).fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty()

    private fun waitForNode(matcher: SemanticsMatcher, timeoutMillis: Long = NODE_TIMEOUT) {
        try {
            compose.waitUntil(timeoutMillis) { exists(matcher) }
        } catch (e: ComposeTimeoutException) {
            throw AssertionError("nothing matched (${matcher.description}) within $timeoutMillis ms", e)
        }
    }

    /**
     * Looks at the real pixels down the centre of the screen. The middle of the screen is blank
     * paper and the box is somewhere above it, so normally that is bright paper with something dark
     * above it, and with inverted colours it is dark paper with something bright above it.
     */
    private fun waitForPageColours(inverted: Boolean) {
        var seen: CentreLine? = null
        try {
            compose.waitUntil(COLOUR_TIMEOUT) {
                compose.waitForIdle()
                val line = readCentreLine()
                seen = line
                when {
                    line == null -> false
                    inverted -> line.centre <= DARK && line.brightestAbove >= BRIGHT
                    else -> line.centre >= BRIGHT && line.darkestAbove <= DARK
                }
            }
        } catch (e: ComposeTimeoutException) {
            val wanted = if (inverted) "dark paper with a bright box" else "bright paper with a dark box"
            throw AssertionError("expected $wanted, but the last look was: ${seen ?: "no screenshot"}", e)
        }
    }

    // ---- Screen ----

    /** Brightness from 0 (black) to 255 (white). */
    private data class CentreLine(val centre: Int, val darkestAbove: Int, val brightestAbove: Int)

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
        val centre = brightness(screen.getPixel(x, screen.height / 2))
        screen.recycle()
        return CentreLine(centre, darkest, brightest)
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

    /** Gives covers and the display a second to catch up, then saves what is on the screen. */
    private fun saveScreenshot(name: String) {
        val ready = SystemClock.uptimeMillis() + SETTLE_MILLIS
        compose.waitUntil(NODE_TIMEOUT) { SystemClock.uptimeMillis() >= ready }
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
            screenshots.mkdirs()
            FileOutputStream(File(screenshots, "$name.png")).use {
                screen.compress(Bitmap.CompressFormat.PNG, 100, it)
            }
            screen.recycle()
        } catch (e: Throwable) {
            Log.w(TAG, "Could not save screenshot $name", e)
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

    private companion object {
        const val TAG = "ReaderFlowTest"
        const val BOOK_TITLE = "folio-e2e-book"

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

        val PAGER = hasTestTag("pager")
        val PAGE_INDICATOR = hasTestTag("pageIndicator")
    }
}
