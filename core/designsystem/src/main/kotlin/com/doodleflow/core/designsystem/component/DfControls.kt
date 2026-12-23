package com.doodleflow.core.designsystem.component

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.doodleflow.core.designsystem.theme.DfIcons
import com.doodleflow.core.designsystem.theme.dfColors

enum class DfButtonStyle {
    /** Brand gradient. At most one per screen. */
    PRIMARY,

    /** Tinted outline. */
    SECONDARY,

    /** Label only. */
    TEXT,
}

@Composable
fun DfButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    style: DfButtonStyle = DfButtonStyle.PRIMARY,
    icon: ImageVector? = null,
    enabled: Boolean = true,
) {
    val shape = RoundedCornerShape(18.dp)
    val scheme = MaterialTheme.colorScheme
    val contentColor = when (style) {
        DfButtonStyle.PRIMARY -> Color.White
        DfButtonStyle.SECONDARY -> scheme.onSecondaryContainer
        DfButtonStyle.TEXT -> scheme.secondary
    }
    val decorated = when (style) {
        DfButtonStyle.PRIMARY -> Modifier.background(MaterialTheme.dfColors.brand, shape)
        DfButtonStyle.SECONDARY -> Modifier
            .background(scheme.secondaryContainer, shape)
            .border(1.dp, scheme.secondary.copy(alpha = 0.35f), shape)
        DfButtonStyle.TEXT -> Modifier
    }
    Row(
        modifier = modifier
            .alpha(if (enabled) 1f else 0.45f)
            .heightIn(min = if (style == DfButtonStyle.TEXT) 48.dp else 54.dp)
            .clip(shape)
            .then(decorated)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp), tint = contentColor)
        Text(text, style = MaterialTheme.typography.labelLarge, color = contentColor, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
fun DfIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = LocalContentColor.current,
) {
    IconButton(onClick = onClick, modifier = modifier) { Icon(icon, contentDescription, tint = tint) }
}

/** Single-choice filter pill. */
@Composable
fun DfChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    role: Role = Role.RadioButton,
) {
    val scheme = MaterialTheme.colorScheme
    Box(
        modifier = modifier
            .clip(CircleShape)
            .background(if (selected) scheme.primary else scheme.surfaceContainerHigh)
            .selectable(selected = selected, role = role, onClick = onClick)
            .defaultMinSize(minWidth = 56.dp, minHeight = 48.dp)
            .padding(horizontal = 18.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            style = MaterialTheme.typography.labelMedium,
            color = if (selected) scheme.onPrimary else scheme.onSurface,
        )
    }
}

@Composable
fun DfCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    shape: Shape = MaterialTheme.shapes.medium,
    content: @Composable () -> Unit,
) {
    val color = MaterialTheme.colorScheme.surfaceContainerLow
    val border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    if (onClick == null) {
        Surface(modifier, shape, color, border = border, content = content)
    } else {
        Surface(onClick, modifier, shape = shape, color = color, border = border, content = content)
    }
}

/** Screen header: optional back arrow, title, trailing actions. */
@Composable
fun DfTopBar(
    title: String,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 60.dp)
            .padding(start = if (onBack == null) 20.dp else 8.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onBack != null) DfIconButton(DfIcons.ArrowBack, "Back", onBack)
        Text(
            title,
            modifier = Modifier
                .weight(1f)
                .padding(start = if (onBack == null) 0.dp else 8.dp),
            style = if (onBack == null) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.titleLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        actions()
    }
}

@Composable
fun DfSectionHeader(title: String, modifier: Modifier = Modifier, actionLabel: String? = null, onAction: () -> Unit = {}) {
    Row(modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
        if (actionLabel != null) {
            Row(
                Modifier
                    .clip(MaterialTheme.shapes.small)
                    .clickable(role = Role.Button, onClick = onAction)
                    .heightIn(min = 48.dp)
                    .padding(horizontal = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(actionLabel, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.secondary)
                Icon(DfIcons.ArrowRight, null, Modifier.size(14.dp), tint = MaterialTheme.colorScheme.secondary)
            }
        }
    }
}

/** Gold token coin. Decorative: the number next to it carries the meaning. */
@Composable
fun DfCoin(modifier: Modifier = Modifier) {
    val gold = MaterialTheme.dfColors.gold
    Box(modifier.size(18.dp).background(Color(0xFFE08A12), CircleShape), contentAlignment = Alignment.Center) {
        Box(Modifier.size(14.dp).background(gold, CircleShape), contentAlignment = Alignment.Center) {
            Box(Modifier.size(7.dp).border(1.5.dp, SolidColor(Color(0xFFFFE7B0)), CircleShape))
        }
    }
}

/** True in builds that do not charge tokens: prices read "Free" and the balance is endless. */
val LocalUnlimitedTokens = staticCompositionLocalOf { false }

/** A price. */
@Composable
fun DfTokenAmount(amount: Int, modifier: Modifier = Modifier) {
    val free = LocalUnlimitedTokens.current
    CoinLabel(if (free) "Free" else "$amount", if (free) "Free" else "$amount tokens", modifier, large = false)
}

/** What the user has; null while it is loading. */
@Composable
fun DfTokenBalance(balance: Int?, modifier: Modifier = Modifier, large: Boolean = false) {
    if (LocalUnlimitedTokens.current) CoinLabel("∞", "Unlimited tokens", modifier, large)
    else CoinLabel(balance?.toString() ?: "–", "${balance ?: "Unknown"} tokens", modifier, large)
}

@Composable
private fun CoinLabel(text: String, description: String, modifier: Modifier, large: Boolean) {
    Row(
        modifier.semantics(mergeDescendants = true) { contentDescription = description },
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        DfCoin()
        Text(text, style = if (large) MaterialTheme.typography.titleLarge else MaterialTheme.typography.labelMedium)
    }
}

/** Four bars, the first [level] of them filled. */
@Composable
fun DfDetailBars(level: Int, modifier: Modifier = Modifier) {
    val on = MaterialTheme.colorScheme.secondary
    Row(
        modifier.semantics { contentDescription = "Detail $level of 4" },
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        repeat(4) { i ->
            Box(
                Modifier
                    .size(width = 6.dp, height = (5 + i).dp)
                    .background(if (i < level) on else on.copy(alpha = 0.25f), RoundedCornerShape(1.5.dp)),
            )
        }
    }
}
