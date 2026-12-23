package com.doodleflow.engine.image

import java.util.stream.IntStream
import kotlin.math.ceil
import kotlin.math.exp

/** Single-channel image with values 0..1. */
internal class GrayImage(val width: Int, val height: Int, val values: FloatArray) {
    operator fun get(x: Int, y: Int): Float =
        values[y.coerceIn(0, height - 1) * width + x.coerceIn(0, width - 1)]
}

/** Runs [row] for every row on all cores. Rows must not depend on each other, which also keeps results deterministic. */
internal inline fun forEachRow(height: Int, crossinline row: (Int) -> Unit) =
    IntStream.range(0, height).parallel().forEach { row(it) }

internal fun gaussianKernel(sigma: Float, reach: Float = 2.5f): FloatArray {
    val radius = ceil(sigma * reach).toInt().coerceAtLeast(1)
    val kernel = FloatArray(radius * 2 + 1) { exp(-((it - radius) * (it - radius)) / (2 * sigma * sigma)) }
    val total = kernel.sum()
    for (i in kernel.indices) kernel[i] /= total
    return kernel
}

internal fun GrayImage.blurred(sigma: Float): GrayImage {
    val kernel = gaussianKernel(sigma)
    val radius = kernel.size / 2
    val w = width
    val h = height
    val across = FloatArray(w * h)
    forEachRow(h) { y ->
        val at = y * w
        for (x in 0 until w) {
            var sum = 0f
            for (k in -radius..radius) sum += kernel[k + radius] * values[at + (x + k).coerceIn(0, w - 1)]
            across[at + x] = sum
        }
    }
    val out = FloatArray(w * h)
    // Whole rows at a time: walking down columns would miss the cache on every read.
    forEachRow(h) { y ->
        for (k in -radius..radius) {
            val weight = kernel[k + radius]
            val from = (y + k).coerceIn(0, h - 1) * w
            for (x in 0 until w) out[y * w + x] += weight * across[from + x]
        }
    }
    return GrayImage(w, h, out)
}

/** Mean over a square window. The cost does not depend on [radius]. */
internal fun boxMean(source: FloatArray, w: Int, h: Int, radius: Int): FloatArray {
    val across = FloatArray(w * h)
    forEachRow(h) { y ->
        val at = y * w
        var sum = 0f
        for (x in 0..minOf(radius, w - 1)) sum += source[at + x]
        for (x in 0 until w) {
            across[at + x] = sum / (minOf(w - 1, x + radius) - maxOf(0, x - radius) + 1)
            if (x + radius + 1 < w) sum += source[at + x + radius + 1]
            if (x - radius >= 0) sum -= source[at + x - radius]
        }
    }
    val out = FloatArray(w * h)
    val sums = FloatArray(w)
    for (y in 0..minOf(radius, h - 1)) for (x in 0 until w) sums[x] += across[y * w + x]
    for (y in 0 until h) {
        val rows = minOf(h - 1, y + radius) - maxOf(0, y - radius) + 1
        val enters = y + radius + 1
        val leaves = y - radius
        for (x in 0 until w) {
            out[y * w + x] = sums[x] / rows
            if (enters < h) sums[x] += across[enters * w + x]
            if (leaves >= 0) sums[x] -= across[leaves * w + x]
        }
    }
    return out
}

/**
 * Guided filter: removes grain and skin texture but keeps edges sharp, which a Gaussian blur cannot. Contrast below
 * roughly the square root of [epsilon] counts as texture.
 */
internal fun GrayImage.edgePreservingSmoothed(radius: Int, epsilon: Float): GrayImage {
    val n = values.size
    val mean = boxMean(values, width, height, radius)
    val a = boxMean(FloatArray(n) { values[it] * values[it] }, width, height, radius)
    val b = FloatArray(n)
    for (i in 0 until n) {
        val variance = a[i] - mean[i] * mean[i]
        a[i] = variance / (variance + epsilon)
        b[i] = mean[i] * (1 - a[i])
    }
    val meanA = boxMean(a, width, height, radius)
    val meanB = boxMean(b, width, height, radius)
    return GrayImage(width, height, FloatArray(n) { (meanA[it] * values[it] + meanB[it]).coerceIn(0f, 1f) })
}

/**
 * Contrast-limited adaptive histogram equalisation: brings out detail in shadows and highlights. [clip] limits how
 * steep the local curve may get, so flat walls and skies do not turn into noise. [amount] blends with the original.
 */
internal fun GrayImage.locallyEqualised(tiles: Int, clip: Float, amount: Float): GrayImage {
    val tileW = width.toFloat() / tiles
    val tileH = height.toFloat() / tiles
    val curves = Array(tiles * tiles) { FloatArray(BINS) }
    forEachRow(tiles * tiles) { t ->
        val x0 = (t % tiles * tileW).toInt()
        val x1 = ((t % tiles + 1) * tileW).toInt().coerceIn(x0 + 1, width.coerceAtLeast(x0 + 1))
        val y0 = (t / tiles * tileH).toInt()
        val y1 = ((t / tiles + 1) * tileH).toInt().coerceIn(y0 + 1, height.coerceAtLeast(y0 + 1))
        val histogram = FloatArray(BINS)
        for (y in y0 until y1) for (x in x0 until x1) histogram[(this[x, y] * (BINS - 1)).toInt()] += 1f
        val count = (x1 - x0) * (y1 - y0)
        val limit = clip * count / BINS
        var excess = 0f
        for (i in 0 until BINS) if (histogram[i] > limit) {
            excess += histogram[i] - limit
            histogram[i] = limit
        }
        var sum = 0f
        for (i in 0 until BINS) {
            sum += histogram[i] + excess / BINS
            curves[t][i] = sum / count
        }
    }
    val out = FloatArray(width * height)
    forEachRow(height) { y ->
        val ty = ((y + 0.5f) / tileH - 0.5f).coerceIn(0f, tiles - 1f)
        val top = ty.toInt()
        val bottom = minOf(top + 1, tiles - 1)
        for (x in 0 until width) {
            val tx = ((x + 0.5f) / tileW - 0.5f).coerceIn(0f, tiles - 1f)
            val left = tx.toInt()
            val right = minOf(left + 1, tiles - 1)
            val value = values[y * width + x]
            val bin = (value * (BINS - 1)).toInt()
            val upper = mix(curves[top * tiles + left][bin], curves[top * tiles + right][bin], tx - left)
            val lower = mix(curves[bottom * tiles + left][bin], curves[bottom * tiles + right][bin], tx - left)
            out[y * width + x] = mix(value, mix(upper, lower, ty - top), amount).coerceIn(0f, 1f)
        }
    }
    return GrayImage(width, height, out)
}

internal fun mix(a: Float, b: Float, t: Float): Float = a + (b - a) * t

private const val BINS = 256
