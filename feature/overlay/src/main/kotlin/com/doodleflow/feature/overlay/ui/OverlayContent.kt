package com.doodleflow.feature.overlay.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.doodleflow.core.designsystem.component.DfButton
import com.doodleflow.core.designsystem.component.DfButtonStyle
import com.doodleflow.core.designsystem.component.DfIconButton
import com.doodleflow.core.designsystem.component.label
import com.doodleflow.core.designsystem.theme.DfIcons
import com.doodleflow.core.model.DrawingFailure
import com.doodleflow.core.model.DrawingProgress
import com.doodleflow.core.model.ScreenPoint
import com.doodleflow.feature.overlay.session.ToolTarget

/** Full-screen: the next tap marks a tool of the app underneath. The tap itself does not reach that app. */
@Composable
internal fun CapturePrompt(target: ToolTarget, onPoint: (ScreenPoint) -> Unit, onSkip: () -> Unit, onCancel: () -> Unit) {
    Box(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.12f)).pointerInput(target) {
            detectTapGestures { onPoint(ScreenPoint(it.x.coerceAtLeast(0f), it.y.coerceAtLeast(0f))) }
        },
    ) {
        // In the middle, because toolbars sit at the edges.
        Panel(Modifier.align(Alignment.Center).padding(24.dp).widthIn(max = 320.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                if (target is ToolTarget.Swatch) {
                    Box(Modifier.size(28.dp).background(Color(target.color.argb), CircleShape))
                }
                Text(
                    when (target) {
                        is ToolTarget.Swatch -> "Tap the ${target.color.label} color in the other app"
                        ToolTarget.ThinBrush -> "Tap the thin end of the brush size slider"
                        ToolTarget.ThickBrush -> "Tap the thick end of the brush size slider"
                    },
                    style = MaterialTheme.typography.titleSmall,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                DfButton("Cancel", onCancel, Modifier.weight(1f), DfButtonStyle.TEXT)
                DfButton("Skip", onSkip, Modifier.weight(1f), DfButtonStyle.SECONDARY)
            }
        }
    }
}

/** The bar next to the canvas while drawing. */
@Composable
internal fun RunControls(
    progress: DrawingProgress,
    isStarted: Boolean,
    onTogglePause: () -> Unit,
    onStop: () -> Unit,
    onClose: () -> Unit,
) {
    // Until the engine has started, its progress still describes the previous run.
    val state = if (isStarted) progress.state else DrawingProgress.State.RUNNING
    val percent = if (isStarted && progress.totalPaths > 0) progress.completedPaths * 100 / progress.totalPaths else 0
    Surface(
        Modifier.fillMaxSize(),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        contentColor = MaterialTheme.colorScheme.onSurface,
    ) {
        Row(Modifier.fillMaxHeight().padding(start = 16.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                when (state) {
                    DrawingProgress.State.RUNNING -> "Drawing $percent%"
                    DrawingProgress.State.PAUSED -> "Paused $percent%"
                    DrawingProgress.State.COMPLETED -> "Finished"
                    DrawingProgress.State.FAILED -> when (progress.failure) {
                        DrawingFailure.DISPATCHER_UNAVAILABLE -> "Service stopped"
                        else -> "Could not draw"
                    }
                    DrawingProgress.State.STOPPED, DrawingProgress.State.IDLE -> "Stopped"
                },
                Modifier.weight(1f),
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (state == DrawingProgress.State.RUNNING || state == DrawingProgress.State.PAUSED) {
                val paused = state == DrawingProgress.State.PAUSED
                DfIconButton(if (paused) DfIcons.Play else DfIcons.Pause, if (paused) "Resume" else "Pause", onTogglePause)
                DfIconButton(DfIcons.Stop, "Stop", onStop)
            } else {
                DfIconButton(DfIcons.Close, "Close", onClose)
            }
        }
    }
}

@Composable
internal fun Panel(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Surface(
        // Swallow touches so they do not reach the drag or tap detectors behind the panel.
        modifier.pointerInput(Unit) { detectTapGestures {} },
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainer,
        contentColor = MaterialTheme.colorScheme.onSurface,
        shadowElevation = 6.dp,
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) { content() }
    }
}
