package com.doodleflow.engine.image

import com.doodleflow.core.model.BrushConfiguration
import com.doodleflow.core.model.DrawingPath
import com.doodleflow.core.model.DrawingPoint
import com.doodleflow.core.model.DrawingStyle
import com.doodleflow.core.model.ProcessedDrawing
import kotlin.math.ceil
import kotlin.random.Random

/** Applies a style and level of detail to vector strokes. Templates list their strokes most significant first. */
internal object TemplateStyler {
    fun style(template: ProcessedDrawing, style: DrawingStyle, detail: Float): ProcessedDrawing {
        val kept = template.paths.take(ceil(template.paths.size * detail.coerceIn(0f, 1f)).toInt().coerceAtLeast(1))
        val random = Random(SEED)
        val paths = when (style) {
            DrawingStyle.LINE_ART -> kept
            DrawingStyle.PENCIL -> kept.map { it.drawn(0.0014f, random, brush = 0) }
            DrawingStyle.ARTISTIC -> kept.map { it.drawn(0.002f, random, brush = it.brushSizeIndex + 1) }
            DrawingStyle.SKETCH -> kept.map { it.drawn(0.0018f, random) } +
                kept.take(kept.size / 4).map { it.drawn(0.005f, random, brush = 0) }
        }
        return template.copy(paths = paths)
    }

    private fun DrawingPath.drawn(amplitude: Float, random: Random, brush: Int = brushSizeIndex): DrawingPath {
        val line = points.map { Vec(it.x, it.y) }.resampled(0.02f).wobbled(amplitude, wavelength = 0.15f, random)
        return copy(
            points = line.map { DrawingPoint(it.x.coerceIn(0f, 1f), it.y.coerceIn(0f, 1f)) },
            brushSizeIndex = brush.coerceAtMost(BrushConfiguration.MAX_SIZE_INDEX),
        )
    }

    private const val SEED = 11
}
