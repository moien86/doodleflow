package com.doodleflow.core.domain.engine

import com.doodleflow.core.model.ProcessedDrawing
import com.doodleflow.core.model.ProcessingConfiguration

/** Turns sources into strokes. Pure image work: knows nothing about screens, gestures or tokens. */
interface ImageProcessingEngine {
    /**
     * Traces the photo behind [imageUri]. [onTracing] is invoked once the photo is decoded and tracing starts.
     * @throws com.doodleflow.core.common.DoodleFlowException.ImageProcessing when the photo cannot be read or
     * has nothing to trace.
     */
    suspend fun traceImage(
        imageUri: String,
        configuration: ProcessingConfiguration,
        onTracing: suspend () -> Unit = {},
    ): ProcessedDrawing

    /** Applies the chosen style and level of detail to a template's strokes. */
    suspend fun styleTemplate(
        template: ProcessedDrawing,
        configuration: ProcessingConfiguration,
        /** Fraction of the template's strokes to keep, most significant first. */
        detail: Float,
    ): ProcessedDrawing
}
