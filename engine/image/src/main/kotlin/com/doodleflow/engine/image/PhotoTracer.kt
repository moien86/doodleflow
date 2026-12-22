package com.doodleflow.engine.image

import com.doodleflow.core.model.DrawingComplexity
import com.doodleflow.core.model.DrawingPath
import com.doodleflow.core.model.DrawingPoint
import com.doodleflow.core.model.DrawingStyle
import com.doodleflow.core.model.InkColor
import com.doodleflow.core.model.ProcessedDrawing
import com.doodleflow.core.model.ProcessingConfiguration
import kotlin.math.abs
import kotlin.random.Random

/** Decoded photo, ARGB, already scaled to the working size. */
internal class PixelImage(val width: Int, val height: Int, val argb: IntArray) {
    init {
        require(width > 2 && height > 2 && argb.size == width * height) { "invalid image ${width}x$height" }
    }
}

/**
 * Photo to strokes: outlines from edge detection, plus tonal hatching for the shaded styles.
 * Plain Kotlin on arrays, so the whole pipeline runs in JVM tests. Deterministic for a given input.
 */
internal object PhotoTracer {
    private class Detail(val edgeDensity: Float, val blur: Float, val maxOutlines: Int, val maxHatches: Int, val hatchRows: Int)

    private class Stroke(val line: Polyline, val brush: Int, val color: Int = 0)

    /** Null when the photo has nothing to trace (for example a single flat colour). */
    fun trace(image: PixelImage, configuration: ProcessingConfiguration): ProcessedDrawing? {
        val size = maxOf(image.width, image.height)
        // Tuned at FINAL_SIZE_PX; `scale` keeps previews looking like the final drawing.
        val scale = size.toFloat() / ProcessingConfiguration.FINAL_SIZE_PX
        val detail = detailFor(configuration.complexity)
        val style = configuration.style
        val random = Random(SEED)
        val tone = toneOf(image, configuration.invert) ?: return null

        val outlines = EdgeTracer(detail.edgeDensity, (detail.blur * scale).coerceAtLeast(0.7f)).trace(tone)
            .map { it.smoothed() }
            .filter { it.length() >= MIN_OUTLINE * size }
            .sortedByDescending { it.length() }
            .take(detail.maxOutlines)
        val hatches = hatches(style, tone, detail, size, scale)
        if (outlines.isEmpty() && hatches.isEmpty()) return null

        val wobble = 0.0016f * size
        val wavelength = 0.12f * size
        fun byHand(line: Polyline, amplitude: Float = wobble) = line.wobbled(amplitude, wavelength, random)
        fun colorOf(line: Polyline) = if (style == DrawingStyle.ARTISTIC) inkFor(image, line) else 0

        val outlineStrokes: List<Stroke> = when (style) {
            DrawingStyle.LINE_ART -> outlines.map { Stroke(it, brush = 1) }
            DrawingStyle.PENCIL -> outlines.map { Stroke(byHand(it, wobble * 0.5f), brush = 0) }
            DrawingStyle.ARTISTIC -> outlines.map { Stroke(byHand(it), brush = 2, color = colorOf(it)) }
            // The longest outlines are gone over twice, like a loose pen sketch.
            DrawingStyle.SKETCH -> outlines.map { Stroke(byHand(it), brush = 1) } +
                outlines.take(outlines.size / 3).map { Stroke(byHand(it, wobble * 1.8f), brush = 0) }
        }
        val hatchStrokes = hatches.map { line ->
            Stroke(byHand(line.resampled(0.03f * size)), brush = if (style == DrawingStyle.ARTISTIC) 1 else 0, color = colorOf(line))
        }

        val ordered = listOf(outlineStrokes, hatchStrokes).flatMap { group ->
            orderedByProximity(group, { it.line }, { Stroke(it.line.asReversed(), it.brush, it.color) })
        }
        return ProcessedDrawing(
            paths = ordered.map { it.toPath(image, tolerance = 0.5f * scale) },
            aspectRatio = image.width.toFloat() / image.height,
        )
    }

