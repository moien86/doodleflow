package com.doodleflow.core.model

/** How a source is turned into strokes. */
data class ProcessingConfiguration(
    val style: DrawingStyle = DrawingStyle.SKETCH,
    val complexity: DrawingComplexity = DrawingComplexity.MEDIUM,
    /** Shade light areas instead of dark ones; for photos taken against a dark background. */
    val invert: Boolean = false,
    val quality: DrawingQuality = DrawingQuality.MAX,
    /** Longest side of the working image, in pixels. Previews use a smaller value than final drawings. */
    val workingSizePx: Int = quality.workingSizePx,
) {
    init {
        require(workingSizePx in 32..2048) { "workingSizePx must be within 32..2048, got $workingSizePx" }
    }

    companion object {
        const val PREVIEW_SIZE_PX = 384
    }
}
