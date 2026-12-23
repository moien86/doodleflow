package com.doodleflow.feature.overlay.service

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.view.WindowManager
import android.view.WindowManager.LayoutParams
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.unit.IntOffset
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.doodleflow.core.designsystem.theme.DfIcons
import com.doodleflow.core.designsystem.theme.DoodleFlowTheme
import com.doodleflow.core.domain.access.ScreenMetricsProvider
import com.doodleflow.core.domain.repository.SettingsRepository
import com.doodleflow.core.model.ThemeMode
import com.doodleflow.feature.overlay.session.BubblePlacement
import com.doodleflow.feature.overlay.session.ControlPlacement
import com.doodleflow.feature.overlay.session.OverlaySession
import com.doodleflow.feature.overlay.session.OverlayStage
import com.doodleflow.feature.overlay.ui.BUBBLE_DP
import com.doodleflow.feature.overlay.ui.Bubble
import com.doodleflow.feature.overlay.ui.BubbleAction
import com.doodleflow.feature.overlay.ui.BubbleMenu
import com.doodleflow.feature.overlay.ui.CapturePrompt
import com.doodleflow.feature.overlay.ui.FAN_RADIUS_DP
import com.doodleflow.feature.overlay.ui.PlacementOverlay
import com.doodleflow.feature.overlay.ui.RunControls
import kotlin.math.hypot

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
    private var bubble = BubblePlacement()

    fun show(stage: OverlayStage) {
        val previous = shown
        shown = stage
        // Same kind of window: its content follows the session by itself.
        if (window != null && previous::class == stage::class) return
        window?.close()
        window = when (stage) {
            OverlayStage.Closed -> null
            OverlayStage.Waiting -> open(bubbleParams()) { Bubble() }.also(::makeDraggable)
            OverlayStage.Menu -> {
                val metrics = screen.current()
                val (x, y) = bubble.menuCentre(metrics.widthPx, metrics.heightPx, px(BUBBLE_DP), px(FAN_RADIUS_DP))
                open(fullScreenParams()) {
                    BubbleMenu(IntOffset(x, y), bubble.onRight, menuActions(), session::backToWaiting)
                }
            }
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

    private fun menuActions() = listOf(
        BubbleAction("Place drawing", DfIcons.Move, isMain = true, onClick = session::place),
        BubbleAction("Open DoodleFlow", DfIcons.Home) {
            session.backToWaiting()
            context.packageManager.getLaunchIntentForPackage(context.packageName)
                ?.let { context.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        },
        BubbleAction("Close", DfIcons.Close, onClick = session::close),
    )

    private fun bubbleParams() = params(px(BUBBLE_DP), px(BUBBLE_DP)).ignoringInsets().also(::rest)

    private fun rest(params: LayoutParams) {
        val metrics = screen.current()
        val (x, y) = bubble.restingCorner(metrics.widthPx, metrics.heightPx, px(BUBBLE_DP))
        params.x = x
        params.y = y
    }

    /** The bubble's place depends on the screen size, and the session may stay on the same stage. */
    fun onScreenChanged() {
        when (shown) {
            OverlayStage.Waiting -> window?.move(::rest)
            // Its size and the place of the buttons were computed for the old screen.
            OverlayStage.Menu -> {
                window?.close()
                window = null
                show(OverlayStage.Menu)
            }
            else -> Unit
        }
    }

    /** Works with raw screen positions: positions inside the window would jump as the window follows the finger. */
    @SuppressLint("ClickableViewAccessibility") // The click is performed below.
    private fun makeDraggable(window: OverlayWindow) {
        val slop = ViewConfiguration.get(context).scaledTouchSlop
        var grabX = 0f
        var grabY = 0f
        var downX = 0f
        var downY = 0f
        var dragging = false
        window.view.contentDescription = "DoodleFlow menu"
        window.view.setOnClickListener { session.openMenu() }
        window.view.setOnTouchListener { view, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    dragging = false
                    downX = event.rawX
                    downY = event.rawY
                    grabX = downX - window.params.x
                    grabY = downY - window.params.y
                }
                MotionEvent.ACTION_MOVE -> {
                    if (!dragging) dragging = hypot(event.rawX - downX, event.rawY - downY) > slop
                    if (dragging) window.move {
                        it.x = (event.rawX - grabX).toInt()
                        it.y = (event.rawY - grabY).toInt()
                    }
                }
                MotionEvent.ACTION_UP -> if (dragging) settle(window) else view.performClick()
                MotionEvent.ACTION_CANCEL -> if (dragging) settle(window)
            }
            true
        }
    }

    private fun settle(window: OverlayWindow) {
        val metrics = screen.current()
        val half = px(BUBBLE_DP) / 2f
        bubble = BubblePlacement.droppedAt(window.params.x + half, window.params.y + half, metrics.widthPx, metrics.heightPx)
        window.move(::rest)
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
    val params: LayoutParams,
    content: @Composable () -> Unit,
) : LifecycleOwner, SavedStateRegistryOwner {
    private val registry = LifecycleRegistry(this)
    private val savedState = SavedStateRegistryController.create(this)
    override val lifecycle: Lifecycle get() = registry
    override val savedStateRegistry: SavedStateRegistry get() = savedState.savedStateRegistry

    val view = ComposeView(context)

    init {
        savedState.performRestore(Bundle())
        view.setViewTreeLifecycleOwner(this)
        view.setViewTreeSavedStateRegistryOwner(this)
        view.setContent(content)
        registry.currentState = Lifecycle.State.RESUMED
        windowManager.addView(view, params)
    }

    fun move(change: (LayoutParams) -> Unit) {
        change(params)
        windowManager.updateViewLayout(view, params)
    }

    fun close() {
        registry.currentState = Lifecycle.State.DESTROYED
        windowManager.removeViewImmediate(view)
    }
}
