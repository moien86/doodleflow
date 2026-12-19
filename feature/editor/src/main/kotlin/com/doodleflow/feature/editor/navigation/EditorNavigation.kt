package com.doodleflow.feature.editor.navigation

import androidx.compose.material3.Text
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable

const val EDITOR_ROUTE = "editor"

/** Entry point wired by :app. Replace the placeholder body; keep the function name and route constant. */
fun NavGraphBuilder.editorScreen() {
    composable(EDITOR_ROUTE) { Text("Editor (placeholder)") }
}
