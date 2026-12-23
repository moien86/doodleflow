package com.doodleflow.engine.image

/** A traced line with the average thickness it has in the picture, in pixels. */
internal class InkLine(val line: Polyline, val thickness: Float)

/**
 * Flow-based difference of Gaussians (after Kang, Lee and Chui, "Coherent Line Drawing"). It looks for dark lines
 * across the flow and gathers evidence along it, so eyelids, lips and hair become long unbroken lines where a plain
 * edge detector returns two noisy sides of each.
 */
internal class CoherentLines(
    /** Half the thickness of the lines to find, in pixels. */
    private val sigma: Float,
    /** Fraction of pixels that may seed a line. */
    private val inkDensity: Float,
    private val focus: List<FocusArea>,
) {
    fun trace(image: GrayImage, flow: FlowField): List<InkLine> {
        val w = image.width
        val h = image.height
        val ink = threshold(alongFlow(acrossFlow(image, flow), flow, w, h), w, h)
        val depth = depthInside(ink, w, h)
        Thinning.thin(ink, w, h)
        return PixelLines.follow(ink, w, h).map { line ->
            var sum = 0f
            for (p in line) sum += depth[p.y.toInt() * w + p.x.toInt()]
            InkLine(line, 2f * sum / line.size)
        }
    }

    /** Positive where the pixel is darker than its surroundings on both sides of the flow. */
    private fun acrossFlow(image: GrayImage, flow: FlowField): FloatArray {
        val wide = gaussianKernel(sigma * 1.6f, reach = 2f)
        val radius = wide.size / 2
        val narrow = FloatArray(wide.size).also { padded ->
            val kernel = gaussianKernel(sigma, reach = 2f)
            kernel.copyInto(padded, radius - kernel.size / 2)
        }
        val weights = FloatArray(wide.size) { wide[it] - narrow[it] }
        val w = image.width
        val out = FloatArray(w * image.height)
        forEachRow(image.height) { y ->
            for (x in 0 until w) {
                val nx = -flow.y(x.toFloat(), y.toFloat())
                val ny = flow.x(x.toFloat(), y.toFloat())
                var sum = 0f
                for (k in -radius..radius) sum += weights[k + radius] * image.smoothAt(x + k * nx, y + k * ny)
                out[y * w + x] = sum
            }
        }
        return out
    }

    private fun alongFlow(response: FloatArray, flow: FlowField, w: Int, h: Int): FloatArray {
        val kernel = gaussianKernel(sigma * 3f, reach = 2f)
        val radius = kernel.size / 2
        val out = FloatArray(w * h)
        forEachRow(h) { y ->
            for (x in 0 until w) {
                var sum = kernel[radius] * response[y * w + x]
                for (side in intArrayOf(-1, 1)) {
                    var px = x.toFloat()
                    var py = y.toFloat()
                    var dx = side * flow.x(px, py)
                    var dy = side * flow.y(px, py)
                    for (k in 1..radius) {
                        px = (px + dx).coerceIn(0f, w - 1f)
                        py = (py + dy).coerceIn(0f, h - 1f)
                        sum += kernel[radius + k] * response[py.toInt() * w + px.toInt()]
                        // Directions have no sign of their own; keep going the way we came.
                        val nextX = flow.x(px, py)
                        val nextY = flow.y(px, py)
                        val sign = if (nextX * dx + nextY * dy < 0) -1 else 1
                        dx = sign * nextX
                        dy = sign * nextY
                    }
                }
                out[y * w + x] = sum
            }
        }
        return out
    }

    private fun threshold(response: FloatArray, w: Int, h: Int): BooleanArray {
        if (focus.isNotEmpty()) for (y in 0 until h) for (x in 0 until w) {
            response[y * w + x] *= 1f + 0.8f * focus.weightAt(x.toFloat(), y.toFloat())
        }
        val high = maxOf(strongest(response, (w * h * inkDensity).toInt()), MIN_RESPONSE)
        val low = high * 0.35f
        val ink = BooleanArray(w * h)
        val pending = ArrayDeque<Int>()
        for (y in 1 until h - 1) for (x in 1 until w - 1) {
            val seed = y * w + x
            if (ink[seed] || response[seed] < high) continue
            ink[seed] = true
            pending.addLast(seed)
            while (pending.isNotEmpty()) {
                for (n in PixelLines.neighbours(pending.removeLast(), w)) {
                    if (ink[n] || response[n] < low) continue
                    if (n % w == 0 || n % w == w - 1 || n < w || n >= w * (h - 1)) continue
                    ink[n] = true
                    pending.addLast(n)
                }
            }
        }
        return ink
    }

    /** The value that only [count] pixels exceed. A histogram, because sorting millions of floats is slow on a phone. */
    private fun strongest(response: FloatArray, count: Int): Float {
        val max = response.max()
        if (max <= 0f) return Float.MAX_VALUE
        val histogram = IntArray(2048)
        for (r in response) if (r > 0f) histogram[(r / max * (histogram.size - 1)).toInt()]++
        var seen = 0
        for (bin in histogram.indices.reversed()) {
            seen += histogram[bin]
            if (seen >= count) return bin * max / (histogram.size - 1)
        }
        return 0f
    }

    private companion object {
        /** Below this a "line" is grain or compression. */
        const val MIN_RESPONSE = 0.006f
    }
}

