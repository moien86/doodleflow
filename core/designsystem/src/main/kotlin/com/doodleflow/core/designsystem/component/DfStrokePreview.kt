package com.doodleflow.core.designsystem.component

import androidx.compose.foundation.Canvas
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * One stroke in NORMALIZED drawing space (0..1 on both axes), matching the coordinate convention
 * in `docs/ARCHITECTURE_CONTRACT.md` section 1.
 *
 * `:core:designsystem` is forbidden from depending on `:core:model`, so feature modules map
 * `DrawingPath` onto this type rather than the design system importing a domain model.
 */
data class DfStroke(
    val points: List<Offset>,
    val colorIndex: Int = 0,
    val widthIndex: Int = 0,
)

private val DefaultStrokeWidths = listOf(1.5.dp, 2.5.dp, 4.dp, 6.dp)

/**
 * Renders stroke geometry directly on a Canvas. This is how templates are previewed: there are no
 * thumbnail bitmaps and no image-loading library in the project, and the stroke data *is* the
 * asset, so a preview is exact rather than approximate.
 *
 * [visibleStrokeCount] draws only the first N strokes — pass `DrawingProgress.completedPaths` to
 * show live execution progress without running an animation.
 */
@Composable
fun DfStrokePreview(
    strokes: List<DfStroke>,
    modifier: Modifier = Modifier,
    palette: List<Color> = emptyList(),
    strokeWidths: List<Dp> = DefaultStrokeWidths,
    visibleStrokeCount: Int? = null,
    aspectRatio: Float = 1f,
    background: Color = MaterialTheme.colorScheme.surfaceContainerLow,
    contentDescription: String? = null,
) {
    val colors = if (palette.isNotEmpty()) palette else listOf(MaterialTheme.colorScheme.onSurface)
    val widthsPx = with(LocalDensity.current) { strokeWidths.map { it.toPx() } }
    val semanticModifier = if (contentDescription != null) {
        Modifier.semantics { this.contentDescription = contentDescription }
    } else {
        Modifier
    }

    Canvas(modifier = modifier.then(semanticModifier)) {
        drawRect(color = background)
        if (strokes.isEmpty()) return@Canvas

        val area = fittedArea(size, aspectRatio)
        val limit = (visibleStrokeCount ?: strokes.size).coerceIn(0, strokes.size)

        for (index in 0 until limit) {
            val stroke = strokes[index]
            val points = stroke.points
            if (points.isEmpty()) continue

            val color = colors[mod(stroke.colorIndex, colors.size)]
            val width = widthsPx[mod(stroke.widthIndex, widthsPx.size)]

            if (points.size == 1) {
                drawCircle(color = color, radius = width / 2f, center = map(points[0], area))
                continue
            }

            val path = Path()
            val first = map(points.first(), area)
            path.moveTo(first.x, first.y)
            for (i in 1 until points.size) {
                val p = map(points[i], area)
                path.lineTo(p.x, p.y)
            }
            drawPath(
                path = path,
                color = color,
                style = Stroke(width = width, cap = StrokeCap.Round, join = StrokeJoin.Round),
            )
        }
    }
}

private class FittedArea(val left: Float, val top: Float, val width: Float, val height: Float)

/** Centred drawing area preserving [aspectRatio] (width / height) inside the canvas. */
private fun fittedArea(canvasSize: Size, aspectRatio: Float): FittedArea {
    val safeRatio = if (aspectRatio.isFinite() && aspectRatio > 0f) aspectRatio else 1f
    val width = minOf(canvasSize.width, canvasSize.height * safeRatio)
    val height = width / safeRatio
    return FittedArea(
        left = (canvasSize.width - width) / 2f,
        top = (canvasSize.height - height) / 2f,
        width = width,
        height = height,
    )
}

private fun map(point: Offset, area: FittedArea): Offset =
    Offset(area.left + point.x * area.width, area.top + point.y * area.height)

private fun mod(value: Int, size: Int): Int = ((value % size) + size) % size

