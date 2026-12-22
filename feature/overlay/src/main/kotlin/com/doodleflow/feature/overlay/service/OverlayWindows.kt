package com.doodleflow.feature.overlay.service

import android.content.Context
import android.graphics.PixelFormat
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.WindowManager
import android.view.WindowManager.LayoutParams
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.ComposeView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.doodleflow.core.designsystem.theme.DoodleFlowTheme
import com.doodleflow.core.domain.access.ScreenMetricsProvider
import com.doodleflow.core.domain.repository.SettingsRepository
import com.doodleflow.core.model.ThemeMode
import com.doodleflow.feature.overlay.session.ControlPlacement
import com.doodleflow.feature.overlay.session.OverlaySession
import com.doodleflow.feature.overlay.session.OverlayStage
import com.doodleflow.feature.overlay.ui.CapturePrompt
import com.doodleflow.feature.overlay.ui.PlacementOverlay
import com.doodleflow.feature.overlay.ui.RunControls
import com.doodleflow.feature.overlay.ui.WaitingPanel

/** Shows one accessibility overlay window at a time, matching the session's stage. Main thread only. */
internal class OverlayWindows(
    private val context: Context,
    private val session: OverlaySession,
    private val settings: SettingsRepository,
    private val screen: ScreenMetricsProvider,
) {
    private val windowManager = context.getSystemService(WindowManager::class.java)
    private var window: OverlayWindow? = null
    private var shown: OverlayStage = OverlayStage.Closed

    fun show(stage: OverlayStage) {
        val previous = shown
        shown = stage
        // Same kind of window: its content follows the session by itself.
        if (window != null && previous::class == stage::class) return
        window?.close()
        window = when (stage) {
            OverlayStage.Closed -> null
            OverlayStage.Waiting -> open(waitingParams()) { WaitingPanel(session::place, session::close) }
            is OverlayStage.Placing -> open(fullScreenParams()) {
                val current = currentStage<OverlayStage.Placing>() ?: return@open
                PlacementOverlay(
                    stage = current,
                    onCancel = session::backToWaiting,
                    onTools = session::captureTools,
                    onStart = session::start,
                )
            }
            is OverlayStage.Capturing -> open(fullScreenParams()) {
                val current = currentStage<OverlayStage.Capturing>() ?: return@open
                CapturePrompt(
                    target = current.remaining.first(),
                    onPoint = session::captured,
                    onSkip = { session.captured(null) },
                    onCancel = session::cancelCapture,
                )
            }
            is OverlayStage.Drawing -> open(controlsParams(stage)) {
                val current = currentStage<OverlayStage.Drawing>() ?: return@open
                RunControls(
                    progress = session.progress.collectAsStateWithLifecycle().value,
                    isStarted = current.isStarted,
                    onTogglePause = session::togglePause,
                    onStop = session::place,
                    onClose = session::close,
                )
            }
        }
    }

    @Composable
    private inline fun <reified T : OverlayStage> currentStage(): T? = session.stage.collectAsStateWithLifecycle().value as? T

    private fun open(params: LayoutParams, content: @Composable () -> Unit): OverlayWindow =
        OverlayWindow(context, windowManager, params) {
            val dark = when (settings.settings.collectAsStateWithLifecycle().value.themeMode) {
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
            }
            DoodleFlowTheme(dark, content)
        }

    private fun waitingParams() = params(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply {
        gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
        y = px(56)
    }

    /** Covers the display including system bars, so window coordinates are screen coordinates. */
    private fun fullScreenParams(): LayoutParams {
        val metrics = screen.current()
        return params(metrics.widthPx, metrics.heightPx).ignoringInsets()
    }

    private fun controlsParams(stage: OverlayStage.Drawing) =
        params(px(ControlPlacement.WIDTH_DP), px(ControlPlacement.HEIGHT_DP)).ignoringInsets().apply {
            x = stage.controls.xPx.toInt()
            y = stage.controls.yPx.toInt()
            // Without this the screen turns off in the middle of a long drawing.
            flags = flags or LayoutParams.FLAG_KEEP_SCREEN_ON
        }

    private fun params(width: Int, height: Int) = LayoutParams(
        width,
        height,
        LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        LayoutParams.FLAG_NOT_FOCUSABLE or LayoutParams.FLAG_NOT_TOUCH_MODAL,
        PixelFormat.TRANSLUCENT,
    ).apply { gravity = Gravity.TOP or Gravity.LEFT }

    private fun LayoutParams.ignoringInsets() = apply {
        flags = flags or LayoutParams.FLAG_LAYOUT_IN_SCREEN or LayoutParams.FLAG_LAYOUT_NO_LIMITS
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            fitInsetsTypes = 0
            layoutInDisplayCutoutMode = LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            layoutInDisplayCutoutMode = LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
    }

    private fun px(dp: Int): Int = (dp * screen.current().densityDpi / 160f).toInt()
}

/** A window with Compose content outside any activity, which has to bring its own lifecycle. */
private class OverlayWindow(
    context: Context,
    private val windowManager: WindowManager,
    params: LayoutParams,
    content: @Composable () -> Unit,
) : LifecycleOwner, SavedStateRegistryOwner {
    private val registry = LifecycleRegistry(this)
    private val savedState = SavedStateRegistryController.create(this)
    override val lifecycle: Lifecycle get() = registry
    override val savedStateRegistry: SavedStateRegistry get() = savedState.savedStateRegistry

    private val view = ComposeView(context)

    init {
        savedState.performRestore(Bundle())
        view.setViewTreeLifecycleOwner(this)
        view.setViewTreeSavedStateRegistryOwner(this)
        view.setContent(content)
        registry.currentState = Lifecycle.State.RESUMED
        windowManager.addView(view, params)
    }

    fun close() {
        registry.currentState = Lifecycle.State.DESTROYED
        windowManager.removeViewImmediate(view)
    }
}
