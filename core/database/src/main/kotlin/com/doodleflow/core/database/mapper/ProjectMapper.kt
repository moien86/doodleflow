package com.doodleflow.core.database.mapper

import com.doodleflow.core.database.entity.ProjectEntity
import com.doodleflow.core.model.DrawingComplexity
import com.doodleflow.core.model.DrawingProject
import com.doodleflow.core.model.DrawingStyle
import com.doodleflow.core.model.ProjectSource

/**
 * Explicit [ProjectEntity] <-> [DrawingProject] mapping. The persisted discriminator pair
 * (`source_type`, `source_value`) is reconstructed into the sealed [ProjectSource] here and nowhere else,
 * so the single-row representation and the domain sum type cannot drift.
 */
fun ProjectEntity.toDomain(): DrawingProject = DrawingProject(
    id = id,
    name = name,
    source = when (sourceType) {
        ProjectEntity.SOURCE_TYPE_TEMPLATE -> ProjectSource.Template(sourceValue)
        ProjectEntity.SOURCE_TYPE_IMAGE -> ProjectSource.Image(sourceValue)
        else -> error("unknown project source type '$sourceType' for project $id")
    },
    style = enumValueOf(style),
    complexity = enumValueOf(complexity),
    createdAtMillis = createdAtMillis,
    updatedAtMillis = updatedAtMillis,
)

/**
 * Build a storable row from a domain project. The drawing-result reference is passed in separately because
 * it is owned by the blob store, not the domain model; [existingDrawingRef] preserves the prior reference
 * on a metadata-only update so a project never loses its pointer to already-saved strokes.
 */
fun DrawingProject.toEntity(
    drawingRef: String?,
): ProjectEntity {
    val (type, value) = when (val s = source) {
        is ProjectSource.Template -> ProjectEntity.SOURCE_TYPE_TEMPLATE to s.templateId
        is ProjectSource.Image -> ProjectEntity.SOURCE_TYPE_IMAGE to s.imageUri
    }
    return ProjectEntity(
        id = id,
        name = name,
        sourceType = type,
        sourceValue = value,
        style = style.name,
        complexity = complexity.name,
        drawingRef = drawingRef,
        createdAtMillis = createdAtMillis,
        updatedAtMillis = updatedAtMillis,
    )
}
