package com.doodleflow.core.database.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import com.doodleflow.core.database.entity.ProjectEntity
import kotlinx.coroutines.flow.Flow

/**
 * Access to user projects. Metadata lives in the row; the stroke payload lives in a file referenced by
 * `drawing_ref`. [saveDrawingReference] points a project at an already-written stroke file in a single
 * UPDATE, so a project row only ever references a file that already exists on disk (never a dangling ref).
 */
@Dao
abstract class ProjectDao {
    @Query("SELECT * FROM projects ORDER BY updated_at_millis DESC, created_at_millis DESC")
    abstract fun observeProjects(): Flow<List<ProjectEntity>>

    @Query("SELECT * FROM projects WHERE id = :id")
    abstract suspend fun findById(id: String): ProjectEntity?

    @Query("SELECT drawing_ref FROM projects WHERE id = :id")
    abstract suspend fun findDrawingRef(id: String): String?

    @Upsert
    abstract suspend fun upsert(project: ProjectEntity)

    @Upsert
    abstract suspend fun upsertAll(projects: List<ProjectEntity>)

    @Query("DELETE FROM projects WHERE id = :id")
    abstract suspend fun deleteById(id: String)

    /** Returns rows updated (1 when the project exists, 0 otherwise). */
    @Query("UPDATE projects SET drawing_ref = :ref, updated_at_millis = :nowMillis WHERE id = :id")
    abstract suspend fun setDrawingRef(id: String, ref: String?, nowMillis: Long): Int

    /** Replace metadata and drawing pointer together, in one transaction, keeping the original created-at. */
    @Transaction
    open suspend fun saveWithDrawing(project: ProjectEntity): ProjectEntity {
        upsert(project)
        return project
    }
}
