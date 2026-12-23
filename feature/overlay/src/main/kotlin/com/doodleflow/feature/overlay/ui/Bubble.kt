package com.doodleflow.feature.overlay.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.doodleflow.core.designsystem.theme.DfIcons
import com.doodleflow.core.designsystem.theme.dfColors
import com.doodleflow.feature.overlay.session.BubblePlacement

internal const val BUBBLE_DP = 52
internal const val FAN_RADIUS_DP = 104
private val ActionSize = 48.dp

internal class BubbleAction(val label: String, val icon: ImageVector, val isMain: Boolean = false, val onClick: () -> Unit)

/** The resting bubble. Its window handles touches, because the window itself moves while dragging. */
@Composable
internal fun Bubble() {
    BubbleFace(Modifier.fillMaxSize().padding(4.dp).alpha(0.88f))
}

@Composable
private fun BubbleFace(modifier: Modifier) {
    Box(
        modifier
            .shadow(4.dp, CircleShape)
            .background(MaterialTheme.dfColors.brand, CircleShape)
            .border(1.5.dp, Color.White, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(DfIcons.Pen, null, Modifier.size(20.dp), tint = Color.White)
    }
}

/** Full-screen: the actions around the opened bubble. A tap anywhere else folds them away. */
@Composable
internal fun BubbleMenu(centre: IntOffset, onRight: Boolean, actions: List<BubbleAction>, onDismiss: () -> Unit) {
    val radius = with(LocalDensity.current) { FAN_RADIUS_DP.dp.toPx() }
    // Everything here is placed relative to a physical screen edge, whatever direction the language is written in.
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        MenuContent(centre, onRight, radius, actions, onDismiss)
    }
}

@Composable
private fun MenuContent(centre: IntOffset, onRight: Boolean, radius: Float, actions: List<BubbleAction>, onDismiss: () -> Unit) {
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f)).pointerInput(Unit) { detectTapGestures { onDismiss() } }) {
        Box(
            Modifier
                .centredOn(centre)
                .size(BUBBLE_DP.dp)
                .clip(CircleShape)
                .clickable(onClickLabel = "Close menu", role = Role.Button, onClick = onDismiss),
        ) { BubbleFace(Modifier.fillMaxSize().padding(4.dp)) }
        actions.zip(BubblePlacement.fan(actions.size, radius, onRight)).forEach { (action, offset) ->
            val button = IntOffset(centre.x + offset.first.toInt(), centre.y + offset.second.toInt())
            FanAction(action, onRight, Modifier.besides(button, onRight))
        }
    }
}

@Composable
private fun FanAction(action: BubbleAction, labelOnLeft: Boolean, modifier: Modifier) {
    val scheme = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    Row(
        // The label is part of the button: a bigger target, and one thing for a screen reader.
        modifier.clickable(interaction, indication = null, role = Role.Button, onClick = action.onClick),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val label = @Composable { Text(action.label, color = Color.White, style = MaterialTheme.typography.titleSmall, maxLines = 1) }
        if (labelOnLeft) label()
        Box(
            Modifier
                .size(ActionSize)
                .shadow(4.dp, CircleShape)
                .background(if (action.isMain) scheme.primary else scheme.surfaceContainer, CircleShape)
                .clip(CircleShape)
                .indication(interaction, ripple()),
            contentAlignment = Alignment.Center,
        ) {
            Icon(action.icon, null, Modifier.size(22.dp), tint = if (action.isMain) scheme.onPrimary else scheme.onSurface)
        }
        if (!labelOnLeft) label()
    }
}

private fun Modifier.centredOn(point: IntOffset) = layout { measurable, constraints ->
    val item = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0))
    layout(constraints.maxWidth, constraints.maxHeight) { item.place(point.x - item.width / 2, point.y - item.height / 2) }
}

/** Places a button-with-label so that the round button, not the label, is centred on [button]. */
private fun Modifier.besides(button: IntOffset, labelOnLeft: Boolean) = layout { measurable, constraints ->
    val item = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0))
    val half = ActionSize.roundToPx() / 2
    layout(constraints.maxWidth, constraints.maxHeight) {
        item.place(if (labelOnLeft) button.x + half - item.width else button.x - half, button.y - item.height / 2)
    }
}
