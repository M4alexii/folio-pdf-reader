@file:OptIn(ExperimentalFoundationApi::class)

package com.folio.reader.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.util.Log
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.folio.reader.R
import com.folio.reader.data.BookStore
import com.folio.reader.pdf.PdfPages
import java.io.File
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Opens the PDF in the background and closes it again when the reader goes away. */
private class ReaderSession(file: File) {
    var pages by mutableStateOf<PdfPages?>(null)
        private set
    /** Why the book could not be opened, in words for the reader; null while all is well. */
    var failure by mutableStateOf<String?>(null)
        private set

    private var closed = false
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    init {
        scope.launch {
            val opened = withContext(Dispatchers.IO) {
                runCatching { PdfPages.open(file) }
                    .onFailure { Log.w("Folio", "Could not open $file", it) }
            }
            val book = opened.getOrNull()
            when {
                closed -> book?.closeAsync()
                book != null -> pages = book
                !file.exists() ->
                    failure = "This book's file is no longer on the phone.\nIt was moved or deleted."
                opened.exceptionOrNull() is SecurityException ->
                    failure = "This PDF is locked with a password.\nFolio cannot open locked PDFs."
                else ->
                    failure = "Folio can't open this PDF.\nThe file seems to be damaged."
            }
        }
    }

    fun close() {
        closed = true
        pages?.closeAsync()
    }
}

@Composable
fun ReaderScreen(
    file: File,
    store: BookStore,
    dark: Boolean,
    onToggleDark: () -> Unit,
    onBack: () -> Unit,
) {
    BackHandler(onBack = onBack)
    val session = remember(file) { ReaderSession(file) }
    DisposableEffect(session) {
        onDispose { session.close() }
    }

    // The space around the page matches the page itself: warm paper by day, near-black at night.
    val paper = if (dark) FolioColors.Night else FolioColors.Paper
    Box(modifier = Modifier.fillMaxSize().background(paper)) {
        val pages = session.pages
        val failure = session.failure
        when {
            failure != null ->
                ReaderError(message = failure, dark = dark, onBack = onBack)

            pages != null && pages.pageCount == 0 ->
                ReaderError(message = "Folio can't open this PDF.\nIt has no pages.", dark = dark, onBack = onBack)

            pages == null ->
                CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))

            else ->
                ReaderContent(
                    file = file,
                    pages = pages,
                    store = store,
                    dark = dark,
                    onToggleDark = onToggleDark,
                    onBack = onBack,
                )
        }
    }
}

@Composable
private fun ReaderError(message: String, dark: Boolean, onBack: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodyLarge,
            color = if (dark) FolioColors.NightInk else FolioColors.Ink,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(24.dp))
        Button(onClick = onBack) { Text("Back to library") }
    }
}

