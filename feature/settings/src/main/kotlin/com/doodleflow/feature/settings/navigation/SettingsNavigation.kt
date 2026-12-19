package com.doodleflow.feature.settings.navigation

import androidx.compose.material3.Text
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.doodleflow.core.common.navigation.DoodleFlowRoutes

const val SETTINGS_ROUTE = DoodleFlowRoutes.SETTINGS

/** Entry point wired by :app. Replace the placeholder body; keep the function name and route constant. */
fun NavGraphBuilder.settingsScreen() {
    composable(SETTINGS_ROUTE) { Text("Settings (placeholder)") }
}
