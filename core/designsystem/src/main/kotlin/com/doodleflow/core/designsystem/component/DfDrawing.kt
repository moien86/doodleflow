package com.doodleflow.core.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.doodleflow.core.designsystem.theme.dfColors
import com.doodleflow.core.model.DrawingPath
import com.doodleflow.core.model.DrawingPoint
import com.doodleflow.core.model.DrawingTemplate
import com.doodleflow.core.model.InkColor
import com.doodleflow.core.model.ProcessedDrawing
import kotlin.math.roundToInt

/** Renders a drawing centred in the available space, keeping its aspect ratio. Has no background of its own. */
@Composable
fun DfDrawing(drawing: ProcessedDrawing, modifier: Modifier = Modifier, contentDescription: String? = null) {
    val semantics = if (contentDescription == null) Modifier else Modifier.semantics { this.contentDescription = contentDescription }
    Spacer(
        modifier.then(semantics).drawWithCache {
            val painter = StrokePainter(drawing, size, density)
            if (drawing.pathCount > MANY_STROKES && size.minDimension >= 1f) {
                // Thousands of strokes are too slow to draw again in every frame, for example while scrolling.
                val bitmap = ImageBitmap(size.width.roundToInt(), size.height.roundToInt())
                val scope = CanvasDrawScope()
                scope.draw(this, layoutDirection, Canvas(bitmap), size) {
                    for (path in drawing.paths) with(painter) { stroke(path) }
                }
                onDrawBehind { drawImage(bitmap) }
            } else {
                val strokes = drawing.paths.map { painter.prepare(it) }
                onDrawBehind { for (stroke in strokes) drawPath(stroke.path, stroke.color, style = stroke.style) }
            }
        },
    )
}

private const val MANY_STROKES = 500

internal class PreparedStroke(val path: Path, val color: Color, val style: Stroke)

/** Turns strokes of [drawing] into paths for an area of [area], fitted and centred. */
internal class StrokePainter(private val drawing: ProcessedDrawing, area: Size, density: Float) {
    private val width = minOf(area.width, area.height * drawing.aspectRatio)
    private val fitted = Size(width, width / drawing.aspectRatio)
    private val left = (area.width - fitted.width) / 2
    private val top = (area.height - fitted.height) / 2
    private val thinnest = density * if (drawing.isBlackAndWhite) 0.35f else 0.6f

    fun prepare(path: DrawingPath, pointCount: Int = path.points.size) = PreparedStroke(
        path.toComposePath(left, top, fitted, pointCount),
        Color(DrawingStroke.color(drawing, path)),
        Stroke(
            DrawingStroke.width(drawing, path, fitted.maxDimension).coerceAtLeast(thinnest),
            cap = StrokeCap.Round,
            join = StrokeJoin.Round,
        ),
    )

    /** Draws the first [pointCount] points of [path]. */
    fun DrawScope.stroke(path: DrawingPath, pointCount: Int = path.points.size, tint: Color? = null) {
        val stroke = prepare(path, pointCount)
        drawPath(stroke.path, tint ?: stroke.color, style = stroke.style)
    }

    fun positionOf(point: DrawingPoint) = Offset(left + point.x * fitted.width, top + point.y * fitted.height)
}

/** How strokes look on paper: relative to the drawing, so thumbnails, full previews and exports look alike. */
object DrawingStroke {
    fun width(drawing: ProcessedDrawing, path: DrawingPath, drawingSidePx: Float): Float = drawingSidePx *
        if (drawing.isBlackAndWhite) 0.0012f + 0.0013f * path.brushSizeIndex else 0.0025f + 0.0019f * path.brushSizeIndex

    fun color(drawing: ProcessedDrawing, path: DrawingPath): Int =
        if (drawing.isBlackAndWhite) 0xFF000000.toInt() else InkColor.of(path.colorIndex).argb
}

/** Curves through segment midpoints, which rounds the corners of a simplified polyline. */
private fun DrawingPath.toComposePath(left: Float, top: Float, size: Size, pointCount: Int): Path = Path().apply {
    val last = pointCount.coerceIn(1, points.size) - 1
    fun x(i: Int) = left + points[i].x * size.width
    fun y(i: Int) = top + points[i].y * size.height
    moveTo(x(0), y(0))
    for (i in 1 until last) {
        quadraticTo(x(i), y(i), (x(i) + x(i + 1)) / 2, (y(i) + y(i + 1)) / 2)
    }
    lineTo(x(last), y(last))
}

/** Drawing on its paper background, the way it appears on cards. Shows blank paper while [drawing] is null. */
@Composable
fun DfPaper(drawing: ProcessedDrawing?, modifier: Modifier = Modifier, contentDescription: String? = null) {
    Box(modifier.clip(RoundedCornerShape(12.dp)).background(paperFor(drawing))) {
        if (drawing != null) DfDrawing(drawing, Modifier.fillMaxSize().padding(8.dp), contentDescription)
    }
}

/** A black-and-white drawing gets pure white, everything else the warm paper of the app. */
@Composable
fun paperFor(drawing: ProcessedDrawing?): Color =
    if (drawing?.isBlackAndWhite == true) Color.White else MaterialTheme.dfColors.paper

/** Catalogue card shared by Home and Explore. */
@Composable
fun DfTemplateCard(
    template: DrawingTemplate,
    categoryLabel: String,
    cost: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    DfCard(modifier, onClick) {
        Box {
            Column(Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                DfPaper(template.drawing, Modifier.fillMaxWidth().aspectRatio(1.12f))
                Column(Modifier.padding(horizontal = 4.dp)) {
                    Text(template.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        categoryLabel,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 2.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    DfTokenAmount(cost)
                    DfDetailBars(template.complexity.ordinal + 1)
                }
            }
            if (template.isPremium) {
                DfPremiumBadge(Modifier.align(Alignment.TopEnd), RoundedCornerShape(topEnd = 16.dp, bottomStart = 12.dp))
            }
        }
    }
}

/** Marks what subscribers get. */
@Composable
fun DfPremiumBadge(modifier: Modifier = Modifier, shape: Shape = CircleShape) {
    Text(
        "Premium",
        modifier.background(Color(0xFFFFC928), shape).padding(horizontal = 10.dp, vertical = 3.dp),
        style = MaterialTheme.typography.labelSmall,
        color = Color(0xFF2B1D00),
    )
}
