package com.doodleflow.feature.settings.ui

import android.content.ComponentName
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.compose.ui.platform.LocalContext
import com.doodleflow.core.common.navigation.DoodleFlowRoutes
import com.doodleflow.core.common.permission.PermissionEntryPoints
import com.doodleflow.core.designsystem.component.*
import com.doodleflow.core.designsystem.theme.DfSpacing
import com.doodleflow.core.domain.access.AccessibilityStatus
import com.doodleflow.feature.settings.viewmodel.*

@Composable
fun SettingsScreen(onNavigate: (String) -> Unit, viewModel: SettingsViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectWhileStarted()
    val context = LocalContext.current
    val service = remember(context) { ComponentName(context.packageName, "com.doodleflow.feature.overlay.service.DoodleFlowAccessibilityService") }
    var overlayAllowed by remember { mutableStateOf(false) }
    var serviceEnabled by remember { mutableStateOf(false) }
    var notificationsAllowed by remember { mutableStateOf(false) }
    var explainAccessibility by remember { mutableStateOf(false) }
    var settingsError by remember { mutableStateOf<String?>(null) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {}
    val notificationLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        notificationsAllowed = PermissionEntryPoints.areNotificationsEnabled(context)
    }
    fun openSettings(intent: android.content.Intent) {
        runCatching { launcher.launch(intent) }.onFailure { settingsError = "This device could not open the requested settings page." }
    }
    DfOnResume {
        overlayAllowed = PermissionEntryPoints.canDrawOverlays(context)
        serviceEnabled = PermissionEntryPoints.isAccessibilityServiceEnabled(context, service)
        notificationsAllowed = PermissionEntryPoints.areNotificationsEnabled(context)
        viewModel.onEvent(SettingsEvent.RefreshCalibration)
    }
    DfCollectEffects(viewModel.effects) { effect ->
        when (effect) {
            SettingsEffect.OpenCalibrationFlow -> onNavigate(DoodleFlowRoutes.OVERLAY)
            SettingsEffect.RequestOverlayPermission -> openSettings(PermissionEntryPoints.overlayPermissionIntent(context))
            SettingsEffect.OpenAccessibilitySettings -> explainAccessibility = true
            SettingsEffect.RequestNotificationPermission -> {
                if (PermissionEntryPoints.requiresNotificationPermission() && !notificationsAllowed) {
                    notificationLauncher.launch(PermissionEntryPoints.NOTIFICATION_PERMISSION)
                } else openSettings(PermissionEntryPoints.notificationSettingsIntent(context))
            }
        }
    }
    DfAppScaffold("Settings", DoodleFlowRoutes.SETTINGS, onNavigate) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(DfSpacing.lg),
            verticalArrangement = Arrangement.spacedBy(DfSpacing.md),
        ) {
            state.error?.let { DfMessageBanner(it, tone = DfTone.Error, actionLabel = "Retry", onAction = { viewModel.onEvent(SettingsEvent.RefreshCalibration) }) }
            settingsError?.let { DfMessageBanner(it, tone = DfTone.Error, actionLabel = "Dismiss", onAction = { settingsError = null }) }
            DfSectionHeader("Token balance")
            DfTokenBadge(state.balance?.available, label = "Available")
            Text("Only a confirmed, ready execution can reserve tokens. Previewing and saving are free.", style = MaterialTheme.typography.bodySmall)
            DfSectionHeader("Calibration")
            if (state.isLoading) DfInlineLoading()
            Text(when {
                state.calibration == null -> "No drawing-area calibration saved."
                state.calibrationValid == true -> "Calibration currently matches the screen. It must be checked again before execution."
                state.calibrationValid == null -> "Checking saved calibration…"
                else -> "Saved calibration is not valid for this screen. Recalibrate before execution."
            })
            state.calibration?.let { Text("Captured at ${it.screen.widthPx} × ${it.screen.heightPx} pixels", style = MaterialTheme.typography.bodySmall) }
            DfButton("Calibrate drawing area", viewModel::onCalibrateClicked)
            DfSectionHeader("Display over other apps")
            Text(if (overlayAllowed) "Allowed" else "Not allowed")
            Text("Allows floating drawing controls over the target app. This permission does not enable gestures.")
            DfButton("Open overlay settings", viewModel::onOverlayPermissionClicked, variant = DfButtonVariant.Outlined)
            DfSectionHeader("Accessibility gestures")
            Text(when {
                !serviceEnabled -> "Service is not enabled in Android settings."
                state.accessibilityStatus == AccessibilityStatus.CONNECTED -> "Service is connected. Execution still needs calibration and overlay permission."
                state.accessibilityStatus == AccessibilityStatus.ENABLED_NOT_CONNECTED -> "Enabled, but Android has not connected the service."
                else -> "Enabled in settings. Connection status is not verified."
            })
            Text("DoodleFlow performs drawing touch gestures. It does not read the target app's content. You can disable the service at any time.")
            DfButton("Review accessibility permission", viewModel::onAccessibilitySettingsClicked, variant = DfButtonVariant.Outlined)
            if (PermissionEntryPoints.requiresNotificationPermission()) {
                DfSectionHeader("Notifications")
                Text(if (notificationsAllowed) "Notifications enabled" else "Notifications disabled")
                Text("Used for visible drawing status. Notification permission is separate from overlay and accessibility permissions.")
                DfButton("Notification settings", viewModel::onNotificationPermissionClicked, variant = DfButtonVariant.Text)
            }
            DfSectionHeader("Application")
            Text("DoodleFlow follows the system light or dark theme. Android 8.0 or newer is required.")
        }
    }
    if (explainAccessibility) DfConfirmDialog(
        title = "Allow drawing gestures?",
        text = "The accessibility service performs touch gestures on the target canvas; it does not read the other app's content. Enabling it is your choice in Android settings, and you may turn it off at any time. Being enabled is not the same as connected. Overlay permission is required separately.",
        confirmLabel = "Open Android settings",
        onConfirm = { explainAccessibility = false; openSettings(PermissionEntryPoints.accessibilitySettingsIntent()) },
        onDismiss = { explainAccessibility = false },
    )
}
