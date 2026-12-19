package com.doodleflow.core.designsystem.component

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.doodleflow.core.designsystem.theme.DfSizing
import com.doodleflow.core.designsystem.theme.DfSpacing

/** Full-screen loading state. Announced as a polite live region so TalkBack reads it once. */
@Composable
fun DfLoadingScreen(
    modifier: Modifier = Modifier,
    label: String = "Loading",
) {
    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
            modifier = Modifier
                .semantics { liveRegion = LiveRegionMode.Polite }
                .padding(DfSpacing.xl),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(DfSpacing.md),
        ) {
            CircularProgressIndicator(modifier = Modifier.size(36.dp), strokeWidth = 3.dp)
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** Inline spinner for a row or card refreshing while surrounding content stays visible. */
@Composable
fun DfInlineLoading(
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.primary,
) {
    CircularProgressIndicator(
        modifier = modifier.size(20.dp),
        strokeWidth = 2.dp,
        color = color,
    )
}

/**
 * Shared shape for the "nothing to show" cases. [DfEmptyState] deliberately does not look like an
 * error, so an empty library is not read as a failure.
 */
@Composable
fun DfMessageState(
    icon: ImageVector,
    title: String,
    modifier: Modifier = Modifier,
    message: String? = null,
    tone: DfTone = DfTone.Neutral,
    primaryActionLabel: String? = null,
    onPrimaryAction: (() -> Unit)? = null,
    secondaryActionLabel: String? = null,
    onSecondaryAction: (() -> Unit)? = null,
) {
    val (_, accent) = tone.colors()
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(DfSpacing.xxl),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(DfSpacing.md),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            modifier = Modifier.size(40.dp),
            tint = accent,
        )
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
        )
        if (!message.isNullOrBlank()) {
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
        if (primaryActionLabel != null && onPrimaryAction != null) {
            DfButton(
                text = primaryActionLabel,
                onClick = onPrimaryAction,
                modifier = Modifier.padding(top = DfSpacing.sm),
            )
        }
        if (secondaryActionLabel != null && onSecondaryAction != null) {
            DfButton(
                text = secondaryActionLabel,
                onClick = onSecondaryAction,
                variant = DfButtonVariant.Text,
            )
        }
    }
}

@Composable
fun DfEmptyState(
    icon: ImageVector,
    title: String,
    modifier: Modifier = Modifier,
    message: String? = null,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    DfMessageState(
        icon = icon,
        title = title,
        modifier = modifier,
        message = message,
        primaryActionLabel = actionLabel,
        onPrimaryAction = onAction,
    )
}

@Composable
fun DfErrorState(
    title: String,
    onRetry: (() -> Unit)?,
    modifier: Modifier = Modifier,
    message: String? = null,
    retryLabel: String = "Retry",
) {
    DfMessageState(
        icon = Icons.Filled.Warning,
        title = title,
        modifier = modifier,
        message = message,
        tone = DfTone.Error,
        primaryActionLabel = if (onRetry != null) retryLabel else null,
        onPrimaryAction = onRetry,
    )
}

/**
 * Non-fatal inline message. Content stays usable while the banner reports a degraded source,
 * matching the `Content.message` contract the ViewModels expose.
 */
@Composable
fun DfMessageBanner(
    message: String,
    modifier: Modifier = Modifier,
    tone: DfTone = DfTone.Warning,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    val (container, content) = tone.colors()
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .semantics { liveRegion = LiveRegionMode.Polite },
        color = container,
        contentColor = content,
        shape = MaterialTheme.shapes.medium,
    ) {
        Row(
            modifier = Modifier.padding(PaddingValues(DfSpacing.lg)),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(DfSpacing.md),
        ) {
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = content,
                modifier = Modifier.weight(1f),
            )
            if (actionLabel != null && onAction != null) {
                DfButton(
                    text = actionLabel,
                    onClick = onAction,
                    variant = DfButtonVariant.Text,
                )
            }
        }
    }
}

/** Fixed-height placeholder rows so a grid does not jump when real tiles arrive. */
@Composable
fun DfPlaceholderTile(
    modifier: Modifier = Modifier,
    lines: Int = 2,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(DfSpacing.xs),
        verticalArrangement = Arrangement.spacedBy(DfSpacing.sm),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .height(96.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            shape = MaterialTheme.shapes.medium,
            content = {},
        )
        repeat(lines) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(if (it == 0) 14.dp else 12.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                shape = MaterialTheme.shapes.extraSmall,
                content = {},
            )
        }
    }
}

/**
 * Determinate progress, for stroke-by-stroke execution where a count of completed work is known.
 * Announces itself as a progress-bar range so a screen reader reports the fraction, not just the text.
 */
@Composable
fun DfProgressBar(
    fraction: Float,
    modifier: Modifier = Modifier,
    label: String? = null,
) {
    val clamped = if (fraction.isFinite()) fraction.coerceIn(0f, 1f) else 0f
    Column(
        modifier = modifier.semantics { progressBarRangeInfo = ProgressBarRangeInfo(clamped, 0f..1f) },
        verticalArrangement = Arrangement.spacedBy(DfSpacing.xs),
    ) {
        LinearProgressIndicator(
            progress = { clamped },
            modifier = Modifier.fillMaxWidth(),
            color = MaterialTheme.colorScheme.primary,
            trackColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        )
        if (!label.isNullOrBlank()) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
