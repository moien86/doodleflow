package com.doodleflow.engine.image

import kotlin.math.abs

/** Turns one-pixel-wide lines of a binary image into polylines. */
internal object PixelLines {
    /** Consumes [edge], turning pixels into polylines. Starts at open ends so a line is not cut in half. */
    fun follow(edge: BooleanArray, w: Int, h: Int): List<Polyline> {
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

    /** Only valid away from the image border; callers keep the outermost pixels clear. */
    fun neighbours(i: Int, w: Int) =
        intArrayOf(i - 1, i + 1, i - w, i + w, i - w - 1, i - w + 1, i + w - 1, i + w + 1)
}
