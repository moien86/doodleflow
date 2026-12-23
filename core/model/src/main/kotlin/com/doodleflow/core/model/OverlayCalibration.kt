package com.doodleflow.core.model

/**
 * Where to draw on the target app's screen. All coordinates are physical pixels tied to [screen], captured
 * by the user in the overlay; no position is ever hard-coded for a particular app.
 * [canvas] is the area around the last drawing; `DrawingPlacement` says how the drawing lies in it.
 * [brush] is null when the user prefers to pick the brush size by hand.
 */
data class OverlayCalibration(
    val screen: ScreenMetrics,
    val canvas: CanvasBounds,
    val palette: ColorPaletteConfiguration = ColorPaletteConfiguration(),
    val brush: BrushConfiguration? = null,
    val calibratedAtMillis: Long,
) {
    /**
     * False as soon as the display changes (rotation, display-size setting, another screen) or when a stored
     * coordinate does not address the recorded screen.
     */
    fun isUsableOn(current: ScreenMetrics): Boolean =
        screen == current &&
            canvas.right <= screen.widthPx && canvas.bottom <= screen.heightPx &&
            palette.allInside(screen) &&
            (brush == null || (brush.track.start.inside(screen) && brush.track.end.inside(screen)))
}
