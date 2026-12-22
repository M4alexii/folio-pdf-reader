package com.folio.reader.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/** Folio's colours: warm cream paper, dark ink and a gold accent; near-black with warm ink at night. */
object FolioColors {
    // Light
    val Cream = Color(0xFFFBF8F2)
    val Card = Color(0xFFFFFFFF)
    val CardBorder = Color(0xFFE9E2D5)
    val Ink = Color(0xFF1C1A17)
    val InkSoft = Color(0xFF5E584E)
    val Gold = Color(0xFFA8844E)
    val GoldSoft = Color(0xFFF1E7D4)
    val GoldDeep = Color(0xFF8A6A3A)
    val Paper = Color(0xFFFBF3E3)
    val Track = Color(0xFFE6DFD2)

    // Dark
    val Night = Color(0xFF151515)
    val NightBar = Color(0xFF1E1E1E)
    val NightBorder = Color(0xFF2E2E2E)
    val NightInk = Color(0xFFECE6D8)
    val NightInkSoft = Color(0xFFA39D90)
    val NightGold = Color(0xFFD2A65C)
    val NightGoldSoft = Color(0xFF3A3020)
    val NightTrack = Color(0xFF3A3A3A)
}

private val LightColors = lightColorScheme(
    primary = FolioColors.Gold,
    onPrimary = Color.White,
    primaryContainer = FolioColors.GoldSoft,
    onPrimaryContainer = FolioColors.GoldDeep,
    secondary = FolioColors.Gold,
    onSecondary = Color.White,
    secondaryContainer = FolioColors.GoldSoft,
    onSecondaryContainer = FolioColors.GoldDeep,
    background = FolioColors.Cream,
    onBackground = FolioColors.Ink,
    surface = FolioColors.Cream,
    onSurface = FolioColors.Ink,
    surfaceVariant = Color(0xFFF2ECE1),
    onSurfaceVariant = FolioColors.InkSoft,
    outline = Color(0xFFCFC6B6),
    outlineVariant = FolioColors.CardBorder,
    surfaceContainerLowest = FolioColors.Card,
    surfaceContainerLow = Color(0xFFFDFBF7),
    surfaceContainer = Color(0xFFF8F4EC),
    surfaceContainerHigh = Color(0xFFF8F4EC),
    surfaceContainerHighest = Color(0xFFF2ECE1),
)

private val DarkColors = darkColorScheme(
    primary = FolioColors.NightGold,
    onPrimary = Color(0xFF1C1305),
    primaryContainer = FolioColors.NightGoldSoft,
    onPrimaryContainer = FolioColors.NightGold,
    secondary = FolioColors.NightGold,
    onSecondary = Color(0xFF1C1305),
    secondaryContainer = FolioColors.NightGoldSoft,
    onSecondaryContainer = FolioColors.NightGold,
    background = FolioColors.Night,
    onBackground = FolioColors.NightInk,
    surface = FolioColors.Night,
    onSurface = FolioColors.NightInk,
    surfaceVariant = FolioColors.NightBar,
    onSurfaceVariant = FolioColors.NightInkSoft,
    outline = Color(0xFF4A4A4A),
    outlineVariant = FolioColors.NightBorder,
    surfaceContainerLowest = Color(0xFF101010),
    surfaceContainerLow = Color(0xFF1A1A1A),
    surfaceContainer = FolioColors.NightBar,
    surfaceContainerHigh = Color(0xFF232323),
    surfaceContainerHighest = Color(0xFF2A2A2A),
)

@Composable
fun FolioTheme(dark: Boolean, content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (dark) DarkColors else LightColors, content = content)
}
