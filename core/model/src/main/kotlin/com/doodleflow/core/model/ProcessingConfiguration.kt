package com.doodleflow.core.model

/**
 * How [com.doodleflow.core.domain.engine.ImageProcessingEngine] should turn an image into strokes.
 * [complexity] here is a processing input only; the price of a run is read from the project it belongs to.
 */
data class ProcessingConfiguration(
    val style: DrawingStyle = DrawingStyle.LINE_ART,
    val complexity: DrawingComplexity = DrawingComplexity.MEDIUM,
    val targetWidth: Int = 1080,
    val targetHeight: Int = 1080,
    val invert: Boolean = false,
) {
    init {
        require(targetWidth > 0 && targetHeight > 0) {
            "processing target must be positive, got ${targetWidth}x$targetHeight"
        }
    }
}
