package com.folio.reader.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val LightColors = lightColorScheme(
    primary = Color(0xFF2F4B6E),
    onPrimary = Color.White,
    secondary = Color(0xFFB7791F),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFDDD8CF),
    onSecondaryContainer = Color(0xFF1B1B1B),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF6F3EE),
    surfaceContainer = Color(0xFFF1EEE8),
    surfaceContainerHigh = Color(0xFFF1EEE8),
    surfaceContainerHighest = Color(0xFFE6E2DB),
    background = Color(0xFFFBF9F6),
    onBackground = Color(0xFF1B1B1B),
    surface = Color(0xFFFBF9F6),
    onSurface = Color(0xFF1B1B1B),
    surfaceVariant = Color(0xFFECE9E4),
    onSurfaceVariant = Color(0xFF5A5650),
    outlineVariant = Color(0xFFD8D4CD),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF9DB9DD),
    onPrimary = Color(0xFF0B1A2B),
    secondary = Color(0xFFE8B25A),
    onSecondary = Color(0xFF2B1C00),
    secondaryContainer = Color(0xFF3A3A3A),
    onSecondaryContainer = Color(0xFFE6E6E6),
    surfaceContainerLowest = Color.Black,
    surfaceContainerLow = Color(0xFF121212),
    surfaceContainer = Color(0xFF181818),
    surfaceContainerHigh = Color(0xFF1E1E1E),
    surfaceContainerHighest = Color(0xFF262626),
    background = Color.Black,
    onBackground = Color(0xFFE6E6E6),
    surface = Color.Black,
    onSurface = Color(0xFFE6E6E6),
    surfaceVariant = Color(0xFF1E1E1E),
    onSurfaceVariant = Color(0xFFAAAAAA),
    outlineVariant = Color(0xFF333333),
)

@Composable
fun FolioTheme(dark: Boolean, content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (dark) DarkColors else LightColors, content = content)
}

/** "Page 12 of 340" — pages are counted from 1 for the reader. */
fun pageOfLabel(page: Int, pageCount: Int): String = "Page ${page + 1} of $pageCount"

/** "Page 12 of 340 · 4%" */
fun pageProgressLabel(page: Int, pageCount: Int): String {
    val percent = if (pageCount > 0) ((page + 1) * 100) / pageCount else 0
    return "${pageOfLabel(page, pageCount)} · $percent%"
}
