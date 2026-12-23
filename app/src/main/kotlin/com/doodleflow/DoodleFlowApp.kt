package com.doodleflow

import android.graphics.Color
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.doodleflow.core.common.navigation.DoodleFlowRoutes
import com.doodleflow.core.designsystem.theme.DfIcons
import com.doodleflow.feature.creations.creationsScreens
import com.doodleflow.feature.editor.editorScreens
import com.doodleflow.feature.home.homeScreen
import com.doodleflow.feature.library.exploreScreen
import com.doodleflow.feature.overlay.ui.canvasScreen
import com.doodleflow.feature.settings.settingsScreens

private enum class Tab(val route: String, val label: String, val icon: ImageVector) {
    HOME(DoodleFlowRoutes.HOME, "Home", DfIcons.Home),
    EXPLORE(DoodleFlowRoutes.EXPLORE, "Explore", DfIcons.Explore),
    CREATIONS(DoodleFlowRoutes.CREATIONS, "My Creations", DfIcons.Grid),
    SETTINGS(DoodleFlowRoutes.SETTINGS, "Settings", DfIcons.Settings),
}

@Composable
fun DoodleFlowApp(isDark: Boolean) {
    val navController = rememberNavController()
    val entry by navController.currentBackStackEntryAsState()
    val route = entry?.destination?.route
    val tab = Tab.entries.firstOrNull { it.route == route?.substringBefore('?') }
    var showSplash by rememberSaveable { mutableStateOf(true) }

    // The top of the editor is dark in both themes.
    SystemBars(darkTop = isDark || (route == DoodleFlowRoutes.EDITOR_PATTERN && !showSplash), darkBottom = isDark)
    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Column {
            Box(
                Modifier.weight(1f).then(
                    // The bottom bar already covers the navigation bar inset.
                    if (tab != null) Modifier.consumeWindowInsets(WindowInsets.navigationBars) else Modifier,
                ),
            ) { Destinations(navController, isHomeVisible = { !showSplash }) }
            if (tab != null) BottomBar(tab) { navController.open(it.route) }
        }
        AnimatedVisibility(showSplash, enter = EnterTransition.None, exit = fadeOut()) {
            SplashScreen(onDone = { showSplash = false })
        }
    }
}

@Composable
private fun Destinations(navController: NavHostController, isHomeVisible: () -> Boolean) {
    val onNavigate: (String) -> Unit = navController::open
    val onBack: () -> Unit = { navController.popBackStack() }
    NavHost(navController, startDestination = DoodleFlowRoutes.HOME, modifier = Modifier.fillMaxSize()) {
        homeScreen(isHomeVisible, onNavigate)
        exploreScreen(onNavigate)
        editorScreens(
            onNavigate = onNavigate,
            onBack = onBack,
            onGenerated = { projectId ->
                navController.navigate(DoodleFlowRoutes.creation(projectId)) {
                    popUpTo(navController.graph.findStartDestination().id)
                }
            },
        )
        creationsScreens(onNavigate, onBack)
        canvasScreen(onBack)
        settingsScreens(onNavigate, onBack)
    }
}

/** Tabs swap in place and remember where they were; everything else is stacked on top. */
private fun NavHostController.open(route: String) {
    val isTab = route in DoodleFlowRoutes.TOP_LEVEL
    navigate(route) {
        launchSingleTop = true
        if (isTab || route.startsWith("${DoodleFlowRoutes.EXPLORE}?")) {
            popUpTo(graph.findStartDestination().id) { saveState = true }
            // A category link must open that category, not the last state of the tab.
            restoreState = isTab
        }
    }
}

@Composable
private fun SystemBars(darkTop: Boolean, darkBottom: Boolean) {
    val activity = LocalContext.current as? ComponentActivity ?: return
    LaunchedEffect(darkTop, darkBottom) {
        activity.enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { darkTop },
            navigationBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { darkBottom },
        )
    }
}

@Composable
private fun BottomBar(selected: Tab, onSelect: (Tab) -> Unit) {
    Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainer)) {
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Row(Modifier.fillMaxWidth().navigationBarsPadding().selectableGroup()) {
            for (tab in Tab.entries) {
                val isSelected = tab == selected
                val color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                Column(
                    Modifier
                        .weight(1f)
                        .heightIn(min = 64.dp)
                        .selectable(isSelected, role = Role.Tab) { if (!isSelected) onSelect(tab) }
                        .padding(vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
                ) {
                    Icon(tab.icon, null, tint = color)
                    Text(tab.label, style = MaterialTheme.typography.labelSmall, color = color, maxLines = 1)
                }
            }
        }
    }
}
