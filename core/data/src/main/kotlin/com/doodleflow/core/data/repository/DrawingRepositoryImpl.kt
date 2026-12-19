package com.doodleflow.core.data.repository

import com.doodleflow.core.database.dao.ProjectDao
import com.doodleflow.core.database.dao.TemplateDao
import com.doodleflow.core.database.entity.ProjectEntity
import com.doodleflow.core.database.entity.TemplateEntity
import com.doodleflow.core.database.mapper.toDomain
import com.doodleflow.core.database.mapper.toEntity
import com.doodleflow.core.data.store.DrawingDataStore
import com.doodleflow.core.data.support.TimeProvider
import com.doodleflow.core.domain.repository.DrawingRepository
import com.doodleflow.core.model.DrawingCategory
import com.doodleflow.core.model.DrawingProject
import com.doodleflow.core.model.DrawingTemplate
import com.doodleflow.core.model.ProcessedDrawing
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/**
 * Room + file-backed [DrawingRepository]. Metadata is read/written through Room; the stroke payload is kept
 * on disk via [DrawingDataStore] and referenced from the row, so library listings never deserialise path
 * blobs. Rows are mapped to domain models here and Room entities never escape into `:core:domain`.
 *
 * Ordering that guarantees reloadability: [saveDrawing] writes the file *first*, then records the reference in
 * a single-row update — so a project can list with no drawing yet, but can never point at a missing file.
 * [saveProject] preserves an existing drawing reference across a metadata edit (single upsert), so bumping a
 * name never orphans saved strokes.
 */
@Singleton
class DrawingRepositoryImpl @Inject constructor(
    private val templateDao: TemplateDao,
    private val projectDao: ProjectDao,
    private val store: DrawingDataStore,
    private val clock: TimeProvider,
) : DrawingRepository {

    override fun observeTemplates(category: DrawingCategory?): Flow<List<DrawingTemplate>> =
        templateDao.observeTemplates(category?.name).map { rows -> rows.map(TemplateEntity::toDomain) }

    override suspend fun getTemplate(templateId: String): DrawingTemplate? =
        templateDao.findById(templateId)?.toDomain()

    override suspend fun loadTemplateDrawing(templateId: String): ProcessedDrawing? {
        val ref = templateDao.findDrawingRef(templateId) ?: return null
        return store.read(ref)
    }

    override fun observeProjects(): Flow<List<DrawingProject>> =
        projectDao.observeProjects().map { rows -> rows.map(ProjectEntity::toDomain) }

    override suspend fun getProject(projectId: String): DrawingProject? =
        projectDao.findById(projectId)?.toDomain()

    override suspend fun saveProject(project: DrawingProject) {
        val now = clock.nowMillis()
        // The repository owns the "bump updatedAt" behaviour from the interface contract, clamped so it can
        // never precede createdAt (which the model forbids).
        val bumped = project.copy(updatedAtMillis = maxOf(now, project.createdAtMillis))
        val preservedRef = projectDao.findDrawingRef(project.id)
        projectDao.upsert(bumped.toEntity(drawingRef = preservedRef))
    }

    override suspend fun deleteProject(projectId: String) {
        val ref = projectDao.findDrawingRef(projectId)
        projectDao.deleteById(projectId)
        ref?.let { store.delete(it) }
    }

    override suspend fun loadDrawing(projectId: String): ProcessedDrawing? {
        val ref = projectDao.findDrawingRef(projectId) ?: return null
        return store.read(ref)
    }

    override suspend fun saveDrawing(projectId: String, drawing: ProcessedDrawing) {
        val ref = store.write(projectId, drawing)
        val rows = projectDao.setDrawingRef(projectId, ref, clock.nowMillis())
        if (rows == 0) {
            // No project row yet to point at the file. The blob is left intact for a subsequent saveProject;
            // we must not silently drop user strokes, and we must not invent a metadata row.
            return
        }
    }
}
