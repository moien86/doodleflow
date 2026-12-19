package com.doodleflow.feature.home.navigation

import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.doodleflow.core.common.navigation.DoodleFlowRoutes
import com.doodleflow.feature.home.ui.HomeScreen

const val HOME_ROUTE = DoodleFlowRoutes.HOME

fun NavGraphBuilder.homeScreen(onNavigate: (String) -> Unit = {}) {
    composable(HOME_ROUTE) { HomeScreen(onNavigate) }
}
