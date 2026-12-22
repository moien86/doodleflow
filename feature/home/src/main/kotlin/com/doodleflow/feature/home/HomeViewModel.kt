package com.doodleflow.feature.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.doodleflow.core.domain.repository.SettingsRepository
import com.doodleflow.core.domain.repository.TemplateRepository
import com.doodleflow.core.domain.repository.TokenRepository
import com.doodleflow.core.model.DrawingCategory
import com.doodleflow.core.model.DrawingTemplate
import com.doodleflow.core.model.ProcessedDrawing
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn

data class HomeUiState(
    val balance: Int? = null,
    val displayName: String = "",
    val hero: ProcessedDrawing? = null,
    val featured: List<DrawingTemplate> = emptyList(),
    val categories: List<CategoryTile> = emptyList(),
)

data class CategoryTile(val category: DrawingCategory, val cover: ProcessedDrawing)

@HiltViewModel
class HomeViewModel @Inject constructor(
    templates: TemplateRepository,
    tokens: TokenRepository,
    settings: SettingsRepository,
) : ViewModel() {
    val state: StateFlow<HomeUiState> = combine(
        flow { emit(templates.getTemplates()) },
        tokens.observeBalance(),
        settings.settings,
    ) { all, balance, preferences ->
        HomeUiState(
            balance = balance.available,
            displayName = preferences.displayName,
            hero = all.firstOrNull { it.id == HERO_TEMPLATE }?.drawing,
            featured = all.take(FEATURED_COUNT),
            // The simplest artwork stays readable at tile size.
            categories = DrawingCategory.entries.mapNotNull { category ->
                all.filter { it.category == category }
                    .minByOrNull { it.drawing.pointCount }
                    ?.let { CategoryTile(category, it.drawing) }
            },
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeUiState())

    private companion object {
        const val HERO_TEMPLATE = "cute-cat"
        const val FEATURED_COUNT = 6
    }
}
