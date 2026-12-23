package com.doodleflow.core.database.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Room row for a [com.doodleflow.core.model.DrawingProject]. [sourceType] and [sourceValue] are the stored form
 * of the sealed [com.doodleflow.core.model.ProjectSource].
 */
@Entity(
    tableName = "projects",
    indices = [Index(value = ["created_at_millis"])],
)
data class ProjectEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,

    @ColumnInfo(name = "name")
    val name: String,

    /** `TEMPLATE` or `IMAGE`; see [com.doodleflow.core.model.ProjectSource]. */
    @ColumnInfo(name = "source_type")
    val sourceType: String,

    /** Template id when [sourceType] is `TEMPLATE`, otherwise the image uri. */
    @ColumnInfo(name = "source_value")
    val sourceValue: String,

    @ColumnInfo(name = "style")
    val style: String,

    @ColumnInfo(name = "complexity")
    val complexity: String,

    /** File holding the strokes, owned by `:core:data`. */
    @ColumnInfo(name = "drawing_ref")
    val drawingRef: String,

    @ColumnInfo(name = "created_at_millis")
    val createdAtMillis: Long,

    @ColumnInfo(name = "updated_at_millis")
    val updatedAtMillis: Long,
    @ColumnInfo(name = "is_favorite")
    val isFavorite: Boolean,

    /** Null for templates. Since version 2. */
    @ColumnInfo(name = "quality")
    val quality: String? = null,
) {
    companion object {
        const val SOURCE_TYPE_TEMPLATE = "TEMPLATE"
        const val SOURCE_TYPE_IMAGE = "IMAGE"
    }
}
