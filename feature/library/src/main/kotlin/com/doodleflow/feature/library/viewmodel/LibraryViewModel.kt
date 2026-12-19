package com.doodleflow.feature.library.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.doodleflow.core.domain.usecase.templates.FilterTemplatesUseCase
import com.doodleflow.core.domain.usecase.templates.ObserveTemplatesUseCase
import com.doodleflow.core.model.DrawingCategory
import com.doodleflow.core.model.DrawingTemplate
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.coroutines.cancellation.CancellationException
import javax.inject.Inject

/**
 * Template library: one long-lived collection, not a new collector per category change.
 *
 * [observeTemplates] is subscribed to the category StateFlow through `flatMapLatest`, so a
 * category change cancels the previous repository subscription before starting the new one,
 * and the whole pipeline is bound to [viewModelScope] (it ends with the ViewModel). The text
 * query is applied in memory over the category's list because the repository contract has
 * no text-search parameter.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class LibraryViewModel @Inject constructor(
    private val observeTemplates: ObserveTemplatesUseCase,
    private val filterTemplates: FilterTemplatesUseCase,
) : ViewModel() {

    private val _uiState = MutableStateFlow(LibraryUiState(isLoading = true))
    val uiState: StateFlow<LibraryUiState> = _uiState.asStateFlow()

    private val _effects = Channel<LibraryEffect>(Channel.BUFFERED)
    val effects: Flow<LibraryEffect> = _effects.receiveAsFlow()

    private val query = MutableStateFlow("")
    private val category = MutableStateFlow<DrawingCategory?>(null)

    /** Bumped by [retry] so the repository subscription is re-created even for the same category. */
    private val retryTick = MutableStateFlow(0)

    /** The category's templates as last delivered by the repository. */
    private var categoryTemplates: List<DrawingTemplate> = emptyList()

    init {
        viewModelScope.launch {
            combine(category, retryTick) { selected, _ -> selected }
                .flatMapLatest { selected ->
                    observeTemplates(selected)
                        .map { TemplateLoad(selected, it) }
                        .catch { error ->
                            if (error is CancellationException) throw error
                            emit(TemplateLoad(selected, error = error.message ?: "Could not load templates"))
                        }
                }
                .combine(query) { load, text -> load to text }
                .collect { (load, text) ->
                    if (load.category != category.value) return@collect
                    if (load.error == null) categoryTemplates = load.templates
                    _uiState.update {
                        it.copy(
                            templates = filterTemplates(categoryTemplates, text, load.category),
                            isLoading = false,
                            error = load.error,
                        )
                    }
                }
        }
    }

    fun onEvent(event: LibraryEvent) {
        when (event) {
            is LibraryEvent.QueryChanged -> {
                query.value = event.query
                _uiState.update { state ->
                    state.copy(
                        query = event.query,
                        templates = filterTemplates(categoryTemplates, event.query, state.category),
                    )
                }
            }
            is LibraryEvent.CategorySelected -> {
                if (_uiState.value.category != event.category) {
                    categoryTemplates = emptyList()
                    _uiState.update {
                        it.copy(category = event.category, templates = emptyList(), isLoading = true, error = null)
                    }
                    category.value = event.category
                }
            }
            is LibraryEvent.TemplateSelected -> onTemplateClicked(event.templateId)
            LibraryEvent.Retry -> {
                _uiState.update { it.copy(isLoading = true, error = null) }
                retryTick.update { it + 1 }
            }
        }
    }

    private data class TemplateLoad(
        val category: DrawingCategory?,
        val templates: List<DrawingTemplate> = emptyList(),
        val error: String? = null,
    )

    fun onTemplateClicked(templateId: String) {
        _effects.trySend(LibraryEffect.OpenTemplate(templateId))
    }
}
