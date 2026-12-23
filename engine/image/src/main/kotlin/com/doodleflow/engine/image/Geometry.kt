package com.doodleflow.engine.image

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.random.Random

/** Point in working-image space; converted to normalized drawing space only when a drawing is built. */
internal data class Vec(val x: Float, val y: Float)

internal typealias Polyline = List<Vec>

internal fun Polyline.length(): Float {
    var sum = 0f
    for (i in 1 until size) sum += hypot(this[i].x - this[i - 1].x, this[i].y - this[i - 1].y)
    return sum
}

/** Moving average that keeps both endpoints, removing the staircase left by pixel tracing. */
internal fun Polyline.smoothed(radius: Int = 2): Polyline {
    if (size < 4) return this
    return List(size) { i ->
        val r = minOf(radius, i, lastIndex - i)
        var x = 0f
        var y = 0f
        for (j in i - r..i + r) {
            x += this[j].x
            y += this[j].y
        }
        Vec(x / (2 * r + 1), y / (2 * r + 1))
    }
}

/** Ramer-Douglas-Peucker: drops points that deviate less than [tolerance] from the simplified line. */
internal fun Polyline.simplified(tolerance: Float): Polyline {
    if (size < 3) return this
    val keep = BooleanArray(size)
    keep[0] = true
    keep[lastIndex] = true
    val pending = ArrayDeque<IntRange>()
    pending.addLast(0..lastIndex)
    while (pending.isNotEmpty()) {
        val range = pending.removeLast()
        var farthest = -1
        var maxDistance = tolerance
        for (i in range.first + 1 until range.last) {
            val d = distanceToSegment(this[i], this[range.first], this[range.last])
            if (d > maxDistance) {
                maxDistance = d
                farthest = i
            }
        }
        if (farthest >= 0) {
            keep[farthest] = true
            pending.addLast(range.first..farthest)
            pending.addLast(farthest..range.last)
        }
    }
    return filterIndexed { i, _ -> keep[i] }
}

private fun distanceToSegment(p: Vec, a: Vec, b: Vec): Float {
    val dx = b.x - a.x
    val dy = b.y - a.y
    val squared = dx * dx + dy * dy
    if (squared == 0f) return hypot(p.x - a.x, p.y - a.y)
    val t = (((p.x - a.x) * dx + (p.y - a.y) * dy) / squared).coerceIn(0f, 1f)
    return hypot(p.x - (a.x + t * dx), p.y - (a.y + t * dy))
}

/** Points at most [step] apart, so a later [wobbled] has something to bend. */
internal fun Polyline.resampled(step: Float): Polyline = buildList {
    add(this@resampled.first())
    for (i in 1 until this@resampled.size) {
        val a = this@resampled[i - 1]
        val b = this@resampled[i]
        val pieces = (hypot(b.x - a.x, b.y - a.y) / step).toInt() + 1
        for (k in 1..pieces) {
            val t = k.toFloat() / pieces
            add(Vec(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t))
        }
    }
}

/** Slow sideways drift of up to [amplitude], which is what makes a line look drawn by hand. */
internal fun Polyline.wobbled(amplitude: Float, wavelength: Float, random: Random): Polyline {
    val phaseX = random.nextFloat() * TWO_PI
    val phaseY = random.nextFloat() * TWO_PI
    var travelled = 0f
    return mapIndexed { i, p ->
        if (i > 0) travelled += hypot(p.x - this[i - 1].x, p.y - this[i - 1].y)
        val angle = travelled / wavelength * TWO_PI
        Vec(p.x + amplitude * sin(angle + phaseX), p.y + amplitude * cos(angle * 0.83f + phaseY))
    }
}

/**
 * Orders strokes so each one starts near where the previous ended, reversing them when that is closer.
 * Keeps the simulated hand from jumping across the canvas.
 */
internal fun <T> orderedByProximity(items: List<T>, line: (T) -> Polyline, reversed: (T) -> T): List<T> {
    // Flat arrays: with thousands of strokes this loop runs millions of times.
    val ends = FloatArray(items.size * 4)
    items.forEachIndexed { i, item ->
        val points = line(item)
        ends[i * 4] = points.first().x
        ends[i * 4 + 1] = points.first().y
        ends[i * 4 + 2] = points.last().x
        ends[i * 4 + 3] = points.last().y
    }
    val remaining = IntArray(items.size) { it }
    val result = ArrayList<T>(items.size)
    var x = 0f
    var y = 0f
    for (left in items.size downTo 1) {
        var best = 0
        var bestDistance = Float.MAX_VALUE
        var flip = false
        for (slot in 0 until left) {
            val at = remaining[slot] * 4
            val toStart = abs(ends[at] - x) + abs(ends[at + 1] - y)
            val toEnd = abs(ends[at + 2] - x) + abs(ends[at + 3] - y)
            if (minOf(toStart, toEnd) < bestDistance) {
                bestDistance = minOf(toStart, toEnd)
                best = slot
                flip = toEnd < toStart
            }
        }
        // Swap-remove: order inside `remaining` does not matter.
        val chosen = remaining[best]
        remaining[best] = remaining[left - 1]
        result += if (flip) reversed(items[chosen]) else items[chosen]
        x = ends[chosen * 4 + if (flip) 0 else 2]
        y = ends[chosen * 4 + if (flip) 1 else 3]
    }
    return result
}

internal const val TWO_PI = 6.2831855f
