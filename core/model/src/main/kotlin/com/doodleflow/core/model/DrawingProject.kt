package com.doodleflow.core.model

/**
 * A user-owned drawing that can be saved, listed and reloaded.
 * [complexity] is the single authority for what the run costs: charge `TokenPricing.costFor(project.complexity)`
 * and never re-derive a price from the strokes. The strokes themselves are persisted through
 * `DrawingRepository.saveDrawing(projectId, ...)` and reloaded with `loadDrawing(projectId)`; this model
 * carries no storage path, so Dev 4 owns the on-disk format.
 */
data class DrawingProject(
    val id: String,
    val name: String,
    val source: ProjectSource,
    val style: DrawingStyle,
    val complexity: DrawingComplexity,
    val createdAtMillis: Long,
    val updatedAtMillis: Long = createdAtMillis,
) {
    init {
        require(id.isNotBlank()) { "project id must not be blank" }
        require(name.isNotBlank()) { "project name must not be blank" }
        require(updatedAtMillis >= createdAtMillis) {
            "updatedAtMillis ($updatedAtMillis) cannot precede createdAtMillis ($createdAtMillis)"
        }
    }
}
