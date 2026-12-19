package com.doodleflow.feature.settings.navigation

import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.doodleflow.core.common.navigation.DoodleFlowRoutes
import com.doodleflow.feature.settings.ui.SettingsScreen

const val SETTINGS_ROUTE = DoodleFlowRoutes.SETTINGS

fun NavGraphBuilder.settingsScreen(onNavigate: (String) -> Unit = {}) {
    composable(SETTINGS_ROUTE) { SettingsScreen(onNavigate) }
}
