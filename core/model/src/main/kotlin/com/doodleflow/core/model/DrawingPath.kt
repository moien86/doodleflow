package com.doodleflow.core.model

/** One continuous stroke. Points are normalized (0..1) relative to the drawing area. */
data class DrawingPath(
    val points: List<DrawingPoint>,
    val colorIndex: Int = 0,
    val brushSizeIndex: Int = 0,
)
