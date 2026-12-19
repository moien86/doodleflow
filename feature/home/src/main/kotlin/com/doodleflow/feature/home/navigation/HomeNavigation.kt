package com.doodleflow.feature.home.navigation

import androidx.compose.material3.Text
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.doodleflow.core.common.navigation.DoodleFlowRoutes

const val HOME_ROUTE = DoodleFlowRoutes.HOME

/** Entry point wired by :app. Replace the placeholder body; keep the function name and route constant. */
fun NavGraphBuilder.homeScreen() {
    composable(HOME_ROUTE) { Text("Home (placeholder)") }
}
