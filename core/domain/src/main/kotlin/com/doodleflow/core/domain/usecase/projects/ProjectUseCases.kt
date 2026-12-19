package com.doodleflow.core.domain.usecase.projects

import com.doodleflow.core.domain.repository.DrawingRepository
import com.doodleflow.core.model.DrawingProject
import com.doodleflow.core.model.DrawingStyle
import com.doodleflow.core.model.DrawingComplexity
import com.doodleflow.core.model.ProjectSource
import com.doodleflow.core.model.ProcessedDrawing
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import java.util.UUID

/** How many projects [ObserveRecentProjectsUseCase] returns by default. */
const val DEFAULT_RECENT_PROJECTS_LIMIT = 10

/** Creates metadata and optionally saves strokes. A project id is NOT an execution attempt id. */
class CreateProjectUseCase(
    private val repository: DrawingRepository,
    private val idGenerator: () -> String = { UUID.randomUUID().toString() },
    private val clock: () -> Long = { System.currentTimeMillis() },
) {
    suspend operator fun invoke(
        name: String,
        source: ProjectSource,
        style: DrawingStyle,
        complexity: DrawingComplexity,
        drawing: ProcessedDrawing? = null,
    ): DrawingProject {
        val now = clock()
        require(now >= 0) { "Creation time must not be negative" }
        val project = DrawingProject(idGenerator(), validatedName(name), source, style, complexity, now)
        repository.saveProject(project)
        if (drawing != null) repository.saveDrawing(project.id, drawing)
        return repository.getProject(project.id) ?: error("Saved project is unavailable")
    }

    /** Compatible template entry point; image callers must provide their actual URI. */
    suspend operator fun invoke(
        name: String,
        templateId: String? = null,
        drawing: ProcessedDrawing? = null,
        imageUri: String? = null,
        style: DrawingStyle = DrawingStyle.LINE_ART,
        complexity: DrawingComplexity = DrawingComplexity.MEDIUM,
    ): DrawingProject = invoke(name, projectSource(templateId, imageUri), style, complexity, drawing)
}

/** Direct lookup: not-found returns immediately rather than waiting on a never-ending Flow. */
class GetProjectUseCase(private val repository: DrawingRepository) {
    suspend operator fun invoke(projectId: String): DrawingProject? {
        require(projectId.isNotBlank()) { "Project id must not be blank" }
        return repository.getProject(projectId)
    }
}

/** Metadata and stored strokes only. No fabricated image dimensions, calibration or speed. */
data class LoadedProject(val project: DrawingProject, val drawing: ProcessedDrawing?)

class LoadProjectUseCase(private val repository: DrawingRepository) {
    suspend operator fun invoke(projectId: String): LoadedProject? {
        val project = GetProjectUseCase(repository)(projectId) ?: return null
        return LoadedProject(project, repository.loadDrawing(projectId))
    }
}

/** Saves explicitly supplied metadata and strokes; the repository preserves drawing references. */
class SaveDrawingResultUseCase(
    private val repository: DrawingRepository,
    private val clock: () -> Long = { System.currentTimeMillis() },
) {
    suspend operator fun invoke(
        projectId: String,
        name: String,
        drawing: ProcessedDrawing,
        templateId: String? = null,
        imageUri: String? = null,
        style: DrawingStyle? = null,
        complexity: DrawingComplexity? = null,
        source: ProjectSource? = null,
    ): DrawingProject {
        require(projectId.isNotBlank()) { "Project id must not be blank" }
        val existing = repository.getProject(projectId)
        val now = clock()
        require(now >= 0) { "Update time must not be negative" }
        val origin = source ?: if (templateId != null || imageUri != null) projectSource(templateId, imageUri)
            else requireNotNull(existing?.source) { "A new project requires its source" }
        val project = DrawingProject(
            id = projectId,
            name = validatedName(name),
            source = origin,
            style = style ?: requireNotNull(existing?.style) { "A new project requires its style" },
            complexity = complexity ?: requireNotNull(existing?.complexity) { "A new project requires its complexity" },
            createdAtMillis = existing?.createdAtMillis ?: now,
            updatedAtMillis = maxOf(now, existing?.updatedAtMillis ?: now),
        )
        // The current repository API has no cross-call transaction; do not invent one here.
        repository.saveProject(project)
        repository.saveDrawing(projectId, drawing)
        return repository.getProject(projectId) ?: error("Saved project is unavailable")
    }

    companion object {
        const val DEFAULT_PROJECT_NAME = "Untitled"
    }
}

/** Emits the most recently updated projects first, capped at [limit]. */
class ObserveRecentProjectsUseCase(private val repository: DrawingRepository) {
    operator fun invoke(limit: Int = DEFAULT_RECENT_PROJECTS_LIMIT): Flow<List<DrawingProject>> {
        require(limit > 0) { "limit must be positive" }
        return repository.observeProjects()
            .map { projects -> projects.sortedByDescending { it.updatedAtMillis }.take(limit) }
            .distinctUntilChanged()
    }
}

private fun validatedName(name: String): String = name.trim().also {
    require(it.isNotEmpty()) { "Project name must not be blank" }
}

private fun projectSource(templateId: String?, imageUri: String?): ProjectSource {
    require((templateId == null) != (imageUri == null)) { "Provide exactly one project source" }
    return if (templateId != null) ProjectSource.Template(templateId) else ProjectSource.Image(requireNotNull(imageUri))
}
