package com.doodleflow.engine.image

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot

/**
 * Canny edge detection followed by contour following. Thresholds adapt to the photo: [edgeDensity] is the
 * fraction of pixels that may seed an edge, so low-contrast photos still produce outlines.
 * Edges inside [focus] survive at half the contrast.
 */
internal class EdgeTracer(
    private val edgeDensity: Float,
    private val blurSigma: Float,
    private val focus: List<FocusArea> = emptyList(),
) {
    fun trace(image: GrayImage): List<Polyline> =
        PixelLines.follow(detect(image.blurred(blurSigma)), image.width, image.height)

    /** True where a one-pixel-wide edge survived suppression and hysteresis. */
    private fun detect(image: GrayImage): BooleanArray {
        val w = image.width
        val h = image.height
        val magnitude = FloatArray(w * h)
        val direction = ByteArray(w * h)
        forEachRow(h - 2) { row ->
            val y = row + 1
            for (x in 1 until w - 1) {
                val gx = image[x + 1, y - 1] + 2 * image[x + 1, y] + image[x + 1, y + 1] -
                    image[x - 1, y - 1] - 2 * image[x - 1, y] - image[x - 1, y + 1]
                val gy = image[x - 1, y + 1] + 2 * image[x, y + 1] + image[x + 1, y + 1] -
                    image[x - 1, y - 1] - 2 * image[x, y - 1] - image[x + 1, y - 1]
                magnitude[y * w + x] = hypot(gx, gy)
                val octant = Math.floorMod(Math.round(atan2(gy, gx) / (PI / 4)).toInt(), 4)
                direction[y * w + x] = octant.toByte()
            }
        }

        val thin = FloatArray(w * h)
        for (y in 1 until h - 1) for (x in 1 until w - 1) {
            val i = y * w + x
            val m = magnitude[i]
            if (m < MIN_MAGNITUDE) continue
            val offset = when (direction[i].toInt()) {
                0 -> 1
                1 -> w + 1
                2 -> w
                else -> w - 1
            }
            // Strict on one side only, so a plateau two pixels wide keeps exactly one of them.
            if (m > magnitude[i - offset] && m >= magnitude[i + offset]) {
                thin[i] = if (focus.isEmpty()) m else m * (1f + focus.weightAt(x.toFloat(), y.toFloat()))
            }
        }

        val candidates = FloatArray(thin.count { it > 0f })
        if (candidates.isEmpty()) return BooleanArray(w * h)
        var filled = 0
        for (value in thin) if (value > 0f) candidates[filled++] = value
        candidates.sort()
        val high = candidates[(candidates.lastIndex - (w * h * edgeDensity).toInt()).coerceAtLeast(0)]
        val low = high * LOW_THRESHOLD_RATIO

        val edge = BooleanArray(w * h)
        val pending = ArrayDeque<Int>()
        for (i in thin.indices) if (thin[i] >= high && !edge[i]) {
            edge[i] = true
            pending.addLast(i)
            while (pending.isNotEmpty()) {
                val at = pending.removeLast()
                for (n in PixelLines.neighbours(at, w)) if (!edge[n] && thin[n] >= low) {
                    edge[n] = true
                    pending.addLast(n)
                }
            }
        }
        return edge
    }

    private companion object {
        /** Below this a gradient is sensor noise or compression, not an outline. */
        const val MIN_MAGNITUDE = 0.06f
        const val LOW_THRESHOLD_RATIO = 0.4f
    }
}
