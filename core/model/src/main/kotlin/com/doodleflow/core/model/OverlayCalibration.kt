package com.doodleflow.core.model

/**
 * Everything captured in the overlay calibration flow. All coordinates are screen pixels tied to [screen].
 * A calibration is only ever usable while [isValidFor] holds and [liesWithinScreen] holds; both are
 * re-checked by `OverlayCalibrationManager.validateCalibration()` before every run.
 */
data class OverlayCalibration(
    val screen: ScreenMetrics,
    val canvas: CanvasConfiguration,
    val palette: ColorPaletteConfiguration,
    val brush: BrushConfiguration,
    val calibratedAtMillis: Long,
) {
    /**
     * False as soon as the display configuration changes: rotation swaps width/height,
     * a display-size setting changes densityDpi, and another screen changes both.
     */
    fun isValidFor(current: ScreenMetrics): Boolean = screen == current

    /** Guards against stored coordinates that no longer address the recorded screen. */
    fun liesWithinScreen(): Boolean {
        val b = canvas.bounds
        if (b.right > screen.widthPx || b.bottom > screen.heightPx) return false
        if (!palette.allInside(screen)) return false
        return brush.track.start.inside(screen) && brush.track.end.inside(screen)
    }
}
