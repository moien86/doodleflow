package com.doodleflow.core.model

/** Display characteristics at calibration time; a calibration is only valid for matching metrics. */
data class ScreenMetrics(
    val widthPx: Int,
    val heightPx: Int,
    val densityDpi: Int,
)
