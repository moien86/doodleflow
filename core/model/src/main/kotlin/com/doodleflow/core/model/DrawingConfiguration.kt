package com.doodleflow.core.model

/**
 * Everything the drawing engine needs from calibration: the calibrated geometry of one target canvas.
 * Contains no target-application identity — the engine is driven by pixels and timings only.
 */
data class DrawingConfiguration(
    val canvas: CanvasConfiguration,
    val palette: ColorPaletteConfiguration,
    val brush: BrushConfiguration,
)
