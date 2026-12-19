package com.doodleflow.feature.library.navigation

import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.doodleflow.core.common.navigation.DoodleFlowRoutes
import com.doodleflow.feature.library.ui.LibraryScreen

const val LIBRARY_ROUTE = DoodleFlowRoutes.LIBRARY

fun NavGraphBuilder.libraryScreen(onNavigate: (String) -> Unit = {}) {
    composable(LIBRARY_ROUTE) { LibraryScreen(onNavigate) }
}
