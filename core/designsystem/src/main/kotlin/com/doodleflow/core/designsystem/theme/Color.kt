package com.doodleflow.core.designsystem.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

/**
 * Brand anchors. `Ink*` are the decorative hues carried over from the baseline theme; the
 * `Primary*` roles below are darker than `InkPink` on purpose so white label text clears WCAG AA
 * on both light and dark surfaces.
 */
internal val InkPink = Color(0xFFE1306C)
internal val InkPinkSoft = Color(0xFFFF6F9C)
internal val InkPurple = Color(0xFF5851DB)
internal val InkPurpleSoft = Color(0xFF9A94FF)

internal val LightPrimary = Color(0xFFAD1358)
internal val LightOnPrimary = Color(0xFFFFFFFF)
internal val LightPrimaryContainer = Color(0xFFFFD9E3)
internal val LightOnPrimaryContainer = Color(0xFF3B0018)

internal val LightSecondary = Color(0xFF4F46C9)
internal val LightOnSecondary = Color(0xFFFFFFFF)
internal val LightSecondaryContainer = Color(0xFFE3E0FF)
internal val LightOnSecondaryContainer = Color(0xFF171160)

internal val LightTertiary = Color(0xFF00696E)
internal val LightOnTertiary = Color(0xFFFFFFFF)
internal val LightTertiaryContainer = Color(0xFF9CF1F6)
internal val LightOnTertiaryContainer = Color(0xFF002022)

internal val LightError = Color(0xFFB3261E)
internal val LightOnError = Color(0xFFFFFFFF)
internal val LightErrorContainer = Color(0xFFF9DEDC)
internal val LightOnErrorContainer = Color(0xFF410E0B)

internal val LightBackground = Color(0xFFFCF8FA)
internal val LightOnBackground = Color(0xFF1D1B1E)
internal val LightSurface = Color(0xFFFCF8FA)
internal val LightOnSurface = Color(0xFF1D1B1E)
internal val LightSurfaceVariant = Color(0xFFE9E0E4)
internal val LightOnSurfaceVariant = Color(0xFF4A454A)
internal val LightSurfaceBright = Color(0xFFFFFBFE)
internal val LightSurfaceDim = Color(0xFFDED8DC)
internal val LightSurfaceContainerLowest = Color(0xFFFFFFFF)
internal val LightSurfaceContainerLow = Color(0xFFF7F2F5)
internal val LightSurfaceContainer = Color(0xFFF1ECEF)
internal val LightSurfaceContainerHigh = Color(0xFFEBE5E9)
internal val LightSurfaceContainerHighest = Color(0xFFE5DFE3)
internal val LightOutline = Color(0xFF7C757A)
internal val LightOutlineVariant = Color(0xFFCDC5C9)

internal val DarkPrimary = Color(0xFFFFB0C8)
internal val DarkOnPrimary = Color(0xFF5F0029)
internal val DarkPrimaryContainer = Color(0xFF86003E)
internal val DarkOnPrimaryContainer = Color(0xFFFFD9E3)

internal val DarkSecondary = Color(0xFFC5C1FF)
internal val DarkOnSecondary = Color(0xFF261F8A)
internal val DarkSecondaryContainer = Color(0xFF3C34B0)
internal val DarkOnSecondaryContainer = Color(0xFFE3E0FF)

internal val DarkTertiary = Color(0xFF60D9DE)
internal val DarkOnTertiary = Color(0xFF003739)
internal val DarkTertiaryContainer = Color(0xFF004F53)
internal val DarkOnTertiaryContainer = Color(0xFF9CF1F6)

internal val DarkError = Color(0xFFFFB4AB)
internal val DarkOnError = Color(0xFF690007)
internal val DarkErrorContainer = Color(0xFF93000A)
internal val DarkOnErrorContainer = Color(0xFFF9DEDC)

internal val DarkBackground = Color(0xFF141218)
internal val DarkOnBackground = Color(0xFFE6E1E5)
internal val DarkSurface = Color(0xFF141218)
internal val DarkOnSurface = Color(0xFFE6E1E5)
internal val DarkSurfaceVariant = Color(0xFF4A454A)
internal val DarkOnSurfaceVariant = Color(0xFFCCC4C9)
internal val DarkSurfaceBright = Color(0xFF3B383E)
internal val DarkSurfaceDim = Color(0xFF141218)
internal val DarkSurfaceContainerLowest = Color(0xFF0E0C12)
internal val DarkSurfaceContainerLow = Color(0xFF1D1A20)
internal val DarkSurfaceContainer = Color(0xFF211F24)
internal val DarkSurfaceContainerHigh = Color(0xFF2C292F)
internal val DarkSurfaceContainerHighest = Color(0xFF37343A)
internal val DarkOutline = Color(0xFF948F94)
internal val DarkOutlineVariant = Color(0xFF4A454A)

/**
 * Roles Material 3's `ColorScheme` has no slot for. Screens must read these instead of inventing
 * state colors, so success/warning stay consistent everywhere.
 */
@Immutable
data class DoodleFlowExtendedColors(
    val success: Color,
    val onSuccess: Color,
    val successContainer: Color,
    val onSuccessContainer: Color,
    val warning: Color,
    val onWarning: Color,
    val warningContainer: Color,
    val onWarningContainer: Color,
    /** Amber family: used only for token amounts and token spend, never for errors. */
    val token: Color,
    val onToken: Color,
    val tokenContainer: Color,
    val onTokenContainer: Color,
    val brandGradientStart: Color,
    val brandGradientEnd: Color,
)

internal val LightExtended = DoodleFlowExtendedColors(
    success = Color(0xFF1B7A3D),
    onSuccess = Color(0xFFFFFFFF),
    successContainer = Color(0xFFBFF2CD),
    onSuccessContainer = Color(0xFF00210C),
    warning = Color(0xFF8A5100),
    onWarning = Color(0xFFFFFFFF),
    warningContainer = Color(0xFFFFDFBE),
    onWarningContainer = Color(0xFF2C1700),
    token = Color(0xFF7A5300),
    onToken = Color(0xFFFFFFFF),
    tokenContainer = Color(0xFFFFE6A8),
    onTokenContainer = Color(0xFF261A00),
    brandGradientStart = InkPink,
    brandGradientEnd = InkPurple,
)

internal val DarkExtended = DoodleFlowExtendedColors(
    success = Color(0xFF6FD894),
    onSuccess = Color(0xFF003912),
    successContainer = Color(0xFF00531F),
    onSuccessContainer = Color(0xFFBFF2CD),
    warning = Color(0xFFFFB870),
    onWarning = Color(0xFF482900),
    warningContainer = Color(0xFF663B00),
    onWarningContainer = Color(0xFFFFDFBE),
    token = Color(0xFFF3C862),
    onToken = Color(0xFF3E2A00),
    tokenContainer = Color(0xFF574000),
    onTokenContainer = Color(0xFFFFE6A8),
    brandGradientStart = InkPinkSoft,
    brandGradientEnd = InkPurpleSoft,
)
