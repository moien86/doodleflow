package com.doodleflow.core.database.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import com.doodleflow.core.database.entity.TemplateEntity
import kotlinx.coroutines.flow.Flow

/**
 * Access to the bundled template catalogue. Templates are read-only at runtime (they are seeded on
 * install/update, never edited from the UI), so the repository only ever consumes these reads plus the
 * upserts a seeder performs.
 */
@Dao
interface TemplateDao {
    /** All templates newest-import order, or only [category] when non-null. Never completes. */
    @Query(
        "SELECT * FROM templates " +
            "WHERE (:category IS NULL OR category = :category) " +
            "ORDER BY sort_order ASC, name ASC",
    )
    fun observeTemplates(category: String?): Flow<List<TemplateEntity>>

    @Query("SELECT * FROM templates WHERE id = :id")
    suspend fun findById(id: String): TemplateEntity?

    @Query("SELECT drawing_data_ref FROM templates WHERE id = :id")
    suspend fun findDrawingRef(id: String): String?

    @Upsert
    suspend fun upsert(template: TemplateEntity)

    @Upsert
    suspend fun upsertAll(templates: List<TemplateEntity>)
}
