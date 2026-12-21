package com.doodleflow.navigation

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.rememberNavController
import com.doodleflow.core.common.navigation.DoodleFlowRoutes
import com.doodleflow.feature.editor.navigation.editorScreen
import com.doodleflow.feature.home.navigation.HOME_ROUTE
import com.doodleflow.feature.home.navigation.homeScreen
import com.doodleflow.feature.library.navigation.libraryScreen
import com.doodleflow.feature.overlay.navigation.overlayScreen
import com.doodleflow.feature.settings.navigation.settingsScreen

/**
 * Global navigation host (owned by :app). Each feature exposes `<name>Screen()` and a `<NAME>_ROUTE`
 * constant; feature agents change only their own module, never this file.
 */
@Composable
fun DoodleFlowNavHost(modifier: Modifier = Modifier) {
    val navController = rememberNavController()
    val onNavigate: (String) -> Unit = { route ->
        navController.navigate(route) {
            launchSingleTop = true
            if (route == DoodleFlowRoutes.HOME || route == DoodleFlowRoutes.LIBRARY ||
                route == DoodleFlowRoutes.SETTINGS
            ) {
                popUpTo(navController.graph.findStartDestination().id) {
                    saveState = true
                }
                restoreState = true
            }
        }
    }
    val onNavigateBack: () -> Unit = { navController.popBackStack() }
    NavHost(
        navController = navController,
        startDestination = HOME_ROUTE,
        modifier = modifier,
    ) {
        homeScreen(onNavigate = onNavigate)
        libraryScreen(onNavigate = onNavigate)
        editorScreen(onNavigate = onNavigate, onNavigateBack = onNavigateBack)
        overlayScreen(onNavigate = onNavigate, onNavigateBack = onNavigateBack)
        settingsScreen(onNavigate = onNavigate)
    }
}
