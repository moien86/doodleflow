package com.doodleflow.core.model

import kotlin.math.roundToInt

/**
 * Screen-pixel geometry of the brush-size slider.
 * [start] and [end] lie on the track centreline; a touch at either extreme selects
 * [BrushConfiguration.minSizeIndex] or [BrushConfiguration.maxSizeIndex].
 */
data class BrushTrack(val start: ScreenPoint, val end: ScreenPoint) {
    init {
        require(start != end) { "a brush track needs two distinct endpoints" }
    }
}

/**
 * Calibrated brush control. Holds geometry only: stroke timing lives in [DrawingExecutionConfiguration].
 * The app must never assume a fixed position for this control; it is captured per device and per target layout.
 */
data class BrushConfiguration(
    val track: BrushTrack,
    val minSizeIndex: Int = 0,
    val maxSizeIndex: Int = MAX_SIZE_INDEX,
) {
    init {
        require(minSizeIndex >= 0) { "minSizeIndex must be non-negative, got $minSizeIndex" }
        require(maxSizeIndex > minSizeIndex) {
            "brush size range must ascend, got $minSizeIndex..$maxSizeIndex"
        }
    }

    /**
     * Screen position that selects [sizeIndex] on the calibrated track.
     * Linear along the centreline and clamped to the calibrated range, so out-of-range indices
     * degrade to the nearest end instead of dispatching an off-track gesture.
     */
    fun pointFor(sizeIndex: Int): ScreenPoint {
        val clamped = sizeIndex.coerceIn(minSizeIndex, maxSizeIndex)
        val fraction = (clamped - minSizeIndex).toFloat() / (maxSizeIndex - minSizeIndex)
        val s = track.start
        val e = track.end
        return ScreenPoint(
            s.xPx + (e.xPx - s.xPx) * fraction,
            s.yPx + (e.yPx - s.yPx) * fraction,
        )
    }

    /** Index a touch at [point] corresponds to, for round-tripping a captured calibration. */
    fun sizeIndexFor(point: ScreenPoint): Int {
        val dx = track.end.xPx - track.start.xPx
        val dy = track.end.yPx - track.start.yPx
        val squared = dx * dx + dy * dy
        val t = ((point.xPx - track.start.xPx) * dx + (point.yPx - track.start.yPx) * dy) / squared
        val fraction = t.coerceIn(0f, 1f)
        return minSizeIndex + fraction.times((maxSizeIndex - minSizeIndex)).roundToInt()
    }

    companion object {
        /** Drawings use brush sizes `0..MAX_SIZE_INDEX`, thinnest first. */
        const val MAX_SIZE_INDEX = 3
    }
}
