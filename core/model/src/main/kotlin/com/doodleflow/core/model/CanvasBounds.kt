package com.doodleflow.core.model

/** Screen-pixel rectangle of the target app's drawing canvas (left < right, top < bottom). */
data class CanvasBounds(
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int,
)
