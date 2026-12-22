package com.doodleflow.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import com.doodleflow.core.database.entity.ProjectEntity
import kotlinx.coroutines.flow.Flow

/** Finished drawings. The strokes live in a file referenced by `drawing_ref`, written before the row is inserted. */
@Dao
interface ProjectDao {
    @Query("SELECT * FROM projects ORDER BY created_at_millis DESC, id")
    fun observeProjects(): Flow<List<ProjectEntity>>

    @Query("SELECT * FROM projects WHERE id = :id")
    fun observeProject(id: String): Flow<ProjectEntity?>

    @Query("SELECT drawing_ref FROM projects WHERE id = :id")
    suspend fun findDrawingRef(id: String): String?

    @Insert
    suspend fun insert(project: ProjectEntity)

    @Query("UPDATE projects SET name = :name, updated_at_millis = :nowMillis WHERE id = :id")
    suspend fun rename(id: String, name: String, nowMillis: Long)

    @Query("UPDATE projects SET is_favorite = :isFavorite WHERE id = :id")
    suspend fun setFavorite(id: String, isFavorite: Boolean)

    @Query("DELETE FROM projects WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM projects")
    suspend fun deleteAll()
}
