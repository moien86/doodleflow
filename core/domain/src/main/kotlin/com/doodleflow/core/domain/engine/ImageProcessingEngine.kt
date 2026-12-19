package com.doodleflow.core.domain.engine

import com.doodleflow.core.model.ImageInput
import com.doodleflow.core.model.ProcessedDrawing
import com.doodleflow.core.model.ProcessingConfiguration

/**
 * Turns a source image into normalised strokes, with no knowledge of screens, calibration or gestures.
 * Implementations live in `:engine:image`.
 */
interface ImageProcessingEngine {
    /**
     * @throws com.doodleflow.core.common.DoodleFlowException.ImageProcessing when the uri cannot be read,
     * the decode fails, or the source yields no usable strokes.
     */
    suspend fun processImage(input: ImageInput, configuration: ProcessingConfiguration): ProcessedDrawing
}
