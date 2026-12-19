package com.doodleflow.core.model

/**
 * Point in SCREEN space, in physical pixels (origin top-left). Used only by calibration data.
 * Never store dp: the accessibility gesture API consumes pixels.
 */
data class ScreenPoint(val xPx: Float, val yPx: Float) {
    init {
        require(xPx >= 0f && yPx >= 0f) { "screen point must be non-negative pixels, got ($xPx, $yPx)" }
    }

    fun inside(screen: ScreenMetrics): Boolean = xPx < screen.widthPx && yPx < screen.heightPx
}
