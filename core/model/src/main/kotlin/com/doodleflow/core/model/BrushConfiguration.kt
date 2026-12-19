package com.doodleflow.core.model

/** Screen-pixel location of the brush-size control, plus per-stroke timing. */
data class BrushConfiguration(
    val sizeControlLocation: ScreenPoint,
    val strokeDelayMs: Long = 16L,
)
