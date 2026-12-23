package com.doodleflow.engine.image

import com.doodleflow.core.domain.engine.TraceStage
import com.doodleflow.core.domain.engine.TraceStep
import com.doodleflow.core.model.BrushConfiguration
import com.doodleflow.core.model.DrawingComplexity
import com.doodleflow.core.model.DrawingPath
import com.doodleflow.core.model.DrawingPoint
import com.doodleflow.core.model.DrawingQuality
import com.doodleflow.core.model.DrawingStyle
import com.doodleflow.core.model.ProcessedDrawing
import com.doodleflow.core.model.ProcessingConfiguration
import kotlin.math.roundToInt
import kotlin.random.Random

/** Decoded photo, ARGB, already scaled to the working size. */
internal class PixelImage(val width: Int, val height: Int, val argb: IntArray) {
    init {
        require(width > 2 && height > 2 && argb.size == width * height) { "invalid image ${width}x$height" }
    }
}

/** A stroke in working-image pixels. */
internal class Stroke(val line: Polyline, val brush: Int, val color: Int = 0)

/**
 * Photo to strokes. Every [DrawingQuality] has its own pipeline below; they share the building blocks.
 * Plain Kotlin on arrays, so everything runs in JVM tests. Deterministic for a given input.
 */
internal class PhotoTracer(
    private val image: PixelImage,
    private val configuration: ProcessingConfiguration,
    private val focus: List<FocusArea> = emptyList(),
    /** Called at the start of each phase. May throw to abandon the work. */
    private val onStep: (TraceStep) -> Unit = {},
) {
    private val size = maxOf(image.width, image.height).toFloat()
    private val style = configuration.style
    private val level = configuration.complexity.ordinal
    private val random = Random(SEED)
    private val isBlackAndWhite = configuration.quality == DrawingQuality.ULTRA_MAX

    /** Null when the photo has nothing to trace (for example a single flat colour). */
    fun trace(): ProcessedDrawing? {
        val tone = Tone.of(image, configuration.invert) ?: return null
        onStep(TraceStep(TraceStage.FINDING_CONTOURS))
        val strokes = when (configuration.quality) {
            DrawingQuality.MAX -> traceMax(tone)
            DrawingQuality.ULTRA -> traceUltra(tone)
            DrawingQuality.ULTRA_MAX -> traceUltraMax(tone)
        }
        return drawingOf(strokes)
    }

    /** One pass of edge detection and straight hatching. */
    private fun traceMax(tone: GrayImage): List<Stroke> {
        val outlines = EdgeTracer(MAX_EDGES[level], (MAX_BLUR[level] * size / 640f).coerceAtLeast(0.7f)).trace(tone)
            .longest(MAX_OUTLINES[level], MIN_OUTLINE * size)
        announce(TraceStage.DRAWING_LINES, outlines.map { Stroke(it, 0) })
        val lines = inHandOrder(outlineStrokes(outlines))
        announce(TraceStage.SHADING, lines)
        return lines + inHandOrder(hatched(tone, rows = MAX_ROWS[level], limit = MAX_HATCHES[level]))
    }

    /**
     * The photo is equalised locally and cleaned of grain first. Then a coarse pass finds the shapes that carry the
     * picture and a fine one adds only what the coarse pass has not drawn yet.
     */
    private fun traceUltra(tone: GrayImage): List<Stroke> {
        val clean = tone.locallyEqualised(tiles = 6, clip = 2.2f, amount = 0.45f)
            .edgePreservingSmoothed(radius = radius(0.006f), epsilon = 0.004f)
        val shapes = EdgeTracer(ULTRA_EDGES[level] * 0.45f, 0.0034f * size, focus).trace(clean)
            .longest(ULTRA_OUTLINES[level] / 3, 0.035f * size)
        val covered = Coverage(image.width, image.height, reach = 0.0045f * size)
        shapes.forEach(covered::add)
        val details = EdgeTracer(ULTRA_EDGES[level], (0.0013f * size).coerceAtLeast(0.7f), focus).trace(clean)
            .flatMap(covered::uncovered)
            .longest(ULTRA_OUTLINES[level] - shapes.size, 0.013f * size)
        announce(TraceStage.DRAWING_LINES, (shapes + details).map { Stroke(it, 0) })
        val lines = inHandOrder(outlineStrokes(shapes)) + inHandOrder(
            details.map { line ->
                val brush = if (style == DrawingStyle.ARTISTIC) 1 else 0
                Stroke(if (style == DrawingStyle.LINE_ART) line else byHand(line, 0.0006f), brush, colorOf(line))
            },
        )
        announce(TraceStage.SHADING, lines)
        return lines + inHandOrder(hatched(clean, rows = ULTRA_ROWS[level], limit = ULTRA_HATCHES[level]))
    }

    /**
     * Pure black on white. Lines come from a flow-guided line detector at two thicknesses, and tone from strokes that
     * run along the forms, crossed by a second layer in the shadows. The style decides how much is shaded.
     */
    private fun traceUltraMax(tone: GrayImage): List<Stroke> {
        val clean = tone.locallyEqualised(tiles = 8, clip = 2.5f, amount = 0.55f)
            .edgePreservingSmoothed(radius = radius(0.004f), epsilon = 0.0025f)
        val flow = FlowField.of(clean, sigma = 0.0035f * size, step = 2, restlessness = 0.0005f)
        val bold = CoherentLines(0.0018f * size, FLOW_INK[level] * 0.6f, focus).trace(clean, flow)
            .longestInk(FLOW_LINES[level] / 3, 0.02f * size)
        val covered = Coverage(image.width, image.height, reach = 0.0035f * size)
        bold.forEach { covered.add(it.line) }
        val fine = CoherentLines((0.0008f * size).coerceAtLeast(0.6f), FLOW_INK[level], focus).trace(clean, flow)
            .flatMap { ink -> covered.uncovered(ink.line).map { InkLine(it, ink.thickness) } }
            .longestInk(FLOW_LINES[level] - bold.size, 0.007f * size)
        val lines = inHandOrder(bold.map(::inked)) + inHandOrder(fine.map(::inked))
        announce(TraceStage.DRAWING_LINES, lines)
        announce(TraceStage.SHADING, lines)
        return lines + inHandOrder(flowShaded(clean))
    }

    private fun flowShaded(clean: GrayImage): List<Stroke> {
        val reach = when (style) {
            DrawingStyle.LINE_ART -> return emptyList()
            DrawingStyle.SKETCH -> 0.42f
            DrawingStyle.PENCIL -> 0.62f
            DrawingStyle.ARTISTIC -> 0.5f
        }
        val soft = clean.blurred(0.0022f * size).lightenedIn(focus)
        val forms = FlowField.of(soft, sigma = 0.011f * size, step = 4, restlessness = 0.004f)
        val nib = if (style == DrawingStyle.ARTISTIC) 1 else 0
        val spacing = (if (nib == 1) 0.0052f else 0.0036f) * size
        val shader = FlowShader(soft, forms, spacing, spacing * 3.4f, minLength = 0.01f * size, maxLength = 0.11f * size)
        val limit = FLOW_SHADES[level]
        val first = shader.shade(reach, limit, across = false, random)
        val second = shader.shade(reach * 0.42f, minOf(limit / 2, limit * 3 / 2 - first.size), across = true, random)
        return (first + second).map { line ->
            val middle = line[line.size / 2]
            val isDeep = soft[middle.x.toInt(), middle.y.toInt()] < reach * 0.22f
            Stroke(line, if (isDeep) nib + 1 else nib)
        }
    }

    /** The brush whose width on paper comes closest to the thickness of the line in the photo. */
    private fun inked(ink: InkLine): Stroke {
        val bolder = if (style == DrawingStyle.ARTISTIC) 1 else 0
        val brush = ((ink.thickness / size - 0.0012f) / 0.0013f).roundToInt() + bolder
        return Stroke(ink.line.smoothed(3), brush.coerceIn(0, BrushConfiguration.MAX_SIZE_INDEX))
    }

    private fun outlineStrokes(outlines: List<Polyline>): List<Stroke> = when (style) {
        DrawingStyle.LINE_ART -> outlines.map { Stroke(it, brush = 1) }
        DrawingStyle.PENCIL -> outlines.map { Stroke(byHand(it, WOBBLE * 0.5f), brush = 0) }
        DrawingStyle.ARTISTIC -> outlines.map { Stroke(byHand(it), brush = 2, color = colorOf(it)) }
        // The longest outlines are gone over twice, like a loose pen sketch.
        DrawingStyle.SKETCH -> outlines.map { Stroke(byHand(it), brush = 1) } +
            outlines.take(outlines.size / 3).map { Stroke(byHand(it, WOBBLE * 1.8f), brush = 0) }
    }

    private fun hatched(tone: GrayImage, rows: Int, limit: Int): List<Stroke> {
        if (style == DrawingStyle.LINE_ART) return emptyList()
        val soft = tone.blurred((0.0055f * size).coerceAtLeast(1f))
        val spacing = size / rows
        val min = 0.022f * size
        val layers = when (style) {
            DrawingStyle.PENCIL ->
                Hatcher.hatch(soft, threshold = 0.46f, spacing, min, rising = true) +
                    Hatcher.hatch(soft, threshold = 0.28f, spacing, min, rising = false) +
                    Hatcher.hatch(soft, threshold = 0.14f, spacing * 0.6f, min, rising = true)
            DrawingStyle.ARTISTIC -> Hatcher.hatch(soft, threshold = 0.42f, spacing * 1.3f, min * 1.5f, rising = true)
            else -> Hatcher.hatch(soft, threshold = 0.3f, spacing, min, rising = true)
        }
        return layers.sortedByDescending { it.length() }
            .take(if (style == DrawingStyle.PENCIL) limit * 2 else limit)
            .map { Stroke(byHand(it.resampled(0.03f * size)), if (style == DrawingStyle.ARTISTIC) 1 else 0, colorOf(it)) }
    }

    /** Longest first; lines inside a focus area may be much shorter, because that is where the features are. */
    private fun List<Polyline>.longest(limit: Int, min: Float): List<Polyline> =
        map { it.smoothed() }.map { it to it.length() * importance(it) }
            .filter { (_, weight) -> weight >= min }
            .sortedByDescending { it.second }
            .take(limit.coerceAtLeast(0))
            .map { it.first }

    private fun List<InkLine>.longestInk(limit: Int, min: Float): List<InkLine> =
        map { it to it.line.length() * importance(it.line) }
            .filter { (_, weight) -> weight >= min }
            .sortedByDescending { it.second }
            .take(limit.coerceAtLeast(0))
            .map { it.first }

    private fun importance(line: Polyline): Float {
        if (focus.isEmpty()) return 1f
        val middle = line[line.size / 2]
        return 1f + 1.8f * focus.weightAt(middle.x, middle.y)
    }

    private fun radius(fraction: Float) = (fraction * size).roundToInt().coerceAtLeast(1)

    private fun byHand(line: Polyline, amplitude: Float = WOBBLE) = line.wobbled(amplitude * size, 0.12f * size, random)

    private fun colorOf(line: Polyline) = if (style == DrawingStyle.ARTISTIC) Ink.closest(image, line) else 0

    private fun announce(stage: TraceStage, strokes: List<Stroke>) {
        // Line art is never shaded, so there is no such phase to announce.
        if (stage == TraceStage.SHADING && style == DrawingStyle.LINE_ART) return
        onStep(TraceStep(stage, drawingOf(strokes)))
    }

    private fun drawingOf(strokes: List<Stroke>): ProcessedDrawing? {
        if (strokes.isEmpty()) return null
        val tolerance = (if (isBlackAndWhite) 0.0005f else 0.0008f) * size
        return ProcessedDrawing(
            paths = strokes.map { stroke ->
                DrawingPath(
                    points = stroke.line.simplified(tolerance).map {
                        DrawingPoint(
                            (it.x / (image.width - 1)).coerceIn(0f, 1f),
                            (it.y / (image.height - 1)).coerceIn(0f, 1f),
                        )
                    },
                    colorIndex = stroke.color,
                    brushSizeIndex = stroke.brush,
                )
            },
            aspectRatio = image.width.toFloat() / image.height,
            isBlackAndWhite = isBlackAndWhite,
        )
    }

    private fun inHandOrder(strokes: List<Stroke>) =
        orderedByProximity(strokes, { it.line }, { Stroke(it.line.asReversed(), it.brush, it.color) })

    /** One entry per [DrawingComplexity], simplest first. */
    private companion object {
        val MAX_EDGES = floatArrayOf(0.012f, 0.022f, 0.034f, 0.05f)
        val MAX_BLUR = floatArrayOf(3.2f, 2.4f, 1.8f, 1.4f)
        val MAX_OUTLINES = intArrayOf(60, 140, 260, 420)
        val MAX_HATCHES = intArrayOf(50, 110, 190, 300)
        val MAX_ROWS = intArrayOf(42, 58, 74, 92)

        val ULTRA_EDGES = floatArrayOf(0.014f, 0.022f, 0.032f, 0.045f)
        val ULTRA_OUTLINES = intArrayOf(240, 480, 800, 1300)
        val ULTRA_HATCHES = intArrayOf(140, 260, 420, 640)
        val ULTRA_ROWS = intArrayOf(64, 84, 104, 126)

        val FLOW_INK = floatArrayOf(0.03f, 0.042f, 0.055f, 0.07f)
        val FLOW_LINES = intArrayOf(600, 1100, 1700, 2600)
        val FLOW_SHADES = intArrayOf(900, 1800, 2800, 4200)

        const val SEED = 7
        const val MIN_OUTLINE = 0.03f
        const val WOBBLE = 0.0016f
    }
}

