package com.doodleflow.feature.editor

import androidx.activity.compose.BackHandler
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavType
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
import com.doodleflow.core.common.navigation.DoodleFlowRoutes
import com.doodleflow.core.designsystem.theme.DoodleFlowTheme
import com.doodleflow.core.designsystem.theme.dfColors
import com.doodleflow.core.domain.usecase.GenerationStage
import com.doodleflow.core.domain.usecase.GenerationState

fun NavGraphBuilder.editorScreens(
    onNavigate: (String) -> Unit,
    onBack: () -> Unit,
    /** Shows the finished drawing and drops the editor from the back stack. */
    onGenerated: (projectId: String) -> Unit,
) {
    composable(DoodleFlowRoutes.IMPORT) {
        ImportScreen(onBack = onBack, onContinue = { onNavigate(DoodleFlowRoutes.editorForImage(it)) })
    }
    composable(
        DoodleFlowRoutes.EDITOR_PATTERN,
        arguments = listOf(DoodleFlowRoutes.ARG_TEMPLATE_ID, DoodleFlowRoutes.ARG_IMAGE_URI).map {
            navArgument(it) {
                type = NavType.StringType
                nullable = true
            }
        },
    ) {
        // The stage around the drawing is dark in both themes; the options panel follows the app.
        val appIsDark = MaterialTheme.dfColors.isDark
        DoodleFlowTheme(darkTheme = true) { EditorRoute(hiltViewModel(), appIsDark, onNavigate, onBack, onGenerated) }
    }
}

@Composable
private fun EditorRoute(
    viewModel: EditorViewModel,
    darkPanel: Boolean,
    onNavigate: (String) -> Unit,
    onBack: () -> Unit,
    onGenerated: (String) -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val generation = state.generation
    val stage = when (generation) {
        is GenerationState.Working -> generation.stage
        is GenerationState.Done -> GenerationStage.FINALIZING
        else -> null
    }
    if (stage != null) {
        BackHandler(onBack = viewModel::dismissGeneration)
        ProgressScreen(stage, onCancel = viewModel::dismissGeneration)
    } else {
        EditorScreen(
            state = state,
            darkPanel = darkPanel,
            onBack = onBack,
            onStyle = viewModel::selectStyle,
            onComplexity = viewModel::selectComplexity,
            onInvert = viewModel::setInvert,
            onSpeed = viewModel::selectSpeed,
            onGenerate = viewModel::generate,
        )
    }
    when (generation) {
        is GenerationState.Done -> LaunchedEffect(generation.projectId) { onGenerated(generation.projectId) }
        is GenerationState.NotEnoughTokens -> AlertDialog(
            onDismissRequest = viewModel::dismissGeneration,
            title = { Text("Not enough tokens") },
            text = {
                Text("This drawing costs ${generation.required} tokens and you have ${generation.available}. A simpler drawing costs less.")
            },
            confirmButton = { TextButton(viewModel::dismissGeneration) { Text("OK") } },
            dismissButton = {
                TextButton(onClick = {
                    viewModel.dismissGeneration()
                    onNavigate(DoodleFlowRoutes.TOKENS)
                }) { Text("View tokens") }
            },
        )
        is GenerationState.Failed -> AlertDialog(
            onDismissRequest = viewModel::dismissGeneration,
            title = { Text("Could not create the drawing") },
            text = { Text("${generation.message}\n\nNo tokens were used.") },
            confirmButton = { TextButton(viewModel::dismissGeneration) { Text("OK") } },
        )
        is GenerationState.Working, null -> Unit
    }
}
