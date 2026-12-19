package com.doodleflow.core.domain.repository

import com.doodleflow.core.model.DrawingCategory
import com.doodleflow.core.model.DrawingProject
import com.doodleflow.core.model.DrawingTemplate
import kotlinx.coroutines.flow.Flow

interface DrawingRepository {
    fun observeTemplates(category: DrawingCategory?): Flow<List<DrawingTemplate>>
    suspend fun getTemplate(templateId: String): DrawingTemplate?
    suspend fun saveProject(project: DrawingProject)
    fun observeProjects(): Flow<List<DrawingProject>>
}
