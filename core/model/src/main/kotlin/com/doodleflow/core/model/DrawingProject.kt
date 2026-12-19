package com.doodleflow.core.model

data class DrawingProject(
    val id: String,
    val name: String,
    val createdAtMillis: Long,
    val templateId: String? = null,
    val drawing: ProcessedDrawing? = null,
)