/** Bilinear sample. */
internal fun GrayImage.smoothAt(x: Float, y: Float): Float {
    val cx = x.coerceIn(0f, width - 1f)
    val cy = y.coerceIn(0f, height - 1f)
    val x0 = cx.toInt()
    val y0 = cy.toInt()
    val x1 = minOf(x0 + 1, width - 1)
    val y1 = minOf(y0 + 1, height - 1)
    val top = mix(values[y0 * width + x0], values[y0 * width + x1], cx - x0)
    val bottom = mix(values[y1 * width + x0], values[y1 * width + x1], cx - x0)
    return mix(top, bottom, cy - y0)
}

/** Approximate distance from each set pixel to the nearest clear one, in two passes. */
private fun depthInside(ink: BooleanArray, w: Int, h: Int): FloatArray {
    val depth = FloatArray(w * h) { if (ink[it]) Float.MAX_VALUE else 0f }
    fun relax(i: Int, n: Int, cost: Float) {
        if (depth[n] + cost < depth[i]) depth[i] = depth[n] + cost
    }
    for (y in 1 until h - 1) for (x in 1 until w - 1) {
        val i = y * w + x
        if (!ink[i]) continue
        relax(i, i - 1, 1f)
        relax(i, i - w, 1f)
        relax(i, i - w - 1, 1.4f)
        relax(i, i - w + 1, 1.4f)
    }
    for (y in h - 2 downTo 1) for (x in w - 2 downTo 1) {
        val i = y * w + x
        if (!ink[i]) continue
        relax(i, i + 1, 1f)
        relax(i, i + w, 1f)
        relax(i, i + w + 1, 1.4f)
        relax(i, i + w - 1, 1.4f)
    }
    return depth
}

/** Zhang-Suen thinning: wears shapes down to centre lines one pixel wide without breaking them. */
internal object Thinning {
    fun thin(ink: BooleanArray, w: Int, h: Int) {
        // Only pixels that are still set can change, so later rounds get cheaper and cheaper.
        var alive = ink.indices.filter { ink[it] }.toIntArray()
        val doomed = IntArray(alive.size)
        var changed = true
        while (changed) {
            changed = false
            for (phase in 0..1) {
                var count = 0
                for (i in alive) if (ink[i] && removable(ink, i, w, phase)) doomed[count++] = i
                for (k in 0 until count) ink[doomed[k]] = false
                if (count > 0) changed = true
            }
            alive = alive.filter { ink[it] }.toIntArray()
        }
    }

    private fun removable(ink: BooleanArray, i: Int, w: Int, phase: Int): Boolean {
        val n = ink[i - w]
        val ne = ink[i - w + 1]
        val e = ink[i + 1]
        val se = ink[i + w + 1]
        val s = ink[i + w]
        val sw = ink[i + w - 1]
        val west = ink[i - 1]
        val nw = ink[i - w - 1]
        fun bit(b: Boolean) = if (b) 1 else 0
        val neighbours = bit(n) + bit(ne) + bit(e) + bit(se) + bit(s) + bit(sw) + bit(west) + bit(nw)
        if (neighbours < 2 || neighbours > 6) return false
        val rises = bit(!n && ne) + bit(!ne && e) + bit(!e && se) + bit(!se && s) +
            bit(!s && sw) + bit(!sw && west) + bit(!west && nw) + bit(!nw && n)
        if (rises != 1) return false
        return if (phase == 0) !(n && e && s) && !(e && s && west) else !(n && e && west) && !(n && s && west)
    }
}
