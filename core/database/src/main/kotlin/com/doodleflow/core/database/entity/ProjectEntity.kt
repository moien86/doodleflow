package com.doodleflow.core.database.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Room row for a user-owned drawing ([com.doodleflow.core.model.DrawingProject]).
 *
 * [sourceType] + [sourceValue] are the persisted, discriminated form of the sealed
 * [com.doodleflow.core.model.ProjectSource]: `TEMPLATE` stores the template id in [sourceValue],
 * `IMAGE` stores the picked uri. Keeping one value column (instead of two nullable columns) means the
 * row cannot drift into an "unknown"/"both" source state, so a project is always reloadable after
 * restart. The stroke payload lives behind [drawingRef] in app storage, not in this row.
 *
 * No foreign key to [TemplateEntity]: bundled template ids are a soft reference. Templates are
 * re-seeded rather than deleted, and a hard FK would let a catalogue change cascade onto (or block)
 * user projects — the opposite of the "recoverable after restart / never lose user data" guarantee.
 */
@Entity(
    tableName = "projects",
    indices = [
        Index(value = ["updated_at_millis"]),
        Index(value = ["created_at_millis"]),
        Index(value = ["source_type", "source_value"]),
    ],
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

    /** Template id when [sourceType] is `TEMPLATE`, otherwise the image uri. Blank only for legacy rows. */
    @ColumnInfo(name = "source_value")
    val sourceValue: String,

    @ColumnInfo(name = "style")
    val style: String,

    @ColumnInfo(name = "complexity")
    val complexity: String,

    /** Reference to the saved stroke file (`drawing result reference`); null until a drawing is saved. */
    @ColumnInfo(name = "drawing_ref")
    val drawingRef: String?,

    @ColumnInfo(name = "created_at_millis")
    val createdAtMillis: Long,

    @ColumnInfo(name = "updated_at_millis")
    val updatedAtMillis: Long,
) {
    companion object {
        const val SOURCE_TYPE_TEMPLATE = "TEMPLATE"
        const val SOURCE_TYPE_IMAGE = "IMAGE"
    }
}
