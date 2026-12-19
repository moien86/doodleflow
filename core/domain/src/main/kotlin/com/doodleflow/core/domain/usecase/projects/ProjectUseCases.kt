package com.doodleflow.core.domain.usecase.projects

import com.doodleflow.core.domain.repository.DrawingRepository
import com.doodleflow.core.model.DrawingProject
import com.doodleflow.core.model.ProcessedDrawing
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.map
import java.util.UUID

/** How many projects [ObserveRecentProjectsUseCase] returns by default. */
const val DEFAULT_RECENT_PROJECTS_LIMIT = 10

/**
 * Creates a new project with a stable, caller-visible id and the current time.
 * Ids are generated here (not in a repository) so the same id can be used as the token
 * operation reference before the project is saved.
 */
class CreateProjectUseCase(
    private val repository: DrawingRepository,
    private val idGenerator: () -> String = { UUID.randomUUID().toString() },
    private val clock: () -> Long = { System.currentTimeMillis() },
) {
    suspend operator fun invoke(
        name: String,
        templateId: String? = null,
        drawing: ProcessedDrawing? = null,
    ): DrawingProject {
        val trimmed = name.trim()
        require(trimmed.isNotEmpty()) { "Project name must not be blank" }
        val project = DrawingProject(
            id = idGenerator(),
            name = trimmed,
            createdAtMillis = clock(),
            templateId = templateId,
            drawing = drawing,
        )
        repository.saveProject(project)
        return project
    }
}

/** Loads one project by id from the observed project list, or `null` when absent. */
class GetProjectUseCase(private val repository: DrawingRepository) {
    suspend operator fun invoke(projectId: String): DrawingProject? =
        repository.observeProjects().firstProject(projectId)
}

/**
 * Attaches the processed drawing to a project and persists it. The project is looked up first;
 * when it does not exist a new one is created under the same id so results are never lost.
 */
class SaveDrawingResultUseCase(
    private val repository: DrawingRepository,
    private val clock: () -> Long = { System.currentTimeMillis() },
) {
    suspend operator fun invoke(
        projectId: String,
        name: String,
        drawing: ProcessedDrawing,
        templateId: String? = null,
    ): DrawingProject {
        val existing = repository.observeProjects().firstProject(projectId)
        val project = existing?.copy(drawing = drawing)
            ?: DrawingProject(
                id = projectId,
                name = name.trim().ifEmpty { DEFAULT_PROJECT_NAME },
                createdAtMillis = clock(),
                templateId = templateId,
                drawing = drawing,
            )
        repository.saveProject(project)
        return project
    }

    companion object {
        const val DEFAULT_PROJECT_NAME = "Untitled"
    }
}

/** Emits the most recently created projects first, capped at [limit]. */
class ObserveRecentProjectsUseCase(private val repository: DrawingRepository) {
    operator fun invoke(limit: Int = DEFAULT_RECENT_PROJECTS_LIMIT): Flow<List<DrawingProject>> {
        require(limit > 0) { "limit must be positive" }
        return repository.observeProjects()
            .map { projects -> projects.sortedByDescending { it.createdAtMillis }.take(limit) }
            .distinctUntilChanged()
    }
}

private suspend fun Flow<List<DrawingProject>>.firstProject(id: String): DrawingProject? =
    firstOrNull { projects -> projects.any { it.id == id } }
        ?.firstOrNull { it.id == id }
