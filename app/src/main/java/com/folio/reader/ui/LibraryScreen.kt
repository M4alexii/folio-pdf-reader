package com.folio.reader.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.folio.reader.R
import com.folio.reader.data.BookRecord
import com.folio.reader.data.BookStore
import com.folio.reader.data.MAX_COLLECTION_NAME
import com.folio.reader.data.libraryFooter
import com.folio.reader.data.matchesSearch
import com.folio.reader.pdf.Covers
import java.io.File
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** What Android's file picker is asked to show: PDFs, and plain files that may be PDFs without the right label. */
private val PICKABLE_TYPES = arrayOf("application/pdf", "application/x-pdf", "application/octet-stream")

@Composable
fun LibraryScreen(
    library: LibraryState,
    store: BookStore,
    dark: Boolean,
    onToggleDark: () -> Unit,
    onOpen: (File) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val colors = MaterialTheme.colorScheme

    val books = library.books
    val records = remember(books) { books.associate { it.absolutePath to store.record(it.absolutePath) } }
    // Books you were reading most recently come first, then the rest by name.
    val sorted = remember(books, records) {
        books.sortedWith(
            compareByDescending<File> { records[it.absolutePath]?.lastOpened ?: 0L }
                .thenBy { it.name.lowercase() },
        )
    }
    val selected = library.selectedCollection
    val query = library.query
    val authors = library.authors
    val membership = library.membership
    val shown = remember(sorted, selected, membership, query, authors) {
        val members = if (selected == null) null else membership[selected] ?: emptySet()
        sorted.filter { file ->
            (members == null || file.absolutePath in members) &&
                matchesSearch(file.nameWithoutExtension, authors[file.absolutePath], query)
        }
    }

    // Keeps "2 mins ago" in the footer moving.
    val now by produceState(initialValue = System.currentTimeMillis()) {
        while (true) {
            delay(30_000)
            value = System.currentTimeMillis()
        }
    }

    var showNewCollection by remember { mutableStateOf(false) }
    var showCollectionMenu by remember { mutableStateOf(false) }
    var showRename by remember { mutableStateOf(false) }
    var menuBook by remember { mutableStateOf<File?>(null) }
    var newCollectionFor by remember { mutableStateOf<File?>(null) }

    // For a book the automatic search missed: pick the file yourself. It joins the library and opens.
    // If it cannot be added, the library says why (see the notice dialog at the end of this screen).
    val pickPdf = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch { library.addManual(uri)?.let(onOpen) }
        }
    }

    Surface(modifier = Modifier.fillMaxSize(), color = colors.background) {
        // imePadding keeps the last search results above the keyboard.
        Column(Modifier.fillMaxSize().statusBarsPadding().imePadding()) {
            Row(
                modifier = Modifier.fillMaxWidth().height(56.dp).padding(start = 18.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Folio",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    fontSize = 24.sp,
                    modifier = Modifier.weight(1f),
                )
                if (library.scanning) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(8.dp))
                }
                if (selected != null) {
                    IconButton(onClick = { showCollectionMenu = true }) {
                        Icon(painterResource(R.drawable.ic_edit), contentDescription = "Edit collection")
                    }
                }
                IconButton(onClick = { pickPdf.launch(PICKABLE_TYPES) }) {
                    Icon(painterResource(R.drawable.ic_add), contentDescription = "Add a PDF")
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

            Spacer(Modifier.height(8.dp))
            SearchBox(query = query, onQueryChange = { library.query = it })

            LazyRow(
                modifier = Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 6.dp),
                contentPadding = PaddingValues(horizontal = 18.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                item(key = "all") {
                    Chip(label = "All", selected = selected == null) { library.selectedCollection = null }
                }
                items(library.collections, key = { "collection:$it" }) { name ->
                    Chip(label = name, selected = selected == name) { library.selectedCollection = name }
                }
                item(key = "new") {
                    NewCollectionChip { showNewCollection = true }
                }
            }

            // Copying a picked book (from a cloud app, say) can take a while: show that it is happening.
            if (library.importing > 0) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = "Adding your book…",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurfaceVariant,
                    )
                }
            }

            // A book added by hand whose file has gone: say so instead of dropping it silently.
            if (library.missing.isNotEmpty()) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Can't find: " + library.missing.joinToString { it.name } +
                            ". The file was moved or deleted.",
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.error,
                    )
                    DialogButton(text = "Remove", onClick = { library.forgetMissing() })
                }
            }

            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                when {
                    shown.isNotEmpty() -> {
                        LazyVerticalGrid(
                            columns = GridCells.Adaptive(minSize = 150.dp),
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(start = 10.dp, end = 10.dp, top = 6.dp, bottom = 12.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            gridItems(shown, key = { it.absolutePath }) { file ->
                                BookCard(
                                    file = file,
                                    record = records[file.absolutePath] ?: BookRecord(file.absolutePath),
                                    author = authors[file.absolutePath],
                                    onClick = { onOpen(file) },
                                    onMenu = { menuBook = file },
                                )
                            }
                        }
                    }

                    query.isNotBlank() && sorted.isNotEmpty() ->
                        LibraryMessage("No books match \"${query.trim()}\".")

                    selected != null && sorted.isNotEmpty() ->
                        LibraryMessage("No books in this collection yet.\nTap the three dots on a book to add it.")

                    library.scanFailed ->
                        LibraryMessage(
                            "Folio could not read this phone's storage.\n" +
                                "Check that file access is still switched on for Folio, " +
                                "then tap the arrow at the top to look again.",
                        )

                    library.scanning || !library.scanned ->
                        LibraryMessage("Looking for PDF books on your phone…")

                    else ->
                        LibraryMessage(
                            "No PDF files were found on this phone.\n" +
                                "Tap + at the top to choose one yourself.",
                        )
                }
            }

            Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(colors.outlineVariant))
            Text(
                text = libraryFooter(books.size, library.lastScan, now),
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(vertical = 10.dp)
                    .testTag("libraryFooter"),
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }

    // Something the reader must be told, such as why a picked file could not be added.
    val notice = library.notice
    if (notice != null) {
        AlertDialog(
            shape = DialogShape,
            containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
            tonalElevation = 0.dp,
            onDismissRequest = { library.noticeShown() },
            text = { Text(notice) },
            confirmButton = {
                DialogButton(text = "OK", onClick = { library.noticeShown() })
            },
        )
    }

    if (showNewCollection) {
        NameDialog(
            title = "New collection",
            initial = "",
            confirmLabel = "Create",
            onConfirm = { library.createCollection(it) != null },
            onDismiss = { showNewCollection = false },
        )
    }

    // "New collection…" chosen from a book's menu: create it and put that book in it.
    val bookForNewCollection = newCollectionFor
    if (bookForNewCollection != null) {
        NameDialog(
            title = "New collection",
            initial = "",
            confirmLabel = "Create",
            onConfirm = { name ->
                val created = library.createCollection(name)
                if (created != null) library.setInCollection(created, bookForNewCollection, true)
                created != null
            },
            onDismiss = { newCollectionFor = null },
        )
    }

    if (showCollectionMenu && selected != null) {
        CollectionMenuDialog(
            name = selected,
            onRename = {
                showCollectionMenu = false
                showRename = true
            },
            onDelete = {
                showCollectionMenu = false
                library.deleteCollection(selected)
            },
            onDismiss = { showCollectionMenu = false },
        )
    }

    if (showRename && selected != null) {
        NameDialog(
            title = "Rename collection",
            initial = selected,
            confirmLabel = "Rename",
            onConfirm = { library.renameCollection(selected, it) != null },
            onDismiss = { showRename = false },
        )
    }

    val book = menuBook
    if (book != null) {
        BookMenuDialog(
            title = book.nameWithoutExtension,
            collections = library.collections,
            memberOf = library.collectionsOf(book),
            removable = library.canRemove(book),
            onToggle = { name, member -> library.setInCollection(name, book, member) },
            onNewCollection = {
                menuBook = null
                newCollectionFor = book
            },
            onRemove = {
                menuBook = null
                library.removeManual(book)
            },
            onDismiss = { menuBook = null },
        )
    }
}

