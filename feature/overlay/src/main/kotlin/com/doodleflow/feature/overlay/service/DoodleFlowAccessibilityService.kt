package com.doodleflow.feature.overlay.service

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.content.res.Configuration
import android.view.accessibility.AccessibilityEvent
import com.doodleflow.core.domain.access.ScreenMetricsProvider
import com.doodleflow.core.domain.repository.SettingsRepository
import com.doodleflow.feature.overlay.session.OverlaySession
import com.doodleflow.feature.overlay.session.OverlayStage
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/** Performs the strokes and hosts the overlay windows. Holds no logic of its own; see [OverlaySession]. */
@AndroidEntryPoint
class DoodleFlowAccessibilityService : AccessibilityService() {
    @Inject lateinit var dispatcher: AccessibilityGestureDispatcher
    @Inject lateinit var session: OverlaySession
    @Inject lateinit var settings: SettingsRepository
    @Inject lateinit var screen: ScreenMetricsProvider

    private var scope: CoroutineScope? = null
    private var windows: OverlayWindows? = null

    override fun onServiceConnected() {
        disconnect()
        val windows = OverlayWindows(this, session, settings, screen).also { this.windows = it }
        dispatcher.attach(this)
        scope = CoroutineScope(Dispatchers.Main.immediate).also { scope ->
            scope.launch { session.stage.collect(windows::show) }
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        if (event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val app = event.packageName?.toString() ?: return
        // Our overlay windows report our own package too; only our activity counts as another app in front.
        val isOverlay = app == packageName && event.className?.startsWith(packageName) != true
        if (!isOverlay) session.onAppInFront(app)
    }

    override fun onInterrupt() = Unit

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        session.onScreenChanged()
        windows?.onScreenChanged()
    }

    override fun onUnbind(intent: Intent?): Boolean {
        disconnect()
        session.close()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        disconnect()
        super.onDestroy()
    }

    private fun disconnect() {
        dispatcher.detach()
        scope?.cancel()
        scope = null
        windows?.show(OverlayStage.Closed)
        windows = null
    }
}
