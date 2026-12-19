package com.doodleflow.core.database.mapper

import com.doodleflow.core.database.entity.TemplateEntity
import com.doodleflow.core.model.DrawingCategory
import com.doodleflow.core.model.DrawingComplexity
import com.doodleflow.core.model.DrawingStyle
import com.doodleflow.core.model.DrawingTemplate

/**
 * Explicit [TemplateEntity] <-> [DrawingTemplate] mapping.
 *
 * Only the fields the domain model exposes are surfaced here; the storage-only columns
 * (`drawing_data_ref`, `metadata`, `sort_order`) stay in the data layer and are read directly by the
 * repository, so Room never leaks a column into `:core:domain`. Enum columns are keyed by [Enum.name];
 * an unrecognised value throws rather than guessing, so a bad seed is caught at import instead of being
 * silently re-categorised.
 */
fun TemplateEntity.toDomain(): DrawingTemplate = DrawingTemplate(
    id = id,
    name = name,
    category = enumValueOf(category),
    style = enumValueOf(style),
    complexity = enumValueOf(complexity),
    thumbnailUri = thumbnailUri,
    isPremium = isPremium,
)

/** Build a storable row for seeding/importing a bundled template; strokes live behind [drawingDataRef]. */
fun DrawingTemplate.toEntity(
    drawingDataRef: String? = null,
    metadata: String? = null,
    sortOrder: Int = 0,
): TemplateEntity = TemplateEntity(
    id = id,
    name = name,
    category = category.name,
    style = style.name,
    complexity = complexity.name,
    thumbnailUri = thumbnailUri,
    isPremium = isPremium,
    drawingDataRef = drawingDataRef,
    metadata = metadata,
    sortOrder = sortOrder,
)
