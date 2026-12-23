package com.doodleflow.core.domain.repository

import com.doodleflow.core.model.DrawingProject
import com.doodleflow.core.model.ProcessedDrawing
import kotlinx.coroutines.flow.Flow

/** The user's finished drawings. */
interface DrawingRepository {
    /** Newest first. */
    fun observeProjects(): Flow<List<DrawingProject>>
    fun observeProject(projectId: String): Flow<DrawingProject?>

    /** Null when the project does not exist or its stroke file is unreadable. */
    suspend fun loadDrawing(projectId: String): ProcessedDrawing?

    /** Stores strokes and metadata together: a listed project always has strokes behind it. */
    suspend fun createProject(project: DrawingProject, drawing: ProcessedDrawing)
    suspend fun renameProject(projectId: String, name: String)
    suspend fun setFavorite(projectId: String, isFavorite: Boolean)
    suspend fun deleteProject(projectId: String)
    suspend fun deleteAllProjects()

    /** Bytes used by saved strokes. */
    suspend fun storageUsedBytes(): Long
}