/** Faces keep their features when shading stays light on them. */
private fun GrayImage.lightenedIn(focus: List<FocusArea>): GrayImage {
    if (focus.isEmpty()) return this
    return GrayImage(width, height, FloatArray(values.size) { i ->
        val weight = focus.weightAt((i % width).toFloat(), (i / width).toFloat())
        (values[i] + 0.1f * weight).coerceAtMost(1f)
    })
}

/** Remembers where lines already are, so a finer pass does not draw them again. */
private class Coverage(private val width: Int, private val height: Int, reach: Float) {
    private val covered = BooleanArray(width * height)
    private val radius = reach.toInt().coerceAtLeast(1)

    fun add(line: Polyline) {
        for (p in line) {
            val cx = p.x.toInt()
            val cy = p.y.toInt()
            for (y in maxOf(0, cy - radius)..minOf(height - 1, cy + radius)) {
                covered.fill(true, y * width + maxOf(0, cx - radius), y * width + minOf(width - 1, cx + radius) + 1)
            }
        }
    }

    /** The parts of [line] that are not covered yet. */
    fun uncovered(line: Polyline): List<Polyline> {
        val parts = ArrayList<Polyline>()
        var start = -1
        for (i in 0..line.size) {
            val isFree = i < line.size && !covered[line[i].y.toInt() * width + line[i].x.toInt()]
            if (isFree && start < 0) start = i
            if (!isFree && start >= 0) {
                if (i - start >= 2) parts += line.subList(start, i)
                start = -1
            }
        }
        return parts
    }
}
