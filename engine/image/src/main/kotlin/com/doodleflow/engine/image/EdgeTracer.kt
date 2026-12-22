package com.doodleflow.engine.image

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.hypot

/** Single-channel image with values 0..1. */
internal class GrayImage(val width: Int, val height: Int, val values: FloatArray) {
    operator fun get(x: Int, y: Int): Float =
        values[y.coerceIn(0, height - 1) * width + x.coerceIn(0, width - 1)]
}

internal fun GrayImage.blurred(sigma: Float): GrayImage {
    val radius = ceil(sigma * 2.5f).toInt().coerceAtLeast(1)
    val kernel = FloatArray(radius * 2 + 1) { exp(-((it - radius) * (it - radius)) / (2 * sigma * sigma)) }
    val total = kernel.sum()
    for (i in kernel.indices) kernel[i] /= total

    fun pass(source: GrayImage, dx: Int, dy: Int): GrayImage {
        val out = FloatArray(width * height)
        for (y in 0 until height) for (x in 0 until width) {
            var sum = 0f
            for (k in -radius..radius) sum += kernel[k + radius] * source[x + k * dx, y + k * dy]
            out[y * width + x] = sum
        }
        return GrayImage(width, height, out)
    }
    return pass(pass(this, 1, 0), 0, 1)
}

/**
 * Canny edge detection followed by contour following. Thresholds adapt to the photo: [edgeDensity] is the
 * fraction of pixels that may seed an edge, so low-contrast photos still produce outlines.
 */
internal class EdgeTracer(private val edgeDensity: Float, private val blurSigma: Float) {

    fun trace(image: GrayImage): List<Polyline> = follow(detect(image.blurred(blurSigma)), image.width, image.height)

    /** True where a one-pixel-wide edge survived suppression and hysteresis. */
    private fun detect(image: GrayImage): BooleanArray {
        val w = image.width
        val h = image.height
        val magnitude = FloatArray(w * h)
        val direction = ByteArray(w * h)
        for (y in 1 until h - 1) for (x in 1 until w - 1) {
            val gx = image[x + 1, y - 1] + 2 * image[x + 1, y] + image[x + 1, y + 1] -
                image[x - 1, y - 1] - 2 * image[x - 1, y] - image[x - 1, y + 1]
            val gy = image[x - 1, y + 1] + 2 * image[x, y + 1] + image[x + 1, y + 1] -
                image[x - 1, y - 1] - 2 * image[x, y - 1] - image[x + 1, y - 1]
            magnitude[y * w + x] = hypot(gx, gy)
            val octant = Math.floorMod(Math.round(atan2(gy, gx) / (PI / 4)).toInt(), 4)
            direction[y * w + x] = octant.toByte()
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
            if (m > magnitude[i - offset] && m >= magnitude[i + offset]) thin[i] = m
        }

        val candidates = thin.filter { it > 0f }.sortedDescending()
        if (candidates.isEmpty()) return BooleanArray(w * h)
        val high = candidates[(w * h * edgeDensity).toInt().coerceAtMost(candidates.lastIndex)]
        val low = high * LOW_THRESHOLD_RATIO

        val edge = BooleanArray(w * h)
        val pending = ArrayDeque<Int>()
        for (i in thin.indices) if (thin[i] >= high && !edge[i]) {
            edge[i] = true
            pending.addLast(i)
            while (pending.isNotEmpty()) {
                val at = pending.removeLast()
                for (n in neighbours(at, w)) if (!edge[n] && thin[n] >= low) {
                    edge[n] = true
                    pending.addLast(n)
                }
            }
        }
        return edge
    }

    /** Walks edge pixels into polylines, starting at open ends so a line is not cut in half. */
    private fun follow(edge: BooleanArray, w: Int, h: Int): List<Polyline> {
        val lines = ArrayList<Polyline>()
        val starts = edge.indices.filter { edge[it] }
        val (ends, others) = starts.partition { i -> neighbours(i, w).count { edge[it] } == 1 }
        for (start in ends + others) {
            if (!edge[start]) continue
            edge[start] = false
            val forward = walk(start, edge, w)
            val backward = walk(start, edge, w)
            val pixels = backward.asReversed() + start + forward
            if (pixels.size >= 2) lines += pixels.map { Vec((it % w).toFloat(), (it / w).toFloat()) }
        }
        return lines
    }

    private fun walk(start: Int, edge: BooleanArray, w: Int): List<Int> {
        val pixels = ArrayList<Int>()
        var at = start
        var dx = 0
        var dy = 0
        while (true) {
            var next = -1
            var bestTurn = Int.MAX_VALUE
            for (n in neighbours(at, w)) {
                if (!edge[n]) continue
                val nx = n % w - at % w
                val ny = n / w - at / w
                val turn = if (dx == 0 && dy == 0) abs(nx) + abs(ny) else abs(nx - dx) + abs(ny - dy)
                if (turn < bestTurn) {
                    bestTurn = turn
                    next = n
                }
            }
            if (next < 0) return pixels
            dx = next % w - at % w
            dy = next / w - at / w
            edge[next] = false
            pixels += next
            at = next
        }
    }

    // Edges never touch the image border (see the loops above), so every neighbour index is in range.
    private fun neighbours(i: Int, w: Int) =
        intArrayOf(i - 1, i + 1, i - w, i + w, i - w - 1, i - w + 1, i + w - 1, i + w + 1)

    private companion object {
        /** Below this a gradient is sensor noise or compression, not an outline. */
        const val MIN_MAGNITUDE = 0.06f
        const val LOW_THRESHOLD_RATIO = 0.4f
    }
}