/** The search box under the title: type part of a title or an author's name. */
@Composable
private fun SearchBox(query: String, onQueryChange: (String) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(10.dp)
    BasicTextField(
        value = query,
        onValueChange = onQueryChange,
        singleLine = true,
        textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.onSurface),
        cursorBrush = SolidColor(colors.primary),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp)
            .height(46.dp)
            .clip(shape)
            .border(1.dp, colors.outline, shape)
            .testTag("searchBooks"),
        decorationBox = { innerTextField ->
            Row(
                modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_search),
                    contentDescription = null,
                    tint = colors.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(Modifier.width(10.dp))
                Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                    if (query.isEmpty()) {
                        Text(
                            text = "Search books…",
                            style = MaterialTheme.typography.bodyLarge,
                            color = colors.onSurfaceVariant,
                        )
                    }
                    innerTextField()
                }
                if (query.isNotEmpty()) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .clickable(role = Role.Button) { onQueryChange("") },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_close),
                            contentDescription = "Clear search",
                            tint = colors.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        },
    )
}

/** One collection in the row under the search box. The chosen one is filled in. */
@Composable
private fun Chip(label: String, selected: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(50)
    // Quiet, like the "New" badge: solid gold is kept for the main button and for progress.
    Box(
        modifier = Modifier
            .clip(shape)
            .background(if (selected) colors.primaryContainer else Color.Transparent)
            .border(1.dp, if (selected) colors.primary else colors.outline, shape)
            .selectable(selected = selected, role = Role.Tab, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = if (selected) colors.onPrimaryContainer else colors.onSurface,
            maxLines = 1,
        )
    }
}

