package com.doodleflow.feature.library.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.doodleflow.core.common.navigation.DoodleFlowRoutes
import com.doodleflow.core.designsystem.component.*
import com.doodleflow.core.designsystem.theme.DfSpacing
import com.doodleflow.core.domain.pricing.TokenPricing
import com.doodleflow.core.model.DrawingCategory
import com.doodleflow.feature.library.viewmodel.*

@Composable
fun LibraryScreen(onNavigate: (String) -> Unit, viewModel: LibraryViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectWhileStarted()
    DfCollectEffects(viewModel.effects) { effect ->
        when (effect) {
            is LibraryEffect.OpenTemplate -> onNavigate(DoodleFlowRoutes.editor(templateId = effect.templateId))
        }
    }
    DfAppScaffold("Template library", DoodleFlowRoutes.LIBRARY, onNavigate) { padding ->
        Column(Modifier.fillMaxSize().padding(padding), verticalArrangement = Arrangement.spacedBy(DfSpacing.md)) {
            DfSearchField(
                state.query, { viewModel.onEvent(LibraryEvent.QueryChanged(it)) },
                Modifier.fillMaxWidth().padding(horizontal = DfSpacing.lg), icon = Icons.Filled.Search,
            )
            LazyRow(
                contentPadding = PaddingValues(horizontal = DfSpacing.lg),
                horizontalArrangement = Arrangement.spacedBy(DfSpacing.sm),
            ) {
                item { DfSelectableChip("All", state.category == null, { viewModel.onEvent(LibraryEvent.CategorySelected(null)) }) }
                items(DrawingCategory.entries, key = { it.name }) { category ->
                    DfSelectableChip(DfLabels.enumName(category.name), state.category == category, {
                        viewModel.onEvent(LibraryEvent.CategorySelected(category))
                    })
                }
            }
            when {
                state.error != null -> DfErrorState("Templates could not be loaded", { viewModel.onEvent(LibraryEvent.Retry) }, message = state.error)
                state.isLoading -> DfLoadingScreen(label = "Loading templates")
                state.templates.isEmpty() -> DfEmptyState(
                    Icons.Filled.Search,
                    if (state.query.isBlank()) "No templates in this category" else "No matching templates",
                    message = "Try another category or clear your search.",
                    actionLabel = "Clear filters", onAction = {
                        viewModel.onEvent(LibraryEvent.QueryChanged(""))
                        viewModel.onEvent(LibraryEvent.CategorySelected(null))
                    },
                )
                else -> LazyVerticalGrid(
                    columns = GridCells.Adaptive(160.dp), modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(DfSpacing.lg),
                    verticalArrangement = Arrangement.spacedBy(DfSpacing.md),
                    horizontalArrangement = Arrangement.spacedBy(DfSpacing.md),
                ) {
                    items(state.templates, key = { it.id }) { template ->
                        DfCard(Modifier.fillMaxWidth(), onClick = { viewModel.onEvent(LibraryEvent.TemplateSelected(template.id)) }) {
                            Column(verticalArrangement = Arrangement.spacedBy(DfSpacing.sm)) {
                                DfUriThumbnail(template.thumbnailUri, "Preview of ${template.name}", Modifier.fillMaxWidth().aspectRatio(1f))
                                Text(template.name, style = MaterialTheme.typography.titleMedium)
                                Text(DfLabels.enumName(template.category.name), style = MaterialTheme.typography.bodySmall)
                                DfStatusChip(DfLabels.enumName(template.complexity.name))
                                DfTokenBadge(TokenPricing.costFor(template.complexity))
                                if (template.isPremium) DfStatusChip("Premium", tone = DfTone.Brand)
                            }
                        }
                    }
                }
            }
        }
    }
}
