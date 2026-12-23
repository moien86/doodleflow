package com.doodleflow.engine.image

import kotlin.math.abs
import kotlin.random.Random

/**
 * Shades with strokes that follow the forms instead of a fixed diagonal, set closer together the darker the picture
 * is. Strokes keep their distance from each other (after Jobard and Lefer, "Evenly-Spaced Streamlines"), so tones
 * stay even and lines never clot.
 */
internal class FlowShader(
    private val tone: GrayImage,
    private val flow: FlowField,
    /** Distance between strokes in the darkest and in the lightest shaded areas, in pixels. */
    private val darkSpacing: Float,
    private val lightSpacing: Float,
    private val minLength: Float,
    private val maxLength: Float,
) {
    /**
     * Strokes wherever [tone] is darker than [threshold], at most [limit] of them, darkest areas first. With
     * [across] they cross the flow, for a second layer over the first.
     */
    fun shade(threshold: Float, limit: Int, across: Boolean, random: Random): List<Polyline> {
        if (limit <= 0) return emptyList()
        val w = tone.width
        val h = tone.height
        val taken = BooleanArray(w * h)
        val strokes = ArrayList<Polyline>()
        for (seed in seeds(threshold, random)) {
            if (strokes.size >= limit) break
            if (taken[seed]) continue
            val line = grow(seed % w, seed / w, threshold, across, taken)
            if (line.size < 2 || (line.size - 1) * STEP < minLength) continue
            strokes += line
            for (p in line) reserve(p, spacingAt(p.x, p.y, threshold), taken)
        }
        return strokes
    }

    /** One jittered candidate per cell, darkest first, so a limited number of strokes goes where it matters. */
    private fun seeds(threshold: Float, random: Random): IntArray {
        val cell = darkSpacing.toInt().coerceAtLeast(2)
        val buckets = Array(BUCKETS) { ArrayList<Int>() }
        for (cy in 0 until tone.height step cell) for (cx in 0 until tone.width step cell) {
            val x = (cx + random.nextInt(cell)).coerceAtMost(tone.width - 1)
            val y = (cy + random.nextInt(cell)).coerceAtMost(tone.height - 1)
            val value = tone[x, y]
            if (value < threshold) buckets[(value / threshold * BUCKETS).toInt().coerceAtMost(BUCKETS - 1)] += y * tone.width + x
        }
        return buckets.flatMap { it.shuffled(random) }.toIntArray()
    }

    private fun spacingAt(x: Float, y: Float, threshold: Float): Float {
        val lightness = (tone[x.toInt(), y.toInt()] / threshold).coerceIn(0f, 1f)
        return mix(darkSpacing, lightSpacing, lightness * lightness)
    }

    private fun grow(x: Int, y: Int, threshold: Float, across: Boolean, taken: BooleanArray): Polyline {
        val start = Vec(x.toFloat(), y.toFloat())
        val steps = (maxLength / STEP / 2).toInt()
        return walk(start, -1, steps, threshold, across, taken).asReversed() + start +
            walk(start, 1, steps, threshold, across, taken)
    }

    private fun walk(from: Vec, side: Int, steps: Int, threshold: Float, across: Boolean, taken: BooleanArray): List<Vec> {
        val points = ArrayList<Vec>()
        var x = from.x
        var y = from.y
        var dx = 0f
        var dy = 0f
        for (i in 0 until steps) {
            var nx = flow.x(x, y)
            var ny = flow.y(x, y)
            if (across) nx = -ny.also { ny = nx }
            val turn = if (i == 0) side.toFloat() else nx * dx + ny * dy
            // A sharp bend means the stroke is leaving the form it describes.
            if (i > 0 && abs(turn) < MIN_ALIGNMENT) break
            if (turn < 0) {
                nx = -nx
                ny = -ny
            }
            dx = nx
            dy = ny
            x += dx * STEP
            y += dy * STEP
            if (x < 1 || y < 1 || x >= tone.width - 1 || y >= tone.height - 1) break
            if (tone[x.toInt(), y.toInt()] >= threshold || taken[y.toInt() * tone.width + x.toInt()]) break
            points += Vec(x, y)
        }
        return points
    }

    private fun reserve(p: Vec, radius: Float, taken: BooleanArray) {
        val r = radius.toInt()
        val cx = p.x.toInt()
        val cy = p.y.toInt()
        for (y in maxOf(0, cy - r)..minOf(tone.height - 1, cy + r)) for (x in maxOf(0, cx - r)..minOf(tone.width - 1, cx + r)) {
            if ((x - cx) * (x - cx) + (y - cy) * (y - cy) <= r * r) taken[y * tone.width + x] = true
        }
    }

    private companion object {
        const val STEP = 2f
        const val BUCKETS = 32
        const val MIN_ALIGNMENT = 0.8f
    }
}
