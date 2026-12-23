package com.doodleflow.feature.overlay.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateRotation
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.doodleflow.core.designsystem.component.DfButton
import com.doodleflow.core.designsystem.component.DfButtonStyle
import com.doodleflow.core.designsystem.component.DfChip
import com.doodleflow.core.designsystem.theme.DfIcons
import com.doodleflow.core.model.DrawingPlacement
import com.doodleflow.feature.overlay.session.Grip
import com.doodleflow.feature.overlay.session.OverlayStage
import com.doodleflow.feature.overlay.session.PlacementFrame
import com.doodleflow.feature.overlay.session.gripAt
import kotlin.math.roundToInt

private val GRIP_SIZE = 36.dp
private val GRIP_REACH = 28.dp

/** Full-screen: the user moves, resizes, turns and stretches the drawing on the canvas. */
@Composable
internal fun PlacementOverlay(
    stage: OverlayStage.Placing,
    onCancel: () -> Unit,
    onTools: (DrawingPlacement) -> Unit,
    onStart: (DrawingPlacement) -> Unit,
) {
    var size by remember { mutableStateOf(IntSize.Zero) }
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.18f)).onSizeChanged { size = it }) {
        if (size != IntSize.Zero) PlacementContent(stage, size, onCancel, onTools, onStart)
    }
}

@Composable
private fun PlacementContent(
    stage: OverlayStage.Placing,
    size: IntSize,
    onCancel: () -> Unit,
    onTools: (DrawingPlacement) -> Unit,
    onStart: (DrawingPlacement) -> Unit,
) {
    val initial = remember(size) { PlacementFrame.initial(stage.drawing.aspectRatio, size.width, size.height) }
    var frame by remember(size) {
        mutableStateOf(stage.placement?.let { PlacementFrame.of(it, size.width, size.height) } ?: initial)
    }
    var stretch by remember { mutableStateOf(false) }
    var isAdjusting by remember { mutableStateOf(false) }
    val placement = frame.placement

    // Handles in the middle of a short side would cover the ones at the corners.
    val roomy = with(LocalDensity.current) { (GRIP_SIZE * 3).toPx() }
    val grips = buildList {
        add(Grip.ROTATE)
        add(Grip.RESIZE)
        if (stretch && placement.height >= roomy) add(Grip.WIDTH)
        if (stretch && placement.width >= roomy) add(Grip.HEIGHT)
    }
    val currentGrips by rememberUpdatedState(grips)

    Paper(placement)
    PlacedDrawing(stage.drawing, placement, Modifier.fillMaxSize())
    for (grip in grips) GripHandle(grip, placement)
    if (isAdjusting && placement.rotationDegrees != 0f) Angle(placement)
    Box(
        Modifier.fillMaxSize().pointerInput(size) {
            detectPlacing(
                frame = { frame },
                grips = { currentGrips },
                stretch = { stretch },
                onAdjusting = { isAdjusting = it },
                onChange = { frame = it },
            )
        },
    )

    // Keep the panel on the side with more room, and see through it while a finger is at work.
    val panelOnTop = placement.centerY > size.height / 2f
    val alpha by animateFloatAsState(if (isAdjusting) 0.3f else 1f, label = "panel")
    Box(Modifier.fillMaxSize()) {
        Panel(
            Modifier
                .align(if (panelOnTop) Alignment.TopCenter else Alignment.BottomCenter)
                .padding(horizontal = 16.dp, vertical = 52.dp)
                .widthIn(max = 420.dp)
                .alpha(alpha),
        ) {
            Text(
                stage.message ?: "Drag to move. Pinch to resize and twist to rotate, or pull the handles.",
                style = MaterialTheme.typography.bodyMedium,
                color = if (stage.message == null) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.error,
            )
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                DfButton("Turn 90°", { frame = frame.turnedByQuarter() }, style = DfButtonStyle.TEXT, icon = DfIcons.Rotate)
                DfChip("Stretch", stretch, { stretch = !stretch }, role = Role.Switch)
                DfButton("Reset", { frame = initial }, style = DfButtonStyle.TEXT)
            }
            if (stage.tools.isNotEmpty()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        if (stage.hasTools) "DoodleFlow will switch colors and brushes for you."
                        else "Optional: show DoodleFlow where the colors and brushes are. Otherwise it uses the current one.",
                        Modifier.weight(1f),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    DfButton(
                        if (stage.hasTools) "Change" else "Set tools",
                        { onTools(frame.placement) },
                        style = DfButtonStyle.TEXT,
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                DfButton("Cancel", onCancel, Modifier.weight(1f), DfButtonStyle.SECONDARY)
                DfButton("Start", { onStart(frame.placement) }, Modifier.weight(1f), icon = DfIcons.Play)
            }
        }
    }
}

