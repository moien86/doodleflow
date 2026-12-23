package com.doodleflow.feature.creations

import android.net.Uri
import android.util.Log
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.doodleflow.core.common.navigation.DoodleFlowRoutes
import com.doodleflow.core.domain.repository.DrawingRepository
import com.doodleflow.core.model.DrawingProject
import com.doodleflow.core.model.ProcessedDrawing
import dagger.hilt.android.lifecycle.HiltViewModel
import java.io.IOException
import javax.inject.Inject
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface CreationUiState {
    data object Loading : CreationUiState
    data object Missing : CreationUiState
    data class Ready(val project: DrawingProject, val drawing: ProcessedDrawing) : CreationUiState
}

sealed interface CreationEvent {
    data class Share(val uri: Uri) : CreationEvent
    data object Deleted : CreationEvent
    data class Message(val text: String) : CreationEvent
}

@HiltViewModel
class CreationViewModel @Inject constructor(
    savedState: SavedStateHandle,
    private val drawings: DrawingRepository,
    private val exporter: DrawingExporter,
) : ViewModel() {
    private val projectId: String = checkNotNull(savedState[DoodleFlowRoutes.ARG_PROJECT_ID])
    private val _events = Channel<CreationEvent>(Channel.BUFFERED)
    val events: Flow<CreationEvent> = _events.receiveAsFlow()

    val state: StateFlow<CreationUiState> = combine(
        drawings.observeProject(projectId),
        flow { emit(drawings.loadDrawing(projectId)) },
    ) { project, drawing ->
        if (project == null || drawing == null) CreationUiState.Missing else CreationUiState.Ready(project, drawing)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CreationUiState.Loading)

    fun rename(name: String) = launch { drawings.renameProject(projectId, name) }

    fun setFavorite(isFavorite: Boolean) = launch { drawings.setFavorite(projectId, isFavorite) }

    fun delete() = launch {
        drawings.deleteProject(projectId)
        _events.send(CreationEvent.Deleted)
    }

    fun saveTo(target: Uri) = export("Could not save the picture.") {
        exporter.saveTo(it.drawing, target)
        CreationEvent.Message("Saved")
    }

    fun share() = export("Could not prepare the picture.") {
        CreationEvent.Share(exporter.shareable(it.drawing, it.project.name))
    }

    private fun export(failure: String, block: suspend (CreationUiState.Ready) -> CreationEvent) = launch {
        val ready = state.value as? CreationUiState.Ready ?: return@launch
        val event = try {
            block(ready)
        } catch (error: IOException) {
            Log.w("DoodleFlow", failure, error)
            CreationEvent.Message(failure)
        }
        _events.send(event)
    }

    private fun launch(block: suspend () -> Unit) {
        viewModelScope.launch { block() }
    }
}
