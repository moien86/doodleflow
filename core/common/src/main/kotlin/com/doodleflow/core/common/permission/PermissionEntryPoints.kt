package com.doodleflow.core.common.permission

import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings

/**
 * Entry points for the runtime and special-access permissions this app needs.
 * Lives in `:core:common` rather than `:app` so every feature module can reach it through
 * `:core:domain`, which exposes `:core:common` as an `api` dependency.
 * These helpers only build intents and read state; the permission *flows* are UI and owned by Dev 2.
 */
object PermissionEntryPoints {
    const val NOTIFICATION_PERMISSION = "android.permission.POST_NOTIFICATIONS"

    fun canDrawOverlays(context: Context): Boolean = Settings.canDrawOverlays(context)

    fun overlayPermissionIntent(context: Context): Intent =
        Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + context.packageName))

    /** System accessibility screen; the user must toggle our service on there. Cannot be automated. */
    fun accessibilitySettingsIntent(): Intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)

    fun requiresNotificationPermission(): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

    fun areNotificationsEnabled(context: Context): Boolean =
        if (!requiresNotificationPermission()) {
            true
        } else {
            context.getSystemService(NotificationManager::class.java)?.areNotificationsEnabled() ?: false
        }

    fun notificationSettingsIntent(context: Context): Intent =
        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
            .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)

    /**
     * Whether [service] appears in the user's enabled-accessibility-services list.
     * Enabled in settings is not the same as bound: still check
     * `GestureDispatcher.currentStatus() == CONNECTED` before dispatching.
     */
    fun isAccessibilityServiceEnabled(context: Context, service: ComponentName): Boolean {
        val enabled = Settings.Secure.getString(
            context.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
        ) ?: return false

        val shortForm = service.flattenToShortString()
        val qualifiedForm = service.flattenToString()
        return enabled.split(':').any { raw ->
            val entry = Uri.decode(raw)
            entry.equals(shortForm, ignoreCase = true) || entry.equals(qualifiedForm, ignoreCase = true)
        }
    }
}
