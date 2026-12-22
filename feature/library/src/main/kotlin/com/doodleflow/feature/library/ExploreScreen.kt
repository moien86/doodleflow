package com.doodleflow.feature.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavType
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
import com.doodleflow.core.common.navigation.DoodleFlowRoutes
import com.doodleflow.core.designsystem.component.DfChip
import com.doodleflow.core.designsystem.component.DfLoading
import com.doodleflow.core.designsystem.component.DfMessage
import com.doodleflow.core.designsystem.component.DfScreen
import com.doodleflow.core.designsystem.component.DfSearchField
import com.doodleflow.core.designsystem.component.DfTemplateCard
import com.doodleflow.core.designsystem.component.DfTopBar
import com.doodleflow.core.designsystem.component.label
import com.doodleflow.core.designsystem.theme.DfIcons
import com.doodleflow.core.domain.pricing.TokenPricing
import com.doodleflow.core.model.DrawingCategory

fun NavGraphBuilder.exploreScreen(onNavigate: (String) -> Unit) {
    composable(
        DoodleFlowRoutes.EXPLORE_PATTERN,
        arguments = listOf(
            navArgument(DoodleFlowRoutes.ARG_CATEGORY) {
                type = NavType.StringType
                nullable = true
            },
        ),
    ) {
        val viewModel: ExploreViewModel = hiltViewModel()
        val state by viewModel.state.collectAsStateWithLifecycle()
        ExploreScreen(
            state = state,
            onSearch = viewModel::search,
            onSelect = viewModel::select,
            onOpen = { onNavigate(DoodleFlowRoutes.editorForTemplate(it)) },
        )
    }
}

@Composable
fun ExploreScreen(
    state: ExploreUiState,
    onSearch: (String) -> Unit,
    onSelect: (DrawingCategory?) -> Unit,
    onOpen: (templateId: String) -> Unit,
) {
    DfScreen {
        DfTopBar("Explore Designs")
        DfSearchField(state.query, "Search templates…", onSearch, Modifier.padding(horizontal = 20.dp))
        LazyRow(
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item { DfChip("All", state.category == null, { onSelect(null) }) }
            items(DrawingCategory.entries) { DfChip(it.label, state.category == it, { onSelect(it) }) }
        }
        val templates = state.templates
        when {
            templates == null -> DfLoading()
            templates.isEmpty() -> DfMessage(
                DfIcons.Explore,
                "No templates found",
                text = "Try another word, or look in all categories.",
            )
            else -> LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 150.dp),
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(templates, key = { it.id }) { template ->
                    DfTemplateCard(
                        template = template,
                        categoryLabel = template.category.label,
                        cost = TokenPricing.costFor(template.complexity),
                        onClick = { onOpen(template.id) },
                    )
                }
            }
        }
    }
}