    private fun hatches(style: DrawingStyle, tone: GrayImage, detail: Detail, size: Int, scale: Float): List<Polyline> {
        if (style == DrawingStyle.LINE_ART) return emptyList()
        val soft = tone.blurred((3.5f * scale).coerceAtLeast(1f))
        val spacing = size.toFloat() / detail.hatchRows
        val min = 0.022f * size
        val layers = when (style) {
            DrawingStyle.PENCIL ->
                Hatcher.hatch(soft, threshold = 0.46f, spacing, min, rising = true) +
                    Hatcher.hatch(soft, threshold = 0.28f, spacing, min, rising = false) +
                    Hatcher.hatch(soft, threshold = 0.14f, spacing * 0.6f, min, rising = true)
            DrawingStyle.ARTISTIC -> Hatcher.hatch(soft, threshold = 0.42f, spacing * 1.3f, min * 1.5f, rising = true)
            else -> Hatcher.hatch(soft, threshold = 0.3f, spacing, min, rising = true)
        }
        val budget = if (style == DrawingStyle.PENCIL) detail.maxHatches * 2 else detail.maxHatches
        return layers.sortedByDescending { it.length() }.take(budget)
    }

    private fun detailFor(complexity: DrawingComplexity) = when (complexity) {
        DrawingComplexity.SIMPLE -> Detail(edgeDensity = 0.012f, blur = 3.2f, maxOutlines = 60, maxHatches = 50, hatchRows = 42)
        DrawingComplexity.MEDIUM -> Detail(edgeDensity = 0.022f, blur = 2.4f, maxOutlines = 140, maxHatches = 110, hatchRows = 58)
        DrawingComplexity.DETAILED -> Detail(edgeDensity = 0.034f, blur = 1.8f, maxOutlines = 260, maxHatches = 190, hatchRows = 74)
        DrawingComplexity.HIGH_DETAIL -> Detail(edgeDensity = 0.05f, blur = 1.4f, maxOutlines = 420, maxHatches = 300, hatchRows = 92)
    }

    /**
     * Luminance stretched between its 2nd and 98th percentile, so dull photos still use the full range.
     * Null for a practically flat image, where stretching would only amplify noise.
     */
    private fun toneOf(image: PixelImage, invert: Boolean): GrayImage? {
        val values = FloatArray(image.argb.size) { i ->
            val p = image.argb[i]
            (0.299f * (p shr 16 and 0xFF) + 0.587f * (p shr 8 and 0xFF) + 0.114f * (p and 0xFF)) / 255f
        }
        val sorted = values.sortedArray()
        val black = sorted[(sorted.size * 0.02f).toInt()]
        val range = sorted[(sorted.size * 0.98f).toInt()] - black
        if (range < MIN_CONTRAST) return null
        for (i in values.indices) {
            val stretched = ((values[i] - black) / range).coerceIn(0f, 1f)
            values[i] = if (invert) 1f - stretched else stretched
        }
        return GrayImage(image.width, image.height, values)
    }

    /** Ink closest in hue to the photo under [line]; greys and very dark areas stay black. */
    private fun inkFor(image: PixelImage, line: Polyline): Int {
        var r = 0
        var g = 0
        var b = 0
        for (p in line) {
            val pixel = image.argb[p.y.toInt().coerceIn(0, image.height - 1) * image.width + p.x.toInt().coerceIn(0, image.width - 1)]
            r += pixel shr 16 and 0xFF
            g += pixel shr 8 and 0xFF
            b += pixel and 0xFF
        }
        val n = line.size * 255f
        val hue = hueOf(r / n, g / n, b / n) ?: return InkColor.BLACK.ordinal
        return COLORED_INKS.minBy { (_, inkHue) -> abs(hue - inkHue).let { minOf(it, 360f - it) } }.first.ordinal
    }

    private fun hueOf(r: Float, g: Float, b: Float): Float? {
        val max = maxOf(r, g, b)
        val chroma = max - minOf(r, g, b)
        if (max < 0.15f || chroma / max < 0.25f) return null
        val sector = when (max) {
            r -> (g - b) / chroma + if (g < b) 6f else 0f
            g -> (b - r) / chroma + 2f
            else -> (r - g) / chroma + 4f
        }
        return sector * 60f
    }

    private fun Stroke.toPath(image: PixelImage, tolerance: Float) = DrawingPath(
        points = line.simplified(tolerance).map {
            DrawingPoint(
                (it.x / (image.width - 1)).coerceIn(0f, 1f),
                (it.y / (image.height - 1)).coerceIn(0f, 1f),
            )
        },
        colorIndex = color,
        brushSizeIndex = brush,
    )

    private val COLORED_INKS = InkColor.entries.filter { it != InkColor.BLACK }.map { ink ->
        val c = ink.argb
        ink to checkNotNull(hueOf((c shr 16 and 0xFF) / 255f, (c shr 8 and 0xFF) / 255f, (c and 0xFF) / 255f))
    }
    private const val SEED = 7
    private const val MIN_OUTLINE = 0.03f

    private const val MIN_CONTRAST = 0.05f
}
