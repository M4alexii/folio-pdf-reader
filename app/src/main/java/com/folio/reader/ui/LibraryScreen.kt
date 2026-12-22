package com.folio.reader.ui

import android.content.Context
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.folio.reader.R
import com.folio.reader.data.BookRecord
import com.folio.reader.data.BookStore
import com.folio.reader.data.PdfScanner
import com.folio.reader.data.StorageAccess
import com.folio.reader.pdf.Covers
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The books on the phone. Starts from the last scan's list so the library appears at once. */
class LibraryState(
    private val context: Context,
    private val store: BookStore,
    private val scope: CoroutineScope,
) {
    var books by mutableStateOf(store.cachedLibrary().map { File(it) })
        private set
    var scanning by mutableStateOf(false)
        private set
    var scanned by mutableStateOf(false)
        private set

    fun refresh() {
        if (scanning) return
        scanning = true
        scope.launch {
            try {
                val found = withContext(Dispatchers.IO) { PdfScanner.scan(StorageAccess.roots(context)) }
                store.setCachedLibrary(found.map { it.absolutePath })
                books = found
                scanned = true
            } finally {
                scanning = false
            }
        }
    }
}

@Composable
fun LibraryScreen(
    library: LibraryState,
    store: BookStore,
    dark: Boolean,
    onToggleDark: () -> Unit,
    onOpen: (File) -> Unit,
) {
    val books = library.books
    val records = remember(books) { books.associate { it.absolutePath to store.record(it.absolutePath) } }
    // Books you were reading most recently come first, then the rest by name.
    val sorted = remember(books, records) {
        books.sortedWith(
            compareByDescending<File> { records[it.absolutePath]?.lastOpened ?: 0L }
                .thenBy { it.name.lowercase() },
        )
    }

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            Row(
                modifier = Modifier.fillMaxWidth().height(56.dp).padding(start = 16.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Folio",
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.weight(1f),
                )
                if (library.scanning) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(8.dp))
                }
                IconButton(onClick = onToggleDark) {
                    Icon(
                        painter = painterResource(if (dark) R.drawable.ic_light_mode else R.drawable.ic_dark_mode),
                        contentDescription = if (dark) "Light mode" else "Dark mode",
                    )
                }
                IconButton(onClick = { library.refresh() }) {
                    Icon(
                        painter = painterResource(R.drawable.ic_refresh),
                        contentDescription = "Look for new books",
                    )
                }
            }

            when {
                sorted.isNotEmpty() -> {
                    val navigationBar = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(minSize = 104.dp),
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(
                            start = 10.dp,
                            end = 10.dp,
                            top = 4.dp,
                            bottom = 16.dp + navigationBar,
                        ),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(sorted, key = { it.absolutePath }) { file ->
                            BookCard(
                                file = file,
                                record = records[file.absolutePath] ?: BookRecord(file.absolutePath),
                                onClick = { onOpen(file) },
                            )
                        }
                    }
                }

                library.scanning || !library.scanned ->
                    LibraryMessage("Looking for PDF books on your phone…")

                else ->
                    LibraryMessage(
                        "No PDF files were found on this phone.\n" +
                            "Copy some PDFs to the phone, then tap the refresh button.",
                    )
            }
        }
    }
}

@Composable
private fun LibraryMessage(text: String) {
    Box(modifier = Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun BookCard(file: File, record: BookRecord, onClick: () -> Unit) {
    val context = LocalContext.current.applicationContext
    val title = file.nameWithoutExtension
    val cover by produceState<ImageBitmap?>(initialValue = null, file.absolutePath) {
        value = Covers.load(context, file, 360)?.asImageBitmap()
    }
    val coverShape = RoundedCornerShape(6.dp)

    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(6.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(0.7f)
                .clip(coverShape)
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, coverShape),
            contentAlignment = Alignment.Center,
        ) {
            val image = cover
            if (image != null) {
                Image(
                    bitmap = image,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Text(
                    text = title.take(1).uppercase(),
                    style = MaterialTheme.typography.headlineLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(4.dp))
        if (record.started) {
            ProgressLine(fraction = (record.lastPage + 1).toFloat() / record.pageCount)
            Spacer(Modifier.height(3.dp))
            Text(
                text = pageOfLabel(record.lastPage, record.pageCount),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            Text(
                text = "New",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun ProgressLine(fraction: Float) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(3.dp)
            .clip(RoundedCornerShape(2.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(fraction.coerceIn(0f, 1f))
                .fillMaxHeight()
                .background(MaterialTheme.colorScheme.primary),
        )
    }
}
