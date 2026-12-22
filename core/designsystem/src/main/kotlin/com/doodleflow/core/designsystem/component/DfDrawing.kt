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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.doodleflow.core.designsystem.theme.dfColors
import com.doodleflow.core.model.DrawingPath
import com.doodleflow.core.model.DrawingTemplate
import com.doodleflow.core.model.InkColor
import com.doodleflow.core.model.ProcessedDrawing

/** Renders a drawing centred in the available space, keeping its aspect ratio. Has no background of its own. */
@Composable
fun DfDrawing(drawing: ProcessedDrawing, modifier: Modifier = Modifier, contentDescription: String? = null) {
    val semantics = if (contentDescription == null) Modifier else Modifier.semantics { this.contentDescription = contentDescription }
    Spacer(
        modifier.then(semantics).drawWithCache {
            val width = minOf(size.width, size.height * drawing.aspectRatio)
            val fitted = Size(width, width / drawing.aspectRatio)
            val left = (size.width - fitted.width) / 2
            val top = (size.height - fitted.height) / 2
            val strokes = drawing.paths.map { path ->
                Triple(
                    path.toComposePath(left, top, fitted),
                    Color(InkColor.of(path.colorIndex).argb),
                    Stroke(
                        width = DrawingStroke.width(path.brushSizeIndex, maxOf(fitted.width, fitted.height)).coerceAtLeast(0.6.dp.toPx()),
                        cap = StrokeCap.Round,
                        join = StrokeJoin.Round,
                    ),
                )
            }
            onDrawBehind { for ((path, color, stroke) in strokes) drawPath(path, color, style = stroke) }
        },
    )
}

/** Stroke widths relative to the drawing, so thumbnails, full previews and exports look alike. */
object DrawingStroke {
    fun width(brushSizeIndex: Int, drawingSidePx: Float): Float = drawingSidePx * (0.0025f + 0.0019f * brushSizeIndex)
}

/** Curves through segment midpoints, which rounds the corners of a simplified polyline. */
private fun DrawingPath.toComposePath(left: Float, top: Float, size: Size): Path = Path().apply {
    fun x(i: Int) = left + points[i].x * size.width
    fun y(i: Int) = top + points[i].y * size.height
    moveTo(x(0), y(0))
    for (i in 1 until points.lastIndex) {
        quadraticTo(x(i), y(i), (x(i) + x(i + 1)) / 2, (y(i) + y(i + 1)) / 2)
    }
    lineTo(x(points.lastIndex), y(points.lastIndex))
}

/** Drawing on its paper background, the way it appears on cards. Shows blank paper while [drawing] is null. */
@Composable
fun DfPaper(drawing: ProcessedDrawing?, modifier: Modifier = Modifier, contentDescription: String? = null) {
    Box(modifier.clip(RoundedCornerShape(12.dp)).background(MaterialTheme.dfColors.paper)) {
        if (drawing != null) DfDrawing(drawing, Modifier.fillMaxSize().padding(8.dp), contentDescription)
    }
}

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
                Text(
                    "Premium",
                    Modifier
                        .align(Alignment.TopEnd)
                        .background(Color(0xFFFFC928), RoundedCornerShape(topEnd = 16.dp, bottomStart = 12.dp))
                        .padding(horizontal = 10.dp, vertical = 3.dp),
                    style = MaterialTheme.typography.labelSmall,
                    color = Color(0xFF2B1D00),
                )
            }
        }
    }
}
