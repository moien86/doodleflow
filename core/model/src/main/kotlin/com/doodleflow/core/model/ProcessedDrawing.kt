package com.doodleflow.core.model

/**
 * Engine-agnostic result of image processing: the strokes that reproduce a source, in drawing space.
 * Deliberately carries no complexity and no token price. [com.doodleflow.core.domain.pricing.TokenPricing]
 * is the only pricing authority and it is keyed by `DrawingProject.complexity`, so a processed drawing
 * can never disagree with what was charged for it.
 */
data class ProcessedDrawing(
    val paths: List<DrawingPath>,
    val aspectRatio: Float,
) {
    init {
        require(paths.isNotEmpty()) { "a processed drawing must contain at least one stroke" }
        require(aspectRatio > 0f && aspectRatio.isFinite()) { "aspectRatio must be positive and finite, got $aspectRatio" }
    }

    val pathCount: Int get() = paths.size
    val pointCount: Int get() = paths.sumOf { it.pointCount }
}
