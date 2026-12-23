package com.doodleflow.core.designsystem.component

import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import com.doodleflow.core.model.ProcessedDrawing
import kotlin.coroutines.coroutineContext
import kotlin.math.roundToInt

/**
 * Draws [drawing] stroke by stroke within about [durationMillis]. When [drawing] is replaced by one that begins with
 * the same strokes, the pen simply goes on. Finished strokes are kept in a bitmap, so a frame costs as much as its new
 * strokes and not as much as the whole drawing.
 */
@Composable
fun DfLiveSketch(
    drawing: ProcessedDrawing?,
    durationMillis: Int,
    modifier: Modifier = Modifier,
    /** Replaces the ink of the drawing, for construction lines. */
    tint: Color? = null,
    /** Colour of the glow at the tip of the pen, or none. */
    penGlow: Color? = null,
    /** Called with each drawing whose strokes are all on the paper. */
    onComplete: (ProcessedDrawing) -> Unit = {},
) {
    val sheet = remember { SketchSheet() }
    var position by remember { mutableIntStateOf(0) }
    val complete by rememberUpdatedState(onComplete)
    LaunchedEffect(drawing) {
        if (drawing == null) return@LaunchedEffect
        val total = drawing.pointCount
        val from = position.coerceAtMost(total)
        val scale = coroutineContext[MotionDurationScale]?.scaleFactor ?: 1f
        val nanos = durationMillis * 1_000_000f * scale
        val start = withFrameNanos { it }
        while (position != total) {
            val elapsed = withFrameNanos { it } - start
            val fraction = if (nanos <= 0f) 1f else (elapsed / nanos).coerceAtMost(1f)
            position = from + ((total - from) * fraction).roundToInt()
        }
        complete(drawing)
    }
    Spacer(
        modifier.drawBehind {
            if (drawing != null && size.minDimension >= 1f) with(sheet) { show(drawing, position, tint, penGlow) }
        },
    )
}

private class SketchSheet {
    private var bitmap: ImageBitmap? = null
    private var painter: StrokePainter? = null
    private var shown: ProcessedDrawing? = null
    private var committed = 0
    private var committedPoints = 0

    fun DrawScope.show(drawing: ProcessedDrawing, position: Int, tint: Color?, glow: Color?) {
        val page = pageFor(drawing, size, density)
        val painter = checkNotNull(painter)
        val firstNew = committed
        while (committed < drawing.pathCount && committedPoints + drawing.paths[committed].points.size <= position) {
            committedPoints += drawing.paths[committed++].points.size
        }
        if (committed > firstNew) {
            CanvasDrawScope().draw(this, layoutDirection, Canvas(page), size) {
                for (i in firstNew until committed) with(painter) { stroke(drawing.paths[i], tint = tint) }
            }
        }
        drawImage(page)
        val current = drawing.paths.getOrNull(committed) ?: return
        val visible = position - committedPoints
        if (visible >= 2) with(painter) { stroke(current, visible, tint) }
        if (glow != null && position > 0) {
            val tip = painter.positionOf(current.points[(visible - 1).coerceIn(0, current.points.lastIndex)])
            drawCircle(glow.copy(alpha = 0.18f), 16f * density, tip)
            drawCircle(glow.copy(alpha = 0.45f), 8f * density, tip)
            drawCircle(glow, 3.5f * density, tip)
        }
    }

    private fun pageFor(drawing: ProcessedDrawing, area: Size, density: Float): ImageBitmap {
        val width = area.width.roundToInt()
        val height = area.height.roundToInt()
        val existing = bitmap
        val continues = existing != null && existing.width == width && existing.height == height && drawing.continues(shown)
        if (existing != null && shown === drawing && continues) return existing
        painter = StrokePainter(drawing, area, density)
        shown = drawing
        if (existing != null && continues) return existing
        committed = 0
        committedPoints = 0
        return ImageBitmap(width, height).also { bitmap = it }
    }

    private fun ProcessedDrawing.continues(earlier: ProcessedDrawing?): Boolean = earlier === this || earlier != null &&
        aspectRatio == earlier.aspectRatio && pathCount >= earlier.pathCount &&
        paths.subList(0, committed) == earlier.paths.subList(0, committed)
}
