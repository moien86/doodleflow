package com.doodleflow.core.model

/**
 * Point in DRAWING space: normalized to 0.0..1.0 relative to the drawing area
 * (origin top-left, x right, y down). Never holds screen pixels; see [ScreenPoint].
 */
data class DrawingPoint(val x: Float, val y: Float) {
    init {
        require(x in 0f..1f && y in 0f..1f) { "drawing point must be normalized 0..1, got ($x, $y)" }
    }
}
