package com.doodleflow.feature.editor.navigation

import androidx.compose.material3.Text
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.doodleflow.core.common.navigation.DoodleFlowRoutes

const val EDITOR_ROUTE = DoodleFlowRoutes.EDITOR

/** Entry point wired by :app. Replace the placeholder body; keep the function name and route constant. */
fun NavGraphBuilder.editorScreen() {
    composable(EDITOR_ROUTE) { Text("Editor (placeholder)") }
}
