package com.doodleflow.core.domain.repository

import com.doodleflow.core.model.DrawingCategory
import com.doodleflow.core.model.DrawingProject
import com.doodleflow.core.model.DrawingTemplate
import com.doodleflow.core.model.ProcessedDrawing
import kotlinx.coroutines.flow.Flow

/**
 * Catalogue of bundled artwork and the user's saved projects.
 * Metadata and stroke data are deliberately loaded separately: browsing a library must not deserialise
 * every path blob, so listing returns [DrawingTemplate]/[DrawingProject] rows and the strokes come from
 * the `load*` calls.
 *
 * Implementations live in `:core:data`. Dev 4 owns the storage format for stroke data.
 */
interface DrawingRepository {
    /** Templates, optionally filtered by [category]; null means all categories. Never completes. */
    fun observeTemplates(category: DrawingCategory? = null): Flow<List<DrawingTemplate>>

    suspend fun getTemplate(templateId: String): DrawingTemplate?

    /** Strokes referenced by a template, or null when the template is unknown or its data is missing. */
    suspend fun loadTemplateDrawing(templateId: String): ProcessedDrawing?

    /** Project rows newest-first, enough for a library grid. Never completes. */
    fun observeProjects(): Flow<List<DrawingProject>>

    suspend fun getProject(projectId: String): DrawingProject?

    /** Insert or replace by [DrawingProject.id], bumping `updatedAtMillis`. */
    suspend fun saveProject(project: DrawingProject)

    suspend fun deleteProject(projectId: String)

    /** Strokes saved for a project, or null when nothing was saved yet. */
    suspend fun loadDrawing(projectId: String): ProcessedDrawing?

    /**
     * Replaces a project's strokes. Keep this in one transaction with any metadata write so a project
     * never lists without reloadable drawing data.
     */
    suspend fun saveDrawing(projectId: String, drawing: ProcessedDrawing)
}
