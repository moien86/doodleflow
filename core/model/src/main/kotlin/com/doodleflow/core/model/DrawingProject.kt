package com.doodleflow.core.model

/**
 * A finished drawing in "My Creations". The strokes are stored separately and loaded through
 * `DrawingRepository.loadDrawing(id)`, so listing creations stays cheap.
 */
data class DrawingProject(
    val id: String,
    val name: String,
    val source: ProjectSource,
    val style: DrawingStyle,
    val complexity: DrawingComplexity,
    val createdAtMillis: Long,
    val updatedAtMillis: Long = createdAtMillis,
    val isFavorite: Boolean = false,
    /** Null for templates, which are not traced. */
    val quality: DrawingQuality? = null,
) {
    init {
        require(id.isNotBlank()) { "project id must not be blank" }
        require(name.isNotBlank()) { "project name must not be blank" }
        require(updatedAtMillis >= createdAtMillis) {
            "updatedAtMillis ($updatedAtMillis) cannot precede createdAtMillis ($createdAtMillis)"
        }
    }
}
