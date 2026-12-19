package com.doodleflow.core.model

/** Display characteristics captured with a calibration; [widthPx]/[heightPx] are pixels in the current rotation. */
data class ScreenMetrics(
    val widthPx: Int,
    val heightPx: Int,
    val densityDpi: Int,
) {
    init {
        require(widthPx > 0 && heightPx > 0) { "screen size must be positive, got ${widthPx}x$heightPx" }
        require(densityDpi > 0) { "densityDpi must be positive, got $densityDpi" }
    }
}
