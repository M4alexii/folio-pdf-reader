package com.folio.reader.ui

import android.widget.Toast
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
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.folio.reader.R
import com.folio.reader.data.BookRecord
import com.folio.reader.data.BookStore
import com.folio.reader.data.MAX_COLLECTION_NAME
import com.folio.reader.pdf.Covers
import java.io.File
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
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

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
    val visible = if (selected == null) {
        sorted
    } else {
        val members = library.membership[selected] ?: emptySet()
        sorted.filter { it.absolutePath in members }
    }

    var showNewCollection by remember { mutableStateOf(false) }
    var showCollectionMenu by remember { mutableStateOf(false) }
    var showRename by remember { mutableStateOf(false) }
    var menuBook by remember { mutableStateOf<File?>(null) }
    var newCollectionFor by remember { mutableStateOf<File?>(null) }

    // For a book the automatic search missed: pick the file yourself. It joins the library and opens.
    val pickPdf = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                val file = library.addManual(uri)
                if (file != null) {
                    onOpen(file)
                } else {
                    Toast.makeText(context, "Folio could not open that file as a PDF.", Toast.LENGTH_LONG).show()
                }
            }
        }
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

            LazyRow(
                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                contentPadding = PaddingValues(horizontal = 12.dp),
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

            when {
                visible.isNotEmpty() -> {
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
                        gridItems(visible, key = { it.absolutePath }) { file ->
                            BookCard(
                                file = file,
                                record = records[file.absolutePath] ?: BookRecord(file.absolutePath),
                                onClick = { onOpen(file) },
                                onMenu = { menuBook = file },
                            )
                        }
                    }
                }

                selected != null && sorted.isNotEmpty() ->
                    LibraryMessage("No books in this collection yet.\nTap the three dots on a book to add it.")

                library.scanning || !library.scanned ->
                    LibraryMessage("Looking for PDF books on your phone…")

                else ->
                    LibraryMessage(
                        "No PDF files were found on this phone.\n" +
                            "Tap + at the top to choose one yourself.",
                    )
            }
        }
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

/** One collection in the row under the title. The chosen one is filled in. */
@Composable
private fun Chip(label: String, selected: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(50)
    Box(
        modifier = Modifier
            .clip(shape)
            .background(if (selected) colors.primary else colors.surfaceVariant)
            .selectable(selected = selected, role = Role.Tab, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = if (selected) colors.onPrimary else colors.onSurface,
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

@Composable
private fun BookCard(file: File, record: BookRecord, onClick: () -> Unit, onMenu: () -> Unit) {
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
            // The book's menu: collections, and removing a book you added yourself.
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(4.dp)
                    .size(30.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.45f))
                    .clickable(role = Role.Button, onClick = onMenu),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_more_vert),
                    contentDescription = "Options for $title",
                    tint = Color.White,
                    modifier = Modifier.size(18.dp),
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
        onDismissRequest = onDismiss,
        title = { Text(title) },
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
            TextButton(onClick = { if (onConfirm(text)) onDismiss() else rejected = true }) {
                Text(confirmLabel)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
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
        onDismissRequest = onDismiss,
        title = { Text(name, maxLines = 2, overflow = TextOverflow.Ellipsis) },
        text = { Text("Deleting a collection does not delete its books.") },
        confirmButton = {
            Row {
                TextButton(onClick = onDelete) { Text("Delete") }
                TextButton(onClick = onRename) { Text("Rename") }
                TextButton(onClick = onDismiss) { Text("Close") }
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
        onDismissRequest = onDismiss,
        title = { Text(title, maxLines = 2, overflow = TextOverflow.Ellipsis) },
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
                TextButton(onClick = onNewCollection) { Text("New collection…") }
                if (removable) {
                    TextButton(onClick = onRemove) { Text("Remove from library") }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Done") }
        },
    )
}
