package com.doodleflow.feature.library.navigation

import androidx.compose.material3.Text
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable

const val LIBRARY_ROUTE = "library"

/** Entry point wired by :app. Replace the placeholder body; keep the function name and route constant. */
fun NavGraphBuilder.libraryScreen() {
    composable(LIBRARY_ROUTE) { Text("Library (placeholder)") }
}
