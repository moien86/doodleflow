package com.doodleflow.engine.image

import kotlin.math.ceil
import kotlin.math.hypot

/** Shades dark areas with parallel diagonal strokes. */
internal object Hatcher {
    /**
     * Strokes at 45 degrees ([rising]) or 135 degrees, [spacing] pixels apart, wherever [tone] is darker than
     * [threshold]. Runs shorter than [minLength] are dropped: they read as dirt rather than shading.
     */
    fun hatch(
        tone: GrayImage,
        threshold: Float,
        spacing: Float,
        minLength: Float,
        rising: Boolean,
    ): List<Polyline> {
        val lines = ArrayList<Polyline>()
        val w = tone.width
        val h = tone.height
        val diagonalSpacing = spacing * SQRT_2
        val count = ceil((w + h) / diagonalSpacing).toInt()
        for (n in 0..count) {
            // The line x + y = offset, or its mirror image.
            val offset = (n * diagonalSpacing).toInt()
            var runStart: Vec? = null
            var last: Vec? = null
            var gap = 0
            fun close() {
                val a = runStart
                val b = last
                if (a != null && b != null && hypot(b.x - a.x, b.y - a.y) >= minLength) lines += listOf(a, b)
                runStart = null
                gap = 0
            }
            for (y in maxOf(0, offset - w + 1)..minOf(h - 1, offset)) {
                val along = offset - y
                val x = if (rising) along else w - 1 - along
                if (tone[x, y] < threshold) {
                    val point = Vec(x.toFloat(), y.toFloat())
                    if (runStart == null) runStart = point
                    last = point
                    gap = 0
                } else if (runStart != null && ++gap > MAX_GAP) {
                    close()
                }
            }
            close()
        }
        return lines
    }

    private const val SQRT_2 = 1.4142135f

    /** Lighter pixels a stroke may cross without being cut. */
    private const val MAX_GAP = 2
}
