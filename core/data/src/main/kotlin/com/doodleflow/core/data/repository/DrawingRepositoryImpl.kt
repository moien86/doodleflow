package com.doodleflow.core.data.repository

import com.doodleflow.core.data.store.DrawingDataStore
import com.doodleflow.core.data.support.TimeProvider
import com.doodleflow.core.database.dao.ProjectDao
import com.doodleflow.core.database.entity.ProjectEntity
import com.doodleflow.core.database.mapper.toDomain
import com.doodleflow.core.database.mapper.toEntity
import com.doodleflow.core.domain.repository.DrawingRepository
import com.doodleflow.core.model.DrawingProject
import com.doodleflow.core.model.ProcessedDrawing
import javax.inject.Inject
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Metadata in Room, strokes in files. The file is always written before the row that points at it and deleted
 * after it, so a listed project can never reference a missing file.
 */
class DrawingRepositoryImpl @Inject constructor(
    private val dao: ProjectDao,
    private val store: DrawingDataStore,
    private val clock: TimeProvider,
) : DrawingRepository {
    private val files = Mutex()

    override fun observeProjects(): Flow<List<DrawingProject>> =
        dao.observeProjects().map { rows -> rows.map(ProjectEntity::toDomain) }

    override fun observeProject(projectId: String): Flow<DrawingProject?> =
        dao.observeProject(projectId).map { it?.toDomain() }

    override suspend fun loadDrawing(projectId: String): ProcessedDrawing? =
        dao.findDrawingRef(projectId)?.let { store.read(it) }

    override suspend fun createProject(project: DrawingProject, drawing: ProcessedDrawing) {
        // Deleting everything must not run between the two halves of a save.
        files.withLock {
            val ref = store.write(project.id, drawing)
            try {
                dao.insert(project.toEntity(ref))
            } catch (error: Throwable) {
                withContext(NonCancellable) { store.delete(ref) }
                throw error
            }
        }
    }

    override suspend fun renameProject(projectId: String, name: String) {
        require(name.isNotBlank()) { "project name must not be blank" }
        dao.rename(projectId, name.trim(), clock.nowMillis())
    }

    override suspend fun setFavorite(projectId: String, isFavorite: Boolean) = dao.setFavorite(projectId, isFavorite)

    override suspend fun deleteProject(projectId: String) {
        val ref = dao.findDrawingRef(projectId)
        dao.deleteById(projectId)
        ref?.let { store.delete(it) }
    }

    override suspend fun deleteAllProjects() {
        files.withLock {
            dao.deleteAll()
            store.deleteAll()
        }
    }

    override suspend fun storageUsedBytes(): Long = store.sizeBytes()
}
