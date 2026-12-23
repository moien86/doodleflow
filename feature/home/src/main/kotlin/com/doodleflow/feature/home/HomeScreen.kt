package com.doodleflow.feature.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.doodleflow.core.common.navigation.DoodleFlowRoutes
import com.doodleflow.core.designsystem.component.DfButton
import com.doodleflow.core.designsystem.component.DfButtonStyle
import com.doodleflow.core.designsystem.component.DfLogo
import com.doodleflow.core.designsystem.component.DfPaper
import com.doodleflow.core.designsystem.component.DfScreen
import com.doodleflow.core.designsystem.component.DfSectionHeader
import com.doodleflow.core.designsystem.component.DfTemplateCard
import com.doodleflow.core.designsystem.component.DfTokenBalance
import com.doodleflow.core.designsystem.component.DfWordmark
import com.doodleflow.core.designsystem.component.label
import com.doodleflow.core.designsystem.theme.DfIcons
import com.doodleflow.core.designsystem.theme.dfColors
import com.doodleflow.core.domain.pricing.TokenPricing
import com.doodleflow.core.model.ProcessedDrawing

/** [isVisible] is false while something else, like the splash screen, still covers Home. */
fun NavGraphBuilder.homeScreen(isVisible: () -> Boolean, onNavigate: (String) -> Unit) {
    composable(DoodleFlowRoutes.HOME) {
        val viewModel: HomeViewModel = hiltViewModel()
        val state by viewModel.state.collectAsStateWithLifecycle()
        HomeScreen(state, onNavigate)
        if (state.asksToShareUsage && isVisible()) ShareUsageDialog(viewModel::answerShareUsage)
    }
}

@Composable
private fun ShareUsageDialog(onAnswer: (Boolean) -> Unit) {
    AlertDialog(
        // Has to be answered once; both answers are one tap away.
        onDismissRequest = {},
        title = { Text("Help improve DoodleFlow?") },
        text = {
            Text(
                "DoodleFlow can send anonymous usage statistics to its server: which templates, styles and quality levels " +
                    "are used, token use, app and Android version, and language.\n\nYour photos, drawings and name always stay " +
                    "on this phone. You can change this in Settings.",
            )
        },
        confirmButton = { TextButton({ onAnswer(true) }) { Text("Share") } },
        dismissButton = { TextButton({ onAnswer(false) }) { Text("No thanks") } },
    )
}

@Composable
fun HomeScreen(state: HomeUiState, onNavigate: (String) -> Unit) {
    DfScreen {
        Header(state.balance, state.displayName, onNavigate)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 20.dp)) {
            Hero(state.hero, onNavigate)
            if (state.featured.isNotEmpty()) {
                DfSectionHeader(
                    "Featured Templates",
                    Modifier.padding(horizontal = 20.dp),
                    actionLabel = "See all",
                    onAction = { onNavigate(DoodleFlowRoutes.EXPLORE) },
                )
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(state.featured, key = { it.id }) { template ->
                        DfTemplateCard(
                            template = template,
                            categoryLabel = template.category.label,
                            cost = TokenPricing.costFor(template.complexity),
                            onClick = { onNavigate(DoodleFlowRoutes.editorForTemplate(template.id)) },
                            modifier = Modifier.width(164.dp),
                        )
                    }
                }
            }
            if (state.categories.isNotEmpty()) {
                DfSectionHeader("Categories", Modifier.padding(horizontal = 20.dp).padding(top = 12.dp))
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(state.categories, key = { it.category }) { tile ->
                        CategoryTileView(tile) { onNavigate(DoodleFlowRoutes.explore(tile.category.name)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun Header(balance: Int?, displayName: String, onNavigate: (String) -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(start = 20.dp, end = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        DfWordmark(Modifier.weight(1f), MaterialTheme.typography.headlineSmall)
        Box(
            Modifier
                .clip(CircleShape)
                .clickable(onClickLabel = "Open tokens", role = Role.Button) { onNavigate(DoodleFlowRoutes.TOKENS) }
                .heightIn(min = 48.dp)
                .padding(horizontal = 4.dp),
            contentAlignment = Alignment.Center,
        ) {
            DfTokenBalance(
                balance,
                Modifier
                    .background(MaterialTheme.dfColors.goldContainer, CircleShape)
                    .padding(start = 7.dp, end = 12.dp, top = 7.dp, bottom = 7.dp),
            )
        }
        Box(
            Modifier
                .size(48.dp)
                .clip(CircleShape)
                .clickable(onClickLabel = "Open settings", role = Role.Button) { onNavigate(DoodleFlowRoutes.SETTINGS) },
            contentAlignment = Alignment.Center,
        ) {
            Box(
                Modifier.size(38.dp).background(MaterialTheme.dfColors.brand, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                val initial = displayName.trim().firstOrNull()
                if (initial == null) {
                    Icon(DfIcons.User, "Profile", Modifier.size(20.dp), tint = Color.White)
                } else {
                    Text(initial.uppercase(), style = MaterialTheme.typography.titleSmall, color = Color.White)
                }
            }
        }
    }
}

@Composable
private fun Hero(drawing: ProcessedDrawing?, onNavigate: (String) -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1.25f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                buildAnnotatedString {
                    append("Turn anything ")
                    withStyle(SpanStyle(brush = MaterialTheme.dfColors.brand)) { append("into art.") }
                },
                style = MaterialTheme.typography.headlineLarge,
            )
            Text(
                "Choose a design, bring your image, and let DoodleFlow draw it for you.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Box(Modifier.weight(1f).aspectRatio(0.9f)) {
            DfPaper(drawing, Modifier.fillMaxSize().padding(8.dp).rotate(4f))
            DfLogo(Modifier.align(Alignment.BottomEnd).offset(x = 6.dp, y = 14.dp).size(104.dp), withTrail = false)
        }
    }
    Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        DfButton(
            "Create from Image",
            { onNavigate(DoodleFlowRoutes.IMPORT) },
            Modifier.fillMaxWidth(),
            icon = DfIcons.Image,
        )
        DfButton(
            "Explore Templates",
            { onNavigate(DoodleFlowRoutes.EXPLORE) },
            Modifier.fillMaxWidth(),
            style = DfButtonStyle.SECONDARY,
            icon = DfIcons.Sparkles,
        )
    }
    Spacer(Modifier.height(14.dp))
}

@Composable
private fun CategoryTileView(tile: CategoryTile, onClick: () -> Unit) {
    Column(
        Modifier.clip(RoundedCornerShape(18.dp)).clickable(role = Role.Button, onClick = onClick).padding(bottom = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(Modifier.size(78.dp).background(MaterialTheme.dfColors.tile, RoundedCornerShape(18.dp)).padding(7.dp)) {
            DfPaper(tile.cover, Modifier.fillMaxSize())
        }
        Text(tile.category.label, style = MaterialTheme.typography.labelMedium)
    }
}
