package com.doodleflow.feature.editor.navigation

import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavType
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
import com.doodleflow.core.common.navigation.DoodleFlowRoutes
import com.doodleflow.feature.editor.ui.EditorScreen

const val EDITOR_ROUTE = DoodleFlowRoutes.EDITOR

fun NavGraphBuilder.editorScreen(onNavigate: (String) -> Unit = {}, onNavigateBack: () -> Unit = {}) {
    composable(
        route = DoodleFlowRoutes.EDITOR_PATTERN,
        arguments = listOf(
            navArgument(DoodleFlowRoutes.ARG_TEMPLATE_ID) {
                type = NavType.StringType
                nullable = true
                defaultValue = null
            },
            navArgument(DoodleFlowRoutes.ARG_PROJECT_ID) {
                type = NavType.StringType
                nullable = true
                defaultValue = null
            },
        ),
    ) { entry ->
        EditorScreen(
            onNavigate = onNavigate,
            onBack = onNavigateBack,
            templateId = entry.arguments?.getString(DoodleFlowRoutes.ARG_TEMPLATE_ID),
            projectId = entry.arguments?.getString(DoodleFlowRoutes.ARG_PROJECT_ID),
        )
    }
}
