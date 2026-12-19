package com.doodleflow.core.model

/** Everything captured in the overlay calibration flow. All coordinates are screen pixels. */
data class OverlayCalibration(
    val screen: ScreenMetrics,
    val canvas: CanvasConfiguration,
    val palette: ColorPaletteConfiguration,
    val brush: BrushConfiguration,
    val calibratedAtMillis: Long,
)
