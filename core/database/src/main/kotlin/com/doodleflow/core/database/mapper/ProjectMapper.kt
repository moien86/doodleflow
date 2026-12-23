package com.doodleflow.core.database.mapper

import com.doodleflow.core.database.entity.ProjectEntity
import com.doodleflow.core.model.DrawingComplexity
import com.doodleflow.core.model.DrawingProject
import com.doodleflow.core.model.DrawingQuality
import com.doodleflow.core.model.DrawingStyle
import com.doodleflow.core.model.ProjectSource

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
    isFavorite = isFavorite,
    quality = quality?.let { enumValueOf<DrawingQuality>(it) },
)

fun DrawingProject.toEntity(
    drawingRef: String,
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
        isFavorite = isFavorite,
        quality = quality?.name,
    )
}