/**
 * One finger on a handle pulls it; any other fingers move, resize and turn the drawing together. Listens on the whole
 * screen, because positions inside a handle would shift as the handle follows the finger.
 */
private suspend fun PointerInputScope.detectPlacing(
    frame: () -> PlacementFrame,
    grips: () -> List<Grip>,
    stretch: () -> Boolean,
    onAdjusting: (Boolean) -> Unit,
    onChange: (PlacementFrame) -> Unit,
) = awaitEachGesture {
    val down = awaitFirstDown()
    val begin = frame().settled()
    val grip = begin.placement.gripAt(down.position.x, down.position.y, GRIP_REACH.toPx(), grips())
    onChange(begin)
    try {
        do {
            val event = awaitPointerEvent()
            if (event.changes.any { it.positionChanged() }) {
                onAdjusting(true)
                if (grip != null) {
                    event.changes.firstOrNull { it.id == down.id }?.position?.let { to ->
                        onChange(begin.pulled(grip, down.position.x, down.position.y, to.x, to.y, stretch()))
                    }
                } else {
                    val centroid = event.calculateCentroid(useCurrent = false)
                    val pan = event.calculatePan()
                    if (centroid.isSpecified) {
                        onChange(
                            frame().transformedBy(
                                centroid.x, centroid.y, pan.x, pan.y, event.calculateZoom(), event.calculateRotation(),
                            ),
                        )
                    }
                }
                event.changes.forEach { it.consume() }
            }
        } while (event.changes.any { it.pressed })
    } finally {
        onChange(frame().settled())
        onAdjusting(false)
    }
}

@Composable
private fun Paper(placement: DrawingPlacement) {
    val border = MaterialTheme.colorScheme.primary
    Canvas(Modifier.fillMaxSize()) {
        val outline = Path().apply {
            moveTo(placement.screenX(0f, 0f), placement.screenY(0f, 0f))
            lineTo(placement.screenX(1f, 0f), placement.screenY(1f, 0f))
            lineTo(placement.screenX(1f, 1f), placement.screenY(1f, 1f))
            lineTo(placement.screenX(0f, 1f), placement.screenY(0f, 1f))
            close()
        }
        drawPath(outline, Color.White.copy(alpha = 0.45f))
        drawPath(outline, border, style = Stroke(2.dp.toPx()))
    }
}

/** Centres its content on a point of the drawing. */
private fun Modifier.at(placement: DrawingPlacement, x: Float, y: Float, sizePx: Float) = offset {
    IntOffset((placement.screenX(x, y) - sizePx / 2).roundToInt(), (placement.screenY(x, y) - sizePx / 2).roundToInt())
}

@Composable
private fun GripHandle(grip: Grip, placement: DrawingPlacement) {
    val sizePx = with(LocalDensity.current) { GRIP_SIZE.toPx() }
    val (icon, description) = when (grip) {
        Grip.ROTATE -> DfIcons.Rotate to "Rotate"
        Grip.RESIZE -> DfIcons.Resize to "Resize"
        Grip.WIDTH -> DfIcons.Width to "Change width"
        Grip.HEIGHT -> DfIcons.Height to "Change height"
    }
    Box(
        Modifier.at(placement, grip.x, grip.y, sizePx).size(GRIP_SIZE).background(MaterialTheme.colorScheme.primary, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            icon,
            description,
            Modifier.size(18.dp).rotate(placement.rotationDegrees),
            tint = MaterialTheme.colorScheme.onPrimary,
        )
    }
}

@Composable
private fun Angle(placement: DrawingPlacement) {
    val size = 64.dp
    Box(
        Modifier.at(placement, 0.5f, 0.5f, with(LocalDensity.current) { size.toPx() }).size(size),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            "${placement.rotationDegrees.roundToInt()}°",
            Modifier.background(MaterialTheme.colorScheme.surfaceContainer, CircleShape).padding(horizontal = 12.dp, vertical = 4.dp),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
        )
    }
}
