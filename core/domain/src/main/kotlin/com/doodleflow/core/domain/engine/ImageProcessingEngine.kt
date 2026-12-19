package com.doodleflow.core.domain.engine

import com.doodleflow.core.model.ImageInput
import com.doodleflow.core.model.ProcessedDrawing
import com.doodleflow.core.model.ProcessingConfiguration

interface ImageProcessingEngine {
    suspend fun processImage(input: ImageInput, configuration: ProcessingConfiguration): ProcessedDrawing
}
