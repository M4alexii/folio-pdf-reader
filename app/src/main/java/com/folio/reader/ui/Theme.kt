package com.folio.reader.ui

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Folio's colours: warm cream paper, dark ink and a gold accent; near-black with warm ink at night. */
object FolioColors {
    // Light
    val Cream = Color(0xFFFBF8F2)
    val Card = Color(0xFFFDFCF8)
    val CardBorder = Color(0xFFE9E2D5)
    val Ink = Color(0xFF1C1A17)
    val InkSoft = Color(0xFF5E584E)
    val Gold = Color(0xFFA8844E)
    val GoldSoft = Color(0xFFF1E7D4)
    val GoldDeep = Color(0xFF7A5C2E)
    val Paper = Color(0xFFF7F2E6)
    val Outline = Color(0xFFB9B5AD)

    // Dark
    val Night = Color(0xFF101011)
    val NightBar = Color(0xFF1E1E1E)
    val NightBorder = Color(0xFF2E2E2E)
    val NightInk = Color(0xFFF2EEE6)
    val NightInkSoft = Color(0xFFC4C0B8)
    val NightGold = Color(0xFFB8905A)
    val NightGoldSoft = Color(0xFF3A3020)
    val NightCream = Color(0xFFD1C0A6)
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
    // The page slider's colour: gold by day, pale cream at night.
    tertiary = FolioColors.Gold,
    onTertiary = Color.White,
    background = FolioColors.Cream,
    onBackground = FolioColors.Ink,
    surface = FolioColors.Cream,
    onSurface = FolioColors.Ink,
    surfaceVariant = Color(0xFFF2ECE1),
    onSurfaceVariant = FolioColors.InkSoft,
    outline = FolioColors.Outline,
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
    onPrimaryContainer = FolioColors.NightCream,
    secondary = FolioColors.NightGold,
    onSecondary = Color(0xFF1C1305),
    secondaryContainer = FolioColors.NightGoldSoft,
    onSecondaryContainer = FolioColors.NightCream,
    tertiary = FolioColors.NightCream,
    onTertiary = Color(0xFF1C1305),
    background = FolioColors.Night,
    onBackground = FolioColors.NightInk,
    surface = FolioColors.Night,
    onSurface = FolioColors.NightInk,
    surfaceVariant = FolioColors.NightBar,
    onSurfaceVariant = FolioColors.NightInkSoft,
    outline = Color(0xFF55524C),
    outlineVariant = FolioColors.NightBorder,
    surfaceContainerLowest = FolioColors.NightBar,
    surfaceContainerLow = Color(0xFF1A1A1A),
    surfaceContainer = FolioColors.NightBar,
    surfaceContainerHigh = Color(0xFF232323),
    surfaceContainerHighest = Color(0xFF2A2A2A),
)

/** Material's type scale without its extra space between letters, and with small labels in regular weight. */
private val FolioType = Typography().let { base ->
    base.copy(
        bodyLarge = base.bodyLarge.copy(letterSpacing = 0.sp),
        bodyMedium = base.bodyMedium.copy(letterSpacing = 0.sp),
        bodySmall = base.bodySmall.copy(letterSpacing = 0.sp),
        labelLarge = base.labelLarge.copy(letterSpacing = 0.sp),
        labelSmall = base.labelSmall.copy(letterSpacing = 0.sp, fontWeight = FontWeight.Normal),
    )
}

@Composable
fun FolioTheme(dark: Boolean, content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (dark) DarkColors else LightColors,
        typography = FolioType,
        content = content,
    )
}

/** The corners of Folio's dialogs: closer to its cards than Material's very round default. */
val DialogShape = RoundedCornerShape(16.dp)

/** A text button for dialogs, in a gold dark enough to read on the dialog's light surface. */
@Composable
fun DialogButton(text: String, onClick: () -> Unit) {
    TextButton(
        onClick = onClick,
        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onPrimaryContainer),
    ) {
        Text(text)
    }
}
