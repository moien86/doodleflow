package com.doodleflow.core.designsystem.component

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import com.doodleflow.core.designsystem.theme.DfSizing
import com.doodleflow.core.designsystem.theme.DfSpacing

@Composable
fun DfAppScaffold(
    title: String,
    selectedRoute: String? = null,
    onNavigate: (String) -> Unit = {},
    onBack: (() -> Unit)? = null,
    snackbarHostState: SnackbarHostState? = null,
    content: @Composable (PaddingValues) -> Unit,
) {
    Scaffold(
        topBar = {
            Surface {
                Row(
                    modifier = Modifier.fillMaxWidth().statusBarsPadding().padding(DfSpacing.sm),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (onBack != null) {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                        }
                    }
                    Text(
                        text = title,
                        modifier = Modifier.weight(1f).padding(DfSpacing.sm),
                        style = MaterialTheme.typography.titleLarge,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        },
        bottomBar = {
            if (selectedRoute != null) {
                NavigationBar {
                    listOf(
                        Triple("home", "Home", Icons.Filled.Home),
                        Triple("library", "Library", Icons.AutoMirrored.Filled.List),
                        Triple("settings", "Settings", Icons.Filled.Settings),
                    ).forEach { (route, label, icon) ->
                        NavigationBarItem(
                            selected = route == selectedRoute,
                            onClick = { if (route != selectedRoute) onNavigate(route) },
                            icon = { Icon(icon, contentDescription = null) },
                            label = { Text(label) },
                        )
                    }
                }
            }
        },
        snackbarHost = { snackbarHostState?.let { SnackbarHost(it) } },
    ) { padding ->
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            Box(Modifier.widthIn(max = DfSizing.contentMaxWidth).fillMaxSize()) { content(padding) }
        }
    }
}