@Composable
private fun ReaderContent(
    file: File,
    pages: PdfPages,
    store: BookStore,
    dark: Boolean,
    onToggleDark: () -> Unit,
    onBack: () -> Unit,
) {
    val path = file.absolutePath
    val pageCount = pages.pageCount
    val saved = remember(path) { store.record(path) }
    // Open on the page where the reader stopped last time.
    val pagerState = rememberPagerState(
        initialPage = saved.lastPage.coerceIn(0, pageCount - 1),
    ) { pageCount }
    val scope = rememberCoroutineScope()

    var bookmarks by remember(path) { mutableStateOf(saved.bookmarks) }
    var barsVisible by remember { mutableStateOf(true) }
    var showBookmarks by remember { mutableStateOf(false) }
    var sliding by remember { mutableStateOf(false) }
    var sliderValue by remember { mutableFloatStateOf(pagerState.currentPage.toFloat()) }

    val currentPage = pagerState.currentPage
    val shownPage = if (sliding) sliderValue.roundToInt().coerceIn(0, pageCount - 1) else currentPage
    val marked = currentPage in bookmarks

    val barColor = if (dark) FolioColors.NightBar else FolioColors.Paper
    val ink = if (dark) FolioColors.NightInk else FolioColors.Ink
    val softInk = if (dark) FolioColors.NightInkSoft else FolioColors.InkSoft
    val hairline = if (dark) FolioColors.NightBorder else FolioColors.CardBorder

    // Remember the page every time it changes.
    LaunchedEffect(pagerState, path) {
        snapshotFlow { pagerState.currentPage }.collect { page ->
            store.saveProgress(path, page, pageCount, System.currentTimeMillis())
        }
    }

    // Swiping to another page puts the menu away, like starting to read.
    LaunchedEffect(pagerState) {
        pagerState.interactionSource.interactions.collect { interaction ->
            if (interaction is DragInteraction.Start) barsVisible = false
        }
    }

    LaunchedEffect(currentPage) {
        if (!sliding) sliderValue = currentPage.toFloat()
    }

    // Full screen while reading; the phone's own bars come back with the menu.
    val view = LocalView.current
    DisposableEffect(view, barsVisible) {
        val window = view.context.findActivity()?.window
        if (window != null) {
            val controller = WindowCompat.getInsetsController(window, view)
            controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            if (barsVisible) {
                controller.show(WindowInsetsCompat.Type.systemBars())
            } else {
                controller.hide(WindowInsetsCompat.Type.systemBars())
            }
        }
        onDispose { }
    }
    DisposableEffect(view) {
        onDispose {
            val window = view.context.findActivity()?.window
            if (window != null) {
                WindowCompat.getInsetsController(window, view).show(WindowInsetsCompat.Type.systemBars())
            }
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.displayCutout)) {
            HorizontalPager(
                state = pagerState,
                modifier = Modifier.weight(1f).fillMaxWidth().testTag("pager"),
                beyondViewportPageCount = 1,
                key = { it },
            ) { index ->
                ZoomablePage(
                    pages = pages,
                    index = index,
                    dark = dark,
                    isCurrent = pagerState.currentPage == index,
                    onPrevious = {
                        val target = pagerState.currentPage - 1
                        if (target >= 0) {
                            barsVisible = false
                            // A tap jumps at once, so a quick second tap is never lost to a running animation.
                            scope.launch { pagerState.scrollToPage(target) }
                        }
                    },
                    onNext = {
                        val target = pagerState.currentPage + 1
                        if (target < pageCount) {
                            barsVisible = false
                            scope.launch { pagerState.scrollToPage(target) }
                        }
                    },
                    onMiddleTap = { barsVisible = !barsVisible },
                )
            }
            // Always there, like the line at the bottom of a Kindle page.
            Text(
                text = pageProgressLabel(currentPage, pageCount),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 3.dp, bottom = 6.dp)
                    .testTag("pageIndicator"),
                style = MaterialTheme.typography.labelSmall,
                color = softInk,
                textAlign = TextAlign.Center,
            )
        }

        AnimatedVisibility(
            visible = barsVisible,
            modifier = Modifier.align(Alignment.TopCenter),
            enter = fadeIn(),
            exit = fadeOut(),
        ) {
            Surface(color = barColor, contentColor = ink) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .statusBarsPadding()
                            .height(56.dp)
                            .padding(horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconButton(onClick = onBack) {
                            Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = "Back")
                        }
                        Text(
                            text = file.name,
                            modifier = Modifier.weight(1f).padding(horizontal = 4.dp),
                            style = MaterialTheme.typography.titleLarge,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        IconButton(
                            onClick = { bookmarks = store.toggleBookmark(path, pagerState.currentPage).bookmarks },
                        ) {
                            Icon(
                                painter = painterResource(
                                    if (marked) R.drawable.ic_bookmark else R.drawable.ic_bookmark_border,
                                ),
                                contentDescription = if (marked) "Remove bookmark" else "Bookmark this page",
                                tint = if (marked) MaterialTheme.colorScheme.primary else LocalContentColor.current,
                            )
                        }
                        IconButton(onClick = { showBookmarks = true }) {
                            Icon(painterResource(R.drawable.ic_list), contentDescription = "Bookmarks")
                        }
                        IconButton(onClick = onToggleDark) {
                            Icon(
                                painter = painterResource(
                                    if (dark) R.drawable.ic_light_mode else R.drawable.ic_dark_mode,
                                ),
                                contentDescription = if (dark) "Light mode" else "Dark mode",
                            )
                        }
                    }
                    Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(hairline))
                }
            }
        }

        AnimatedVisibility(
            visible = barsVisible,
            modifier = Modifier.align(Alignment.BottomCenter),
            enter = fadeIn(),
            exit = fadeOut(),
        ) {
            Surface(color = barColor, contentColor = ink) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(hairline))
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(start = 20.dp, end = 20.dp, top = 0.dp, bottom = 10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        if (pageCount > 1) {
                            PageSlider(
                                value = sliderValue,
                                valueRange = 0f..(pageCount - 1).toFloat(),
                                onValueChange = {
                                    sliding = true
                                    sliderValue = it
                                },
                                onValueChangeFinished = {
                                    val target = sliderValue.roundToInt().coerceIn(0, pageCount - 1)
                                    sliding = false
                                    // Rest the handle exactly on the page, never between two.
                                    sliderValue = target.toFloat()
                                    scope.launch { pagerState.scrollToPage(target) }
                                },
                            )
                        }
                        Text(
                            text = pageProgressLabel(shownPage, pageCount),
                            style = MaterialTheme.typography.bodyMedium,
                            textAlign = TextAlign.Center,
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = "Tap center for menu • Swipe to turn page",
                            style = MaterialTheme.typography.bodySmall,
                            color = ink.copy(alpha = 0.8f),
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }
        }
    }

    if (showBookmarks) {
        BookmarksSheet(
            bookmarks = bookmarks,
            onJump = { page ->
                showBookmarks = false
                scope.launch { pagerState.scrollToPage(page.coerceIn(0, pageCount - 1)) }
            },
            onRemove = { page -> bookmarks = store.removeBookmark(path, page).bookmarks },
            onDismiss = { showBookmarks = false },
        )
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
