package com.doodleflow.core.model

data class ProcessedDrawing(
    val paths: List<DrawingPath>,
    val aspectRatio: Float,
    val complexity: DrawingComplexity,
)