@Composable
private fun NewCollectionChip(onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(50)
    Box(
        modifier = Modifier
            .clip(shape)
            .border(1.dp, colors.outlineVariant, shape)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
    ) {
        Text(
            text = "+ New collection",
            style = MaterialTheme.typography.labelLarge,
            color = colors.onSurfaceVariant,
            maxLines = 1,
        )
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

/** A book in the library: its cover, title, author, and how far the reader has got. */
@Composable
private fun BookCard(
    file: File,
    record: BookRecord,
    author: String?,
    onClick: () -> Unit,
    onMenu: () -> Unit,
) {
    val context = LocalContext.current.applicationContext
    val colors = MaterialTheme.colorScheme
    val title = file.nameWithoutExtension
    val cover by produceState<ImageBitmap?>(initialValue = null, file.absolutePath) {
        value = Covers.load(context, file, 360)?.asImageBitmap()
    }
    val coverShape = RoundedCornerShape(6.dp)

    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(8.dp),
    ) {
        // The cover sits centred in its column, a little over half as wide, as in the design.
        Box(modifier = Modifier.fillMaxWidth().aspectRatio(1.24f)) {
            val image = cover
            // Covers keep the shape of the book's first page, within sensible limits.
            val ratio = if (image != null && image.height > 0) {
                (image.width.toFloat() / image.height).coerceIn(0.55f, 0.9f)
            } else {
                0.7f
            }
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxHeight()
                    .aspectRatio(ratio)
                    .shadow(elevation = 5.dp, shape = coverShape)
                    .clip(coverShape)
                    .background(colors.surfaceContainerLowest)
                    .border(1.dp, colors.outlineVariant, coverShape),
                contentAlignment = Alignment.Center,
            ) {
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
                        color = colors.onSurfaceVariant,
                    )
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (!record.started) {
                Spacer(Modifier.width(6.dp))
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(colors.primaryContainer)
                        .padding(horizontal = 8.dp, vertical = 2.dp),
                ) {
                    Text(
                        text = "New",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.onPrimaryContainer,
                    )
                }
            }
            // The book's menu: collections, and removing a book you added yourself.
            Box(
                modifier = Modifier
                    .size(width = 28.dp, height = 34.dp)
                    .clip(CircleShape)
                    .clickable(role = Role.Button, onClick = onMenu),
                contentAlignment = Alignment.CenterEnd,
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_more_vert),
                    contentDescription = "Options for $title",
                    tint = colors.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
        // Always there, even when empty, so neighbouring books line up.
        Text(
            text = author.orEmpty(),
            style = MaterialTheme.typography.bodySmall,
            color = colors.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = if (record.started) libraryProgressLabel(record.lastPage, record.pageCount) else "0% read",
            style = MaterialTheme.typography.bodySmall,
            color = colors.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(6.dp))
        ProgressLine(
            fraction = if (record.started) (record.lastPage + 1).toFloat() / record.pageCount else 0f,
        )
    }
}

