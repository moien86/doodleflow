package com.doodleflow.core.domain.engine

import com.doodleflow.core.model.ProcessedDrawing
import com.doodleflow.core.model.ProcessingConfiguration

/** Turns sources into strokes. Pure image work: knows nothing about screens, gestures or tokens. */
interface ImageProcessingEngine {
    /**
     * Traces the photo behind [imageUri]. [onStep] is called on a worker thread at the start
     * of every phase after decoding.
     * @throws com.doodleflow.core.common.DoodleFlowException.ImageProcessing when the photo cannot be read or
     * has nothing to trace.
     */
    suspend fun traceImage(
        imageUri: String,
        configuration: ProcessingConfiguration,
        onStep: (TraceStep) -> Unit = {},
    ): ProcessedDrawing

    /** Applies the chosen style and level of detail to a template's strokes. */
    suspend fun styleTemplate(
        template: ProcessedDrawing,
        configuration: ProcessingConfiguration,
        /** Fraction of the template's strokes to keep, most significant first. */
        detail: Float,
    ): ProcessedDrawing
}
