package com.doodleflow.feature.overlay.ui

import android.content.ComponentName
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.doodleflow.core.common.navigation.DoodleFlowRoutes
import com.doodleflow.core.common.permission.PermissionEntryPoints
import com.doodleflow.core.designsystem.component.*
import com.doodleflow.core.designsystem.theme.DfSpacing

@Composable
fun OverlayEntryScreen(onNavigate: (String) -> Unit, onNavigateBack: () -> Unit) {
    val context = LocalContext.current
    var overlayAllowed by remember { mutableStateOf(false) }
    var serviceEnabled by remember { mutableStateOf(false) }
    var explainAccessibility by remember { mutableStateOf(false) }
    var failure by remember { mutableStateOf<String?>(null) }
    val settingsLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {}
    fun openSettings(intent: android.content.Intent) {
        runCatching { settingsLauncher.launch(intent) }.onFailure { failure = "Android could not open this settings page." }
    }
    DfOnResume {
        overlayAllowed = PermissionEntryPoints.canDrawOverlays(context)
        serviceEnabled = PermissionEntryPoints.isAccessibilityServiceEnabled(
            context,
            ComponentName(context.packageName, "com.doodleflow.feature.overlay.service.DoodleFlowAccessibilityService"),
        )
    }
    DfAppScaffold("Calibration and permissions", onBack = onNavigateBack) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(DfSpacing.lg),
            verticalArrangement = Arrangement.spacedBy(DfSpacing.md),
        ) {
            failure?.let { DfMessageBanner(it, tone = DfTone.Error, actionLabel = "Dismiss", onAction = { failure = null }) }
            Text("You can browse, import, process and save a drawing without granting these permissions.")
            DfSectionHeader("Display over other apps")
            Text(if (overlayAllowed) "Allowed" else "Not allowed")
            Text("Allows floating controls over the drawing app. Accessibility permission is separate.")
            DfButton("Overlay settings", { openSettings(PermissionEntryPoints.overlayPermissionIntent(context)) })
            DfSectionHeader("Accessibility gestures")
            Text(if (serviceEnabled) "Enabled in settings; connection is not verified here." else "Not enabled in settings.")
            Text("DoodleFlow performs touch gestures on the target canvas. It does not read the other app's content. You may disable the service at any time.")
            DfButton("Review accessibility permission", { explainAccessibility = true }, variant = DfButtonVariant.Outlined)
            DfSectionHeader("Calibration")
            Text("A live calibration must match the target canvas, palette, brush controls and current screen. Saved coordinates alone do not authorize execution.")
            DfMessageBanner("Interactive calibration capture and floating controls require the platform integration owned by Agent 05. No calibration is created by this screen.", tone = DfTone.Neutral)
            DfButton("View calibration status", { onNavigate(DoodleFlowRoutes.SETTINGS) }, variant = DfButtonVariant.Tonal)
            DfButton("Return to editor", onNavigateBack, variant = DfButtonVariant.Text)
        }
    }
    if (explainAccessibility) DfConfirmDialog(
        "Drawing gestures", "The service performs touch gestures but does not read the target app's content. Android requires you to enable it yourself. You can turn it off at any time. Being enabled is not the same as connected, and overlay permission is required separately.",
        "Open Android settings", { explainAccessibility = false; openSettings(PermissionEntryPoints.accessibilitySettingsIntent()) }, { explainAccessibility = false },
    )
}
