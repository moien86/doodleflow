package com.doodleflow.core.domain.repository

import com.doodleflow.core.model.DrawingTemplate

/** The template catalogue bundled with the app. */
interface TemplateRepository {
    suspend fun getTemplates(): List<DrawingTemplate>
    suspend fun getTemplate(templateId: String): DrawingTemplate?
}
