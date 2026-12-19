package com.doodleflow.core.model

data class ProcessingConfiguration(
    val complexity: DrawingComplexity = DrawingComplexity.MEDIUM,
    val targetWidth: Int = 1080,
    val targetHeight: Int = 1080,
    val invert: Boolean = false,
)
