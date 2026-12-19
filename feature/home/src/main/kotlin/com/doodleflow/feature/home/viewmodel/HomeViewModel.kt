package com.doodleflow.feature.home.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.doodleflow.core.domain.usecase.projects.ObserveRecentProjectsUseCase
import com.doodleflow.core.domain.usecase.templates.ObserveTemplatesUseCase
import com.doodleflow.core.domain.usecase.tokens.EstimateTokenCostUseCase
import com.doodleflow.core.domain.usecase.tokens.ObserveTokenBalanceUseCase
import com.doodleflow.core.model.DrawingComplexity
import com.doodleflow.core.model.DrawingProject
import com.doodleflow.core.model.DrawingTemplate
import com.doodleflow.core.model.TokenBalance
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlin.coroutines.cancellation.CancellationException
import javax.inject.Inject

@HiltViewModel
class HomeViewModel @Inject constructor(
    private val observeRecentProjects: ObserveRecentProjectsUseCase,
    private val observeTemplates: ObserveTemplatesUseCase,
    private val observeTokenBalance: ObserveTokenBalanceUseCase,
    private val estimateTokenCost: EstimateTokenCostUseCase,
) : ViewModel() {

    private val _uiState = MutableStateFlow<HomeUiState>(HomeUiState.Loading)
    val uiState: StateFlow<HomeUiState> = _uiState.asStateFlow()

    private val _effects = Channel<HomeEffect>(Channel.BUFFERED)
    val effects: Flow<HomeEffect> = _effects.receiveAsFlow()

    init {
        observeHome()
    }

    private var homeJob: Job? = null

    private fun observeHome() {
        val previous = homeJob
        previous?.cancel()
        homeJob = viewModelScope.launch {
            previous?.join()
            val projects: Flow<Loaded<List<DrawingProject>>> =
                observeRecentProjects().logged("Could not load projects") { emptyList() }
            val templates: Flow<Loaded<List<DrawingTemplate>>> =
                observeTemplates().logged("Could not load templates") { emptyList() }
            val balance: Flow<Loaded<TokenBalance?>> =
                observeTokenBalance().logged("Could not load token balance") { null }

            combine(projects, templates, balance) { p, t, b ->
                HomeUiState.Content(
                    recentProjects = p.value,
                    featuredTemplates = t.value.take(FEATURED_TEMPLATE_COUNT),
                    balance = BalanceUiModel(
                        balance = b.value,
                        referenceCost = estimateTokenCost(DrawingComplexity.MEDIUM),
                    ),
                    message = p.error ?: t.error ?: b.error,
                )
            }.collect { state ->
                _uiState.value = state
            }
        }
    }

    fun onEvent(event: HomeEvent) {
        when (event) {
            HomeEvent.Retry -> {
                _uiState.value = HomeUiState.Loading
                observeHome()
            }
            is HomeEvent.ProjectSelected -> onProjectClicked(event.projectId)
            is HomeEvent.TemplateSelected -> onTemplateClicked(event.templateId)
            HomeEvent.NewDrawing -> onNewDrawingClicked()
            HomeEvent.OpenLibrary -> onLibraryClicked()
            HomeEvent.MessageShown -> {
                val current = _uiState.value
                if (current is HomeUiState.Content) _uiState.value = current.copy(message = null)
            }
        }
    }

    fun onProjectClicked(projectId: String) {
        _effects.trySend(HomeEffect.OpenEditor(projectId = projectId))
    }

    fun onTemplateClicked(templateId: String) {
        _effects.trySend(HomeEffect.OpenEditor(templateId = templateId))
    }

    fun onNewDrawingClicked() {
        _effects.trySend(HomeEffect.OpenEditor())
    }

    fun onLibraryClicked() {
        _effects.trySend(HomeEffect.OpenLibrary)
    }

    companion object {
        const val FEATURED_TEMPLATE_COUNT = 4
    }
}

/** A value from a stream that may have failed, with the failure recorded as data (not thrown). */
internal data class Loaded<T>(val value: T, val error: String? = null)

/**
 * Turns stream errors into data so one failing source does not cancel the combined state.
 * [empty] supplies the fallback value. Cancellation is never swallowed.
 */
internal fun <T> Flow<T>.logged(
    fallbackMessage: String,
    empty: () -> T,
): Flow<Loaded<T>> = map<T, Loaded<T>> { Loaded(it) }.catch { error ->
    if (error is CancellationException) throw error
    emit(Loaded(empty(), error.message ?: fallbackMessage))
}
