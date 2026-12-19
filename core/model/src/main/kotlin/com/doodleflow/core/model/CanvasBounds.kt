package com.doodleflow.core.model

/** Screen-pixel rectangle of the calibrated drawing area. Invariants: on-screen origin and positive area. */
data class CanvasBounds(
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int,
) {
    init {
        require(left >= 0 && top >= 0) { "canvas origin must be on-screen, got (left=$left, top=$top)" }
        require(right > left && bottom > top) { "canvas must have positive area, got ${right - left}x${bottom - top}" }
    }

    val widthPx: Int get() = right - left
    val heightPx: Int get() = bottom - top

    fun contains(point: ScreenPoint): Boolean =
        point.xPx >= left && point.xPx <= right && point.yPx >= top && point.yPx <= bottom
}
