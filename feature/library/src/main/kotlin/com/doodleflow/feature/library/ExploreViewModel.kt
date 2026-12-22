package com.doodleflow.feature.library

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.doodleflow.core.common.navigation.DoodleFlowRoutes
import com.doodleflow.core.domain.repository.TemplateRepository
import com.doodleflow.core.model.DrawingCategory
import com.doodleflow.core.model.DrawingTemplate
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn

data class ExploreUiState(
    val query: String = "",
    /** Null means every category. */
    val category: DrawingCategory? = null,
    /** Null while the catalogue is loading. */
    val templates: List<DrawingTemplate>? = null,
)

@HiltViewModel
class ExploreViewModel @Inject constructor(
    templates: TemplateRepository,
    private val savedState: SavedStateHandle,
) : ViewModel() {
    val state: StateFlow<ExploreUiState> = combine(
        flow { emit(templates.getTemplates()) },
        savedState.getStateFlow(QUERY, ""),
        // The navigation argument doubles as the current selection.
        savedState.getStateFlow<String?>(DoodleFlowRoutes.ARG_CATEGORY, null),
    ) { all, query, categoryName ->
        val category = DrawingCategory.entries.firstOrNull { it.name == categoryName }
        ExploreUiState(
            query = query,
            category = category,
            templates = all.filter {
                (category == null || it.category == category) && it.name.contains(query.trim(), ignoreCase = true)
            },
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ExploreUiState())

    fun search(query: String) {
        savedState[QUERY] = query
    }

    fun select(category: DrawingCategory?) {
        savedState[DoodleFlowRoutes.ARG_CATEGORY] = category?.name
    }

    private companion object {
        const val QUERY = "query"
    }
}
