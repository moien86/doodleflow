package com.doodleflow.feature.overlay.ui

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas as BitmapCanvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import com.doodleflow.core.designsystem.component.DrawingStroke
import com.doodleflow.core.model.DrawingPlacement
import com.doodleflow.core.model.ProcessedDrawing
import kotlin.math.ceil
import kotlin.math.floor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * The strokes of [drawing] where a run at [placement] would put them; this composable must cover the screen.
 * A drawing can have thousands of strokes, so a finger moves a picture of them, which is drawn anew, sharp and with
 * the right line width, as soon as the finger rests.
 */
@Composable
internal fun PlacedDrawing(drawing: ProcessedDrawing, placement: DrawingPlacement, modifier: Modifier = Modifier) {
    var picture by remember(drawing) { mutableStateOf<PlacedPicture?>(null) }
    LaunchedEffect(drawing, placement) {
        if (picture != null) delay(REST_MILLIS)
        picture = withContext(Dispatchers.Default) { PlacedPicture.of(drawing, placement) }
    }
    Canvas(modifier) { picture?.let { draw(it, placement) } }
}

private const val REST_MILLIS = 120L

internal class PlacedPicture(val image: ImageBitmap, val topLeft: Offset, val placement: DrawingPlacement) {
    companion object {
        fun of(drawing: ProcessedDrawing, placement: DrawingPlacement): PlacedPicture {
            val side = maxOf(placement.width, placement.height)
            val margin = drawing.paths.maxOfOrNull { DrawingStroke.width(drawing, it, side) } ?: 0f
            val left = floor(placement.centerX - placement.outerWidth / 2 - margin)
            val top = floor(placement.centerY - placement.outerHeight / 2 - margin)
            val image = ImageBitmap(
                ceil(placement.outerWidth + 2 * margin).toInt() + 1,
                ceil(placement.outerHeight + 2 * margin).toInt() + 1,
            )
            val size = Size(image.width.toFloat(), image.height.toFloat())
            CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, BitmapCanvas(image), size) {
                for (path in drawing.paths) {
                    val line = Path()
                    path.points.forEachIndexed { index, point ->
                        val x = placement.screenX(point.x, point.y) - left
                        val y = placement.screenY(point.x, point.y) - top
                        if (index == 0) line.moveTo(x, y) else line.lineTo(x, y)
                    }
                    val width = DrawingStroke.width(drawing, path, side).coerceAtLeast(1f)
                    drawPath(line, Color(DrawingStroke.color(drawing, path)), style = Stroke(width, cap = StrokeCap.Round, join = StrokeJoin.Round))
                }
            }
            return PlacedPicture(image, Offset(left, top), placement)
        }
    }
}

/** Moves [picture] from the placement it was made for to [now]. */
private fun DrawScope.draw(picture: PlacedPicture, now: DrawingPlacement) {
    val before = picture.placement
    if (before == now) return drawImage(picture.image, picture.topLeft)
    withTransform({
        translate(now.centerX, now.centerY)
        rotate(now.rotationDegrees, Offset.Zero)
        scale(now.width / before.width, now.height / before.height, Offset.Zero)
        rotate(-before.rotationDegrees, Offset.Zero)
        translate(-before.centerX, -before.centerY)
    }) { drawImage(picture.image, picture.topLeft) }
}
