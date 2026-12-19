package com.doodleflow.feature.overlay.navigation

import androidx.compose.material3.Text
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.doodleflow.core.common.navigation.DoodleFlowRoutes

const val OVERLAY_ROUTE = DoodleFlowRoutes.OVERLAY

/** Entry point wired by :app. Replace the placeholder body; keep the function name and route constant. */
fun NavGraphBuilder.overlayScreen() {
    composable(OVERLAY_ROUTE) { Text("Overlay (placeholder)") }
}
