package com.doodleflow.core.database.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Room row for a library-shipped artwork entry ([com.doodleflow.core.model.DrawingTemplate]).
 *
 * Deliberately stores the large stroke payload outside the row: the drawing itself lives behind
 * [drawingDataRef] (an app file or `asset://` reference owned by `:core:data`), so browsing a
 * category never deserialises path blobs. Enum columns are stored by [Enum.name] and mapped back in
 * [com.doodleflow.core.database.mapper]; this keeps Room free of per-enum type converters and the
 * values human-inspectable in the schema.
 */
@Entity(
    tableName = "templates",
    indices = [Index(value = ["category"]), Index(value = ["name"])],
)
data class TemplateEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,

    @ColumnInfo(name = "name")
    val name: String,

    @ColumnInfo(name = "category")
    val category: String,

    @ColumnInfo(name = "style")
    val style: String,

    @ColumnInfo(name = "complexity")
    val complexity: String,

    @ColumnInfo(name = "thumbnail_uri")
    val thumbnailUri: String,

    @ColumnInfo(name = "is_premium", defaultValue = "0")
    val isPremium: Boolean,

    /** Reference to the stroke payload kept on disk; null when the template has no drawing data yet. */
    @ColumnInfo(name = "drawing_data_ref")
    val drawingDataRef: String?,

    /** Free-form, non-queryable attributes (tags, artist, source pack) as an opaque blob. */
    @ColumnInfo(name = "metadata")
    val metadata: String?,

    /** Manual sort position within a category; ties fall back to [name]. */
    @ColumnInfo(name = "sort_order", defaultValue = "0")
    val sortOrder: Int,
)
