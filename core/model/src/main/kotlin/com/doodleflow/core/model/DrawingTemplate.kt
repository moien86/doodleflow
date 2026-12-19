package com.doodleflow.core.model

data class DrawingTemplate(
    val id: String,
    val name: String,
    val category: DrawingCategory,
    val complexity: DrawingComplexity,
    val paths: List<DrawingPath>,
)
