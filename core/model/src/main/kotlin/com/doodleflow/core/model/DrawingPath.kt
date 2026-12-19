package com.doodleflow.core.model

/**
 * One continuous stroke, in DRAWING space.
 * [colorIndex] indexes [ColorPaletteConfiguration.colorLocations] and [brushSizeIndex] is a brush
 * size within [BrushConfiguration.minSizeIndex]..[BrushConfiguration.maxSizeIndex]; both are resolved
 * to pixels by the drawing engine, never stored as pixels here.
 */
data class DrawingPath(
    val points: List<DrawingPoint>,
    val colorIndex: Int = 0,
    val brushSizeIndex: Int = 0,
) {
    init {
        require(points.size >= 2) { "a stroke needs at least two points to be dispatched, got ${points.size}" }
        require(colorIndex >= 0) { "colorIndex must be non-negative, got $colorIndex" }
        require(brushSizeIndex >= 0) { "brushSizeIndex must be non-negative, got $brushSizeIndex" }
    }

    val pointCount: Int get() = points.size
}
