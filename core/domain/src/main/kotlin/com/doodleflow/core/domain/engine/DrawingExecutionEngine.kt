package com.doodleflow.core.domain.engine

import com.doodleflow.core.model.DrawingConfiguration
import com.doodleflow.core.model.DrawingProgress
import com.doodleflow.core.model.ProcessedDrawing
import kotlinx.coroutines.flow.Flow

interface DrawingExecutionEngine {
    suspend fun startDrawing(drawing: ProcessedDrawing, configuration: DrawingConfiguration)
    suspend fun pauseDrawing()
    suspend fun resumeDrawing()
    suspend fun stopDrawing()
    fun observeProgress(): Flow<DrawingProgress>
}
