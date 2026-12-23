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
    /** Pure black strokes on pure white paper: shown and exported without greys or colours, with finer nibs. */
    val isBlackAndWhite: Boolean = false,
) {
    init {
        require(paths.isNotEmpty()) { "a processed drawing must contain at least one stroke" }
        require(aspectRatio > 0f && aspectRatio.isFinite()) { "aspectRatio must be positive and finite, got $aspectRatio" }
        require(!isBlackAndWhite || paths.all { it.colorIndex == 0 }) { "a black-and-white drawing cannot use coloured ink" }
    }

    val pathCount: Int get() = paths.size
    val pointCount: Int get() = paths.sumOf { it.pointCount }
}
