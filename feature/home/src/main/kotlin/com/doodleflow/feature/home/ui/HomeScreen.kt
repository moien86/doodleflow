package com.doodleflow.feature.home.ui

import android.text.format.DateUtils
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import com.doodleflow.feature.home.viewmodel.*

@Composable
fun HomeScreen(onNavigate: (String) -> Unit, viewModel: HomeViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectWhileStarted()
    DfCollectEffects(viewModel.effects) { effect ->
        when (effect) {
            is HomeEffect.OpenEditor -> onNavigate(DoodleFlowRoutes.editor(effect.templateId, effect.projectId))
            HomeEffect.OpenLibrary -> onNavigate(DoodleFlowRoutes.LIBRARY)
        }
    }
    DfAppScaffold("DoodleFlow", DoodleFlowRoutes.HOME, onNavigate) { padding ->
        when (val current = state) {
            HomeUiState.Loading -> DfLoadingScreen(Modifier.padding(padding), "Loading your workspace")
            is HomeUiState.Error -> DfErrorState(
                title = "Home could not be loaded", message = current.message,
                onRetry = { viewModel.onEvent(HomeEvent.Retry) }, modifier = Modifier.padding(padding),
            )
            is HomeUiState.Content -> LazyColumn(
                modifier = Modifier.fillMaxSize().padding(padding),
                contentPadding = PaddingValues(DfSpacing.lg),
                verticalArrangement = Arrangement.spacedBy(DfSpacing.md),
            ) {
                item {
                    DfCard(Modifier.fillMaxWidth()) {
                        Column(verticalArrangement = Arrangement.spacedBy(DfSpacing.sm)) {
                            Text("Your workspace", style = MaterialTheme.typography.headlineSmall)
                            DfTokenBadge(current.balance.balance?.available, label = "Available")
                            Text("Browse a template or import an image. Preview before you spend.")
                            DfButton("Import image", { viewModel.onEvent(HomeEvent.NewDrawing) })
                            DfButton("Browse templates", { viewModel.onEvent(HomeEvent.OpenLibrary) }, variant = DfButtonVariant.Tonal)
                        }
                    }
                }
                current.message?.let { message ->
                    item { DfMessageBanner(message, actionLabel = "Dismiss", onAction = { viewModel.onEvent(HomeEvent.MessageShown) }) }
                }
                item { DfSectionHeader("Featured templates") }
                if (current.featuredTemplates.isEmpty()) {
                    item { Text("No featured templates are available yet.") }
                }
                items(current.featuredTemplates, key = { "template:${it.id}" }) { template ->
                    DfCard(Modifier.fillMaxWidth(), onClick = { viewModel.onEvent(HomeEvent.TemplateSelected(template.id)) }) {
                        Column(verticalArrangement = Arrangement.spacedBy(DfSpacing.sm)) {
                            DfUriThumbnail(template.thumbnailUri, "Preview of ${template.name}", Modifier.fillMaxWidth().height(160.dp))
                            Text(template.name, style = MaterialTheme.typography.titleMedium)
                            Text(DfLabels.enumName(template.category.name))
                            DfStatusChip(DfLabels.enumName(template.complexity.name))
                            DfTokenBadge(TokenPricing.costFor(template.complexity))
                            if (template.isPremium) DfStatusChip("Premium", tone = DfTone.Brand)
                        }
                    }
                }
                item { DfSectionHeader("Recent projects") }
                if (current.recentProjects.isEmpty()) {
                    item { Text("No saved projects yet. Create a preview and save it in the editor.") }
                }
                items(current.recentProjects, key = { "project:${it.id}" }) { project ->
                    DfCard(Modifier.fillMaxWidth(), onClick = { viewModel.onEvent(HomeEvent.ProjectSelected(project.id)) }) {
                        Column(verticalArrangement = Arrangement.spacedBy(DfSpacing.xs)) {
                            Text(project.name, style = MaterialTheme.typography.titleMedium)
                            Text(DfLabels.enumName(project.style.name) + " · " + DfLabels.enumName(project.complexity.name))
                            Text(DateUtils.getRelativeTimeSpanString(project.updatedAtMillis).toString(), style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }
    }
}
