package com.doodleflow.core.designsystem.component

import androidx.compose.foundation.Canvas
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import com.doodleflow.core.designsystem.theme.dfColors

@Composable
fun DfWordmark(modifier: Modifier = Modifier, style: TextStyle = LocalTextStyle.current) {
    val brand = MaterialTheme.dfColors.brand
    Text(
        buildAnnotatedString {
            append("Doodle")
            withStyle(SpanStyle(brush = brand)) { append("Flow") }
        },
        modifier,
        style = style,
    )
}

private val Outline = Color(0xFF241A52)
private const val LOGO_UNITS = 200f

/** The crayon with its trail. Drawn on a 200 x 200 unit grid. */
@Composable
fun DfLogo(modifier: Modifier = Modifier, withTrail: Boolean = true) {
    val colors = MaterialTheme.dfColors
    Canvas(modifier) {
        val unit = size.minDimension / LOGO_UNITS
        translate((size.width - LOGO_UNITS * unit) / 2, (size.height - LOGO_UNITS * unit) / 2) {
            scale(unit, pivot = Offset.Zero) {
                if (withTrail) {
                    trail(colors.brandStart, colors.brandEnd)
                    sparkle(Offset(52f, 34f), 11f)
                    sparkle(Offset(22f, 54f), 6.5f)
                    sparkle(Offset(6f, 78f), 5f)
                }
                rotate(35f, Offset(104f, 138f)) { crayon(Offset(104f, 138f), colors.brandStart, colors.brandEnd) }
            }
        }
    }
}

private fun DrawScope.trail(start: Color, end: Color) {
    val width = Stroke(5f, cap = StrokeCap.Round, join = StrokeJoin.Round)
    drawPath(
        Path().apply {
            moveTo(44f, 74f)
            cubicTo(4f, 88f, -14f, 124f, 6f, 138f)
            cubicTo(30f, 152f, 72f, 142f, 104f, 134f)
        },
        Brush.horizontalGradient(listOf(start, start.copy(alpha = 0.55f)), 0f, 104f),
        style = width,
    )
    drawPath(
        Path().apply {
            moveTo(40f, 164f)
            cubicTo(92f, 150f, 130f, 112f, 166f, 112f)
            cubicTo(190f, 114f, 164f, 142f, 128f, 162f)
        },
        Brush.horizontalGradient(listOf(start.copy(alpha = 0.5f), end.copy(alpha = 0.6f)), 40f, 180f),
        style = width,
    )
}

/** Upright crayon with its point at [tip]. */
private fun DrawScope.crayon(tip: Offset, start: Color, end: Color) {
    val w = 30f
    val left = tip.x - w / 2
    val outline = Stroke(3f, join = StrokeJoin.Round, cap = StrokeCap.Round)
    val body = Brush.horizontalGradient(listOf(start, lerpToward(start, end)), left, left + w)

    val point = Path().apply {
        moveTo(tip.x - 11f, tip.y - 26f)
        lineTo(tip.x - 2.5f, tip.y)
        lineTo(tip.x + 2.5f, tip.y)
        lineTo(tip.x + 11f, tip.y - 26f)
        close()
    }
    drawPath(point, end)
    drawPath(point, Outline, style = outline)

    val top = Offset(left, tip.y - 142f)
    val length = Size(w, 116f)
    val corner = CornerRadius(12f, 12f)
    drawRoundRect(body, top, length, corner)
    drawRoundRect(Outline, top, length, corner, style = outline)
    drawLine(Color.White.copy(alpha = 0.45f), Offset(left + 8f, tip.y - 108f), Offset(left + 8f, tip.y - 52f), 4f, StrokeCap.Round)
    for (y in listOf(-116f, -110f, -42f, -36f)) {
        drawLine(Outline, Offset(left, tip.y + y), Offset(left + w, tip.y + y), 2.5f)
    }
}

private fun lerpToward(a: Color, b: Color) = androidx.compose.ui.graphics.lerp(a, b, 0.45f)

private fun DrawScope.sparkle(center: Offset, radius: Float) {
    drawPath(
        Path().apply {
            moveTo(center.x, center.y - radius)
            quadraticTo(center.x, center.y, center.x + radius, center.y)
            quadraticTo(center.x, center.y, center.x, center.y + radius)
            quadraticTo(center.x, center.y, center.x - radius, center.y)
            quadraticTo(center.x, center.y, center.x, center.y - radius)
        },
        Color(0xFFFFA63D),
    )
}

/** Layered brand waves for the bottom of the splash and progress screens. */
@Composable
fun DfWaves(modifier: Modifier = Modifier) {
    val colors = MaterialTheme.dfColors
    Canvas(modifier) {
        fun wave(brush: Brush, y0: Float, c1: Float, c2: Float, y1: Float) = drawPath(
            Path().apply {
                moveTo(0f, size.height * y0)
                cubicTo(size.width * 0.35f, size.height * c1, size.width * 0.6f, size.height * c2, size.width, size.height * y1)
                lineTo(size.width, size.height)
                lineTo(0f, size.height)
                close()
            },
            brush,
        )
        val soft = colors.brandStart.copy(alpha = if (colors.isDark) 0.16f else 0.22f)
        wave(Brush.verticalGradient(listOf(soft, soft)), 0.08f, 0.02f, 0.75f, 0.12f)
        wave(Brush.horizontalGradient(listOf(colors.brandStart, Color(0xFFFF8CC4))), 0.42f, 0.2f, 0.75f, 0.25f)
        wave(Brush.linearGradient(listOf(Color(0xFFB04BE8), colors.brandEnd)), 0.8f, 0.75f, 0.3f, 0f)
    }
}
