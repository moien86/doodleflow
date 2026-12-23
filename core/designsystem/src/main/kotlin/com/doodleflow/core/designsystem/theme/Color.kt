package com.doodleflow.core.designsystem.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

private val Pink = Color(0xFFFB1E86)
private val Violet = Color(0xFF5B35E5)

/** Colours the Material scheme has no slot for. */
@Immutable
data class DfColors(
    val isDark: Boolean,
    /** Decorative dark-to-light wash behind tiles. */
    val tile: Color,
    val gold: Color,
    val goldContainer: Color,
) {
    /** Pink to violet, used for primary actions and the wordmark. */
    val brand: Brush = Brush.linearGradient(listOf(Pink, Violet))
    val brandStart: Color = Pink
    val brandEnd: Color = Violet

    /** Paper behind every drawing. Ink colours are chosen for it, so it stays light in dark mode. */
    val paper: Color = Color(0xFFFDFBF9)
}

internal val LightDfColors = DfColors(
    isDark = false,
    tile = Color(0xFFFFE3EC),
    gold = Color(0xFFF5A623),
    goldContainer = Color(0xFFFCE4D3),
)

internal val DarkDfColors = DfColors(
    isDark = true,
    tile = Color(0xFF2A2440),
    gold = Color(0xFFFFC25C),
    goldContainer = Color(0xFF45341F),
)

internal val LightScheme: ColorScheme = lightColorScheme(
    primary = Color(0xFFE0126F),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFFFD9E7),
    onPrimaryContainer = Color(0xFF6A0033),
    secondary = Violet,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFF3ECFF),
    onSecondaryContainer = Color(0xFF241155),
    background = Color(0xFFFFF7F4),
    onBackground = Color(0xFF1B1730),
    surface = Color(0xFFFFF7F4),
    onSurface = Color(0xFF1B1730),
    surfaceVariant = Color(0xFFF3EAEA),
    onSurfaceVariant = Color(0xFF5D586E),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFFFFCFB),
    surfaceContainer = Color(0xFFFFFBFA),
    surfaceContainerHigh = Color(0xFFF5EDED),
    surfaceContainerHighest = Color(0xFFEDE4E6),
    outline = Color(0xFF8C8598),
    outlineVariant = Color(0xFFEADFE3),
    error = Color(0xFFB3261E),
)

internal val DarkScheme: ColorScheme = darkColorScheme(
    primary = Color(0xFFFF5FA8),
    onPrimary = Color(0xFF3B0019),
    primaryContainer = Color(0xFF6B0F42),
    onPrimaryContainer = Color(0xFFFFD9E7),
    secondary = Color(0xFFB9A5FF),
    onSecondary = Color(0xFF22105E),
    secondaryContainer = Color(0xFF2E2650),
    onSecondaryContainer = Color(0xFFE9E0FF),
    background = Color(0xFF15121F),
    onBackground = Color(0xFFF4F0FA),
    surface = Color(0xFF15121F),
    onSurface = Color(0xFFF4F0FA),
    surfaceVariant = Color(0xFF2A2638),
    onSurfaceVariant = Color(0xFFB4AEC4),
    surfaceContainerLowest = Color(0xFF110E19),
    surfaceContainerLow = Color(0xFF1C1829),
    surfaceContainer = Color(0xFF1E1A2C),
    surfaceContainerHigh = Color(0xFF272237),
    surfaceContainerHighest = Color(0xFF322C45),
    outline = Color(0xFF7E778F),
    outlineVariant = Color(0xFF342E47),
    error = Color(0xFFFFB4AB),
)
