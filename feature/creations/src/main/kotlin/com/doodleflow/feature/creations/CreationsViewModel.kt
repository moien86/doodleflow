package com.doodleflow.feature.creations

import android.util.LruCache
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.doodleflow.core.domain.repository.DrawingRepository
import com.doodleflow.core.model.DrawingProject
import com.doodleflow.core.model.ProcessedDrawing
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class CreationFilter { ALL, RECENT, FAVORITES }

enum class CreationSort { NEWEST, OLDEST, NAME }

data class CreationsQuery(
    val filter: CreationFilter = CreationFilter.ALL,
    val sort: CreationSort = CreationSort.NEWEST,
    val text: String = "",
) {
    fun apply(projects: List<DrawingProject>, nowMillis: Long): List<DrawingProject> = projects
        .filter {
            when (filter) {
                CreationFilter.ALL -> true
                CreationFilter.RECENT -> nowMillis - it.createdAtMillis < RECENT_MILLIS
                CreationFilter.FAVORITES -> it.isFavorite
            } && it.name.contains(text.trim(), ignoreCase = true)
        }
        .sortedWith(
            when (sort) {
                CreationSort.NEWEST -> compareByDescending { it.createdAtMillis }
                CreationSort.OLDEST -> compareBy { it.createdAtMillis }
                CreationSort.NAME -> compareBy(String.CASE_INSENSITIVE_ORDER) { it.name }
            },
        )

    companion object {
        const val RECENT_MILLIS = 7L * 24 * 60 * 60 * 1000
    }
}

data class CreationsUiState(
    val query: CreationsQuery = CreationsQuery(),
    /** Null while loading. */
    val projects: List<DrawingProject>? = null,
    /** True when the user has no creations at all, as opposed to none that match [query]. */
    val hasNone: Boolean = false,
)

@HiltViewModel
class CreationsViewModel @Inject constructor(private val drawings: DrawingRepository) : ViewModel() {
    private val query = MutableStateFlow(CreationsQuery())
    private val thumbnails = LruCache<String, ProcessedDrawing>(THUMBNAILS_IN_MEMORY)

    val state: StateFlow<CreationsUiState> = combine(drawings.observeProjects(), query) { projects, query ->
        CreationsUiState(query, query.apply(projects, System.currentTimeMillis()), projects.isEmpty())
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CreationsUiState())

    fun updateQuery(transform: (CreationsQuery) -> CreationsQuery) = query.update(transform)

    suspend fun drawing(projectId: String): ProcessedDrawing? =
        thumbnails[projectId] ?: drawings.loadDrawing(projectId)?.also { thumbnails.put(projectId, it) }

    fun rename(projectId: String, name: String) = launch { drawings.renameProject(projectId, name) }

    fun setFavorite(projectId: String, isFavorite: Boolean) = launch { drawings.setFavorite(projectId, isFavorite) }

    fun delete(projectId: String) = launch { drawings.deleteProject(projectId) }

    private fun launch(block: suspend () -> Unit) {
        viewModelScope.launch { block() }
    }

    private companion object {
        const val THUMBNAILS_IN_MEMORY = 40
    }
}