@Composable
private fun ProgressLine(fraction: Float) {
    val round = RoundedCornerShape(50)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(4.dp)
            .clip(round)
            .background(MaterialTheme.colorScheme.outlineVariant),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(fraction.coerceIn(0f, 1f))
                .fillMaxHeight()
                .clip(round)
                .background(MaterialTheme.colorScheme.primary),
        )
    }
}

/** Asks for a collection name. [onConfirm] returns false when the name cannot be used. */
@Composable
private fun NameDialog(
    title: String,
    initial: String,
    confirmLabel: String,
    onConfirm: (String) -> Boolean,
    onDismiss: () -> Unit,
) {
    var text by remember { mutableStateOf(initial) }
    var rejected by remember { mutableStateOf(false) }

    AlertDialog(
        shape = DialogShape,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
        tonalElevation = 0.dp,
        onDismissRequest = onDismiss,
        title = { Text(title, fontWeight = FontWeight.SemiBold) },
        text = {
            Column {
                OutlinedTextField(
                    value = text,
                    onValueChange = {
                        text = it.take(MAX_COLLECTION_NAME)
                        rejected = false
                    },
                    singleLine = true,
                    isError = rejected,
                    label = { Text("Name") },
                    modifier = Modifier.fillMaxWidth().testTag("collectionName"),
                )
                if (rejected) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "Type a name that is not already used.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = {
            DialogButton(
                text = confirmLabel,
                onClick = { if (onConfirm(text)) onDismiss() else rejected = true },
            )
        },
        dismissButton = {
            DialogButton(text = "Cancel", onClick = onDismiss)
        },
    )
}

/** Rename or delete the collection being shown. */
@Composable
private fun CollectionMenuDialog(
    name: String,
    onRename: () -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        shape = DialogShape,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
        tonalElevation = 0.dp,
        onDismissRequest = onDismiss,
        title = { Text(name, maxLines = 2, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold) },
        text = { Text("Deleting a collection does not delete its books.") },
        confirmButton = {
            Row {
                DialogButton(text = "Delete", onClick = onDelete)
                DialogButton(text = "Rename", onClick = onRename)
                DialogButton(text = "Close", onClick = onDismiss)
            }
        },
    )
}

/** A book's menu: tick the collections it belongs to. */
@Composable
private fun BookMenuDialog(
    title: String,
    collections: List<String>,
    memberOf: Set<String>,
    removable: Boolean,
    onToggle: (String, Boolean) -> Unit,
    onNewCollection: () -> Unit,
    onRemove: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        shape = DialogShape,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
        tonalElevation = 0.dp,
        onDismissRequest = onDismiss,
        title = { Text(title, maxLines = 2, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold) },
        text = {
            Column {
                Text(
                    text = if (collections.isEmpty()) "No collections yet." else "Collections",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                LazyColumn(modifier = Modifier.heightIn(max = 260.dp)) {
                    items(collections, key = { it }) { name ->
                        val checked = name in memberOf
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .toggleable(
                                    value = checked,
                                    role = Role.Checkbox,
                                    onValueChange = { onToggle(name, it) },
                                )
                                .padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(checked = checked, onCheckedChange = null)
                            Spacer(Modifier.width(12.dp))
                            Text(name)
                        }
                    }
                }
                DialogButton(text = "New collection…", onClick = onNewCollection)
                if (removable) {
                    DialogButton(text = "Remove from library", onClick = onRemove)
                }
            }
        },
        confirmButton = {
            DialogButton(text = "Done", onClick = onDismiss)
        },
    )
}
