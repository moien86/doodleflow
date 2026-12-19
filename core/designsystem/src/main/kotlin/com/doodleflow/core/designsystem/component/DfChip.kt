package com.doodleflow.core.designsystem.component

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.doodleflow.core.designsystem.theme.DfRadii
import com.doodleflow.core.designsystem.theme.DfSizing
import com.doodleflow.core.designsystem.theme.DfSpacing
import com.doodleflow.core.designsystem.theme.doodleFlowExtended

/** Semantic tone for status surfaces. The only way screens express "good / caution / blocked". */
enum class DfTone { Neutral, Brand, Success, Warning, Error, Token }

/** Resolves a [DfTone] to a container/content pair from the active theme. */
@Composable
fun DfTone.colors(): Pair<Color, Color> = when (this) {
    DfTone.Neutral -> MaterialTheme.colorScheme.surfaceContainerHigh to MaterialTheme.colorScheme.onSurfaceVariant
    DfTone.Brand -> MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer
    DfTone.Success -> MaterialTheme.doodleFlowExtended.successContainer to MaterialTheme.doodleFlowExtended.onSuccessContainer
    DfTone.Warning -> MaterialTheme.doodleFlowExtended.warningContainer to MaterialTheme.doodleFlowExtended.onWarningContainer
    DfTone.Error -> MaterialTheme.colorScheme.errorContainer to MaterialTheme.colorScheme.onErrorContainer
    DfTone.Token -> MaterialTheme.doodleFlowExtended.tokenContainer to MaterialTheme.doodleFlowExtended.onTokenContainer
}

/**
 * Compact, non-interactive label for metadata (complexity tier, cost, permission state).
 * Hand-built rather than using Material 3 chips because those are still experimental in the
 * pinned Compose BOM, and this shape is all the app needs.
 */
@Composable
fun DfStatusChip(
    label: String,
    modifier: Modifier = Modifier,
    tone: DfTone = DfTone.Neutral,
    icon: ImageVector? = null,
) {
    val (container, content) = tone.colors()
    Row(
        modifier = modifier
            .background(container, RoundedCornerShape(DfRadii.pill()))
            .padding(horizontal = DfSpacing.md, vertical = DfSpacing.xs)
            .defaultMinSize(minHeight = 24.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(DfSpacing.xs),
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(14.dp),
                tint = content,
            )
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = content,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Single-select filter pill used for categories, complexity and speed pickers. */
@Composable
fun DfSelectableChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    tone: DfTone = DfTone.Brand,
) {
    val (container, content) = if (selected) tone.colors() else MaterialTheme.colorScheme.surfaceContainerHigh to
        MaterialTheme.colorScheme.onSurfaceVariant
    val border = if (selected) {
        BorderStroke(0.dp, Color.Transparent)
    } else {
        BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    }

    Box(
        modifier = modifier
            .defaultMinSize(minHeight = DfSizing.minTouchTarget)
            .background(
                color = if (enabled || selected) container else container.copy(alpha = 0.4f),
                shape = RoundedCornerShape(DfRadii.pill()),
            )
            .border(border, RoundedCornerShape(DfRadii.pill()))
            .selectable(selected = selected, enabled = enabled, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = DfSpacing.lg, vertical = DfSpacing.sm),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = if (enabled || selected) content else content.copy(alpha = 0.4f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * Token amount display. Rendered wherever a cost or balance appears so the amber "token" meaning
 * stays distinct from success and error everywhere in the app.
 */
@Composable
fun DfTokenBadge(
    amount: Int?,
    modifier: Modifier = Modifier,
    label: String? = null,
    tone: DfTone = DfTone.Token,
    insufficient: Boolean = false,
) {
    val resolved = if (insufficient) DfTone.Error else tone
    val (container, content) = resolved.colors()

    Row(
        modifier = modifier
            .background(container, RoundedCornerShape(DfRadii.pill()))
            .padding(horizontal = DfSpacing.md, vertical = DfSpacing.xs)
            .semantics {
                contentDescription = buildString {
                    if (!label.isNullOrBlank()) append(label).append(": ")
                    append(if (amount == null) "cost unknown" else "$amount tokens")
                }
            },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(DfSpacing.xs),
    ) {
        Box(
            modifier = Modifier
                .size(10.dp)
                .background(content.copy(alpha = 0.9f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Box(Modifier.size(4.dp).background(container, CircleShape))
        }
        if (!label.isNullOrBlank()) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = content,
            )
        }
        Text(
            text = amount?.toString() ?: "—",
            style = MaterialTheme.typography.labelLarge,
            color = content,
        )
        if (amount != null) {
            Text(
                text = "tokens",
                style = MaterialTheme.typography.labelMedium,
                color = content,
            )
        }
    }
}

/** Small solid dot, used next to permission and calibration rows. */
@Composable
fun DfToneDot(
    tone: DfTone,
    modifier: Modifier = Modifier,
) {
    val (_, content) = tone.colors()
    Box(
        modifier = modifier
            .size(10.dp)
            .background(content, CircleShape),
    )
}
