package com.doodleflow.feature.overlay.navigation

import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.doodleflow.core.common.navigation.DoodleFlowRoutes
import com.doodleflow.feature.overlay.ui.OverlayEntryScreen

const val OVERLAY_ROUTE = DoodleFlowRoutes.OVERLAY

fun NavGraphBuilder.overlayScreen(onNavigate: (String) -> Unit = {}, onNavigateBack: () -> Unit = {}) {
    composable(OVERLAY_ROUTE) { OverlayEntryScreen(onNavigate, onNavigateBack) }
}
