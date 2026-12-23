package com.doodleflow.feature.settings

import android.app.Activity
import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.doodleflow.core.common.navigation.DoodleFlowRoutes
import com.doodleflow.core.common.permission.PermissionEntryPoints

fun NavGraphBuilder.settingsScreens(onNavigate: (String) -> Unit, onBack: () -> Unit) {
    composable(DoodleFlowRoutes.SETTINGS) {
        val viewModel: SettingsViewModel = hiltViewModel()
        val state by viewModel.state.collectAsStateWithLifecycle()
        SettingsScreen(
            state = state,
            onTheme = viewModel::setTheme,
            onName = viewModel::setDisplayName,
            onShareUsage = viewModel::setShareUsage,
            onDeleteAll = viewModel::deleteAllDrawings,
            onNotifications = rememberNotificationAccess().request,
            onPermissions = { onNavigate(DoodleFlowRoutes.PERMISSIONS) },
            onPremium = { onNavigate(DoodleFlowRoutes.PREMIUM) },
            onTokens = { onNavigate(DoodleFlowRoutes.TOKENS) },
        )
    }
    composable(DoodleFlowRoutes.TOKENS) {
        val viewModel: SettingsViewModel = hiltViewModel()
        val state by viewModel.state.collectAsStateWithLifecycle()
        val transactions by viewModel.transactions.collectAsStateWithLifecycle()
        TokensScreen(state.balance, transactions, state.premium, onPremium = { onNavigate(DoodleFlowRoutes.PREMIUM) }, onBack = onBack)
    }
    composable(DoodleFlowRoutes.PREMIUM) {
        val viewModel: PremiumViewModel = hiltViewModel()
        val state by viewModel.state.collectAsStateWithLifecycle()
        PremiumScreen(state, viewModel::select, viewModel::buy, viewModel::load, onBack)
    }
    composable(DoodleFlowRoutes.PERMISSIONS) {
        val viewModel: SettingsViewModel = hiltViewModel()
        val accessibilityOn by viewModel.isAccessibilityConnected.collectAsStateWithLifecycle()
        val notifications = rememberNotificationAccess()
        val context = LocalContext.current
        PermissionsScreen(
            accessibilityOn = accessibilityOn,
            notificationsOn = notifications.isEnabled,
            onBack = onBack,
            onAccessibility = { context.startActivity(PermissionEntryPoints.accessibilitySettingsIntent()) },
            onNotifications = notifications.request,
        )
    }
}

private class NotificationAccess(val isEnabled: Boolean, val request: () -> Unit)

/** Asks with the system dialog where Android still allows it, and opens the settings page otherwise. */
@Composable
private fun rememberNotificationAccess(): NotificationAccess {
    val context: Context = LocalContext.current
    var enabled by remember { mutableStateOf(PermissionEntryPoints.areNotificationsEnabled(context)) }
    LifecycleResumeEffect(context) {
        enabled = PermissionEntryPoints.areNotificationsEnabled(context)
        onPauseOrDispose {}
    }
    val openSettings = { context.startActivity(PermissionEntryPoints.notificationSettingsIntent(context)) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        enabled = granted
        // Once the user has refused for good, Android answers "denied" without asking; settings are the only way left.
        val canAskAgain = (context as? Activity)
            ?.shouldShowRequestPermissionRationale(PermissionEntryPoints.NOTIFICATION_PERMISSION) ?: false
        if (!granted && !canAskAgain) openSettings()
    }
    return NotificationAccess(enabled) {
        if (!enabled && PermissionEntryPoints.requiresNotificationPermission()) {
            launcher.launch(PermissionEntryPoints.NOTIFICATION_PERMISSION)
        } else {
            openSettings()
        }
    }
}
