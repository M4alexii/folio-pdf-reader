package com.folio.reader

import android.graphics.Color as AndroidColor
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.folio.reader.data.BookStore
import com.folio.reader.data.SharedPrefsStore
import com.folio.reader.data.StorageAccess
import com.folio.reader.ui.FolioTheme
import com.folio.reader.ui.LibraryScreen
import com.folio.reader.ui.LibraryState
import com.folio.reader.ui.PermissionScreen
import com.folio.reader.ui.ReaderScreen
import java.io.File

class MainActivity : ComponentActivity() {

    private var hasAccess by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val store = BookStore(SharedPrefsStore(getSharedPreferences(PREFS_NAME, MODE_PRIVATE)))
        hasAccess = StorageAccess.hasAccess(this)

        setContent {
            // The reader's own choice wins; until they choose, follow the phone's setting.
            val systemDark = isSystemInDarkTheme()
            var darkChoice by remember { mutableStateOf(store.darkMode()) }
            val dark = darkChoice ?: systemDark
            val toggleDark: () -> Unit = {
                val next = !dark
                store.setDarkMode(next)
                darkChoice = next
            }
            LaunchedEffect(dark) { applySystemBars(dark) }

            FolioTheme(dark = dark) {
                if (hasAccess) {
                    FolioContent(store = store, dark = dark, onToggleDark = toggleDark)
                } else {
                    PermissionScreen(onGranted = { hasAccess = true })
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        // Coming back from Android's settings screen: check whether access was switched on.
        hasAccess = StorageAccess.hasAccess(this)
    }

    /** Keeps the clock and battery icons readable on a light or a dark screen. */
    private fun applySystemBars(dark: Boolean) {
        val style = if (dark) {
            SystemBarStyle.dark(AndroidColor.TRANSPARENT)
        } else {
            SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
        }
        enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
    }

    companion object {
        const val PREFS_NAME = "folio"
    }
}

@Composable
private fun FolioContent(store: BookStore, dark: Boolean, onToggleDark: () -> Unit) {
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    val library = remember { LibraryState(context, store, scope) }
    LaunchedEffect(library) { library.refresh() }

    var openPath by rememberSaveable { mutableStateOf<String?>(null) }
    val path = openPath
    if (path == null) {
        LibraryScreen(
            library = library,
            store = store,
            dark = dark,
            onToggleDark = onToggleDark,
            onOpen = { openPath = it.absolutePath },
        )
    } else {
        ReaderScreen(
            file = File(path),
            store = store,
            dark = dark,
            onToggleDark = onToggleDark,
            onBack = { openPath = null },
        )
    }
}
