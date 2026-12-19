package com.doodleflow.core.designsystem.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val LightColors = lightColorScheme(
    primary = Color(0xFFE1306C),
    secondary = Color(0xFF5851DB),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFFFF6F9C),
    secondary = Color(0xFF9A94FF),
)

/** Central theme entry point. Developer 2 owns the token set; the wrapper name is stable. */
@Composable
fun DoodleFlowTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        content = content,
    )
}
