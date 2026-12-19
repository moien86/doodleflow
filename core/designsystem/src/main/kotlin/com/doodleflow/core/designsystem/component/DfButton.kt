package com.doodleflow.core.designsystem.component

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.doodleflow.core.designsystem.theme.DfSizing

enum class DfButtonVariant { Filled, Tonal, Outlined, Text }

/**
 * The only button composables should use: one place that guarantees the [DfSizing.minTouchTarget]
 * and consistent label styling across every screen.
 *
 * [loading] disables the control and replaces the leading slot with a spinner, so an action that
 * is already in flight cannot be double-fired.
 */
@Composable
fun DfButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    variant: DfButtonVariant = DfButtonVariant.Filled,
    enabled: Boolean = true,
    loading: Boolean = false,
    icon: ImageVector? = null,
) {
    val interactive = enabled && !loading
    val contentColor = when (variant) {
        DfButtonVariant.Filled -> MaterialTheme.colorScheme.onPrimary
        DfButtonVariant.Tonal -> MaterialTheme.colorScheme.onSecondaryContainer
        DfButtonVariant.Outlined, DfButtonVariant.Text -> MaterialTheme.colorScheme.primary
    }
    val content: @Composable () -> Unit = {
        DfButtonContent(
            text = text,
            icon = icon,
            loading = loading,
            contentColor = contentColor,
        )
    }
    val sized: Modifier = modifier.defaultMinSize(minHeight = DfSizing.buttonHeight)

    when (variant) {
        DfButtonVariant.Filled -> Button(
            onClick = onClick,
            modifier = sized,
            enabled = interactive,
            content = { content() },
        )

        DfButtonVariant.Tonal -> FilledTonalButton(
            onClick = onClick,
            modifier = sized,
            enabled = interactive,
            content = { content() },
        )

        DfButtonVariant.Outlined -> OutlinedButton(
            onClick = onClick,
            modifier = sized,
            enabled = interactive,
            content = { content() },
        )

        DfButtonVariant.Text -> TextButton(
            onClick = onClick,
            modifier = modifier.defaultMinSize(minHeight = DfSizing.minTouchTarget),
            enabled = interactive,
            content = { content() },
        )
    }
}

@Composable
private fun DfButtonContent(
    text: String,
    icon: ImageVector?,
    loading: Boolean,
    contentColor: Color,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(DfSizing.iconGap),
    ) {
        when {
            loading -> CircularProgressIndicator(
                modifier = Modifier.size(18.dp),
                color = LocalContentColor.current,
                strokeWidth = 2.dp,
            )

            icon != null -> Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(DfSizing.smallIcon),
                tint = contentColor,
            )
        }
        Text(text = text, style = MaterialTheme.typography.labelLarge)
    }
}

/**
 * Destructive / irreversible action. Kept separate so a token spend or a stop is never styled
 * like a neutral confirm.
 */
@Composable
fun DfDestructiveButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    loading: Boolean = false,
) {
    Button(
        onClick = onClick,
        modifier = modifier.defaultMinSize(minHeight = DfSizing.buttonHeight),
        enabled = enabled && !loading,
        colors = ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.errorContainer,
            contentColor = MaterialTheme.colorScheme.onErrorContainer,
        ),
    ) {
        DfButtonContent(
            text = text,
            icon = null,
            loading = loading,
            contentColor = MaterialTheme.colorScheme.onErrorContainer,
        )
    }
}

/** Pill-shaped FAB for the two primary entries on Home. */
@Composable
fun DfExtendedFab(
    text: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    ExtendedFloatingActionButton(
        onClick = onClick,
        modifier = modifier.defaultMinSize(minHeight = DfSizing.buttonHeight),
        icon = { Icon(icon, contentDescription = null) },
        text = { Text(text, style = MaterialTheme.typography.labelLarge) },
    )
}

/** Icon-only action with a guaranteed 48dp touch target. */
@Composable
fun DfIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    tint: Color = MaterialTheme.colorScheme.onSurfaceVariant,
) {
    IconButton(
        onClick = onClick,
        modifier = modifier.size(DfSizing.iconButton),
        enabled = enabled,
    ) {
        Icon(icon, contentDescription = contentDescription, tint = tint)
    }
}
