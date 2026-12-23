package com.doodleflow.feature.overlay.session

import com.doodleflow.core.common.DoodleFlowException
import com.doodleflow.core.domain.access.ScreenMetricsProvider
import com.doodleflow.core.domain.engine.DrawingExecutionEngine
import com.doodleflow.core.domain.execution.SpeedProfiles
import com.doodleflow.core.domain.repository.CalibrationRepository
import com.doodleflow.core.domain.repository.SettingsRepository
import com.doodleflow.core.model.DrawingPlacement
import com.doodleflow.core.model.DrawingProgress
import com.doodleflow.core.model.OverlayCalibration
import com.doodleflow.core.model.ProcessedDrawing
import com.doodleflow.core.model.ScreenMetrics
import com.doodleflow.core.model.ScreenPoint
import com.doodleflow.feature.overlay.session.OverlayStage.Capturing
import com.doodleflow.feature.overlay.session.OverlayStage.Closed
import com.doodleflow.feature.overlay.session.OverlayStage.Drawing
import com.doodleflow.feature.overlay.session.OverlayStage.Menu
import com.doodleflow.feature.overlay.session.OverlayStage.Placing
import com.doodleflow.feature.overlay.session.OverlayStage.Waiting
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.launch

/**
 * One trip to another app's canvas, from "open the canvas" to "done". Holds the state only; the accessibility
 * service shows a window for each [stage]. Call it from the main thread.
 */
class OverlaySession(
    private val engine: DrawingExecutionEngine,
    private val calibrations: CalibrationRepository,
    private val settings: SettingsRepository,
    private val screen: ScreenMetricsProvider,
    private val onFinished: (ProcessedDrawing) -> Unit,
    private val scope: CoroutineScope,
    private val now: () -> Long = System::currentTimeMillis,
) {
    private val _stage = MutableStateFlow<OverlayStage>(Closed)
    val stage: StateFlow<OverlayStage> = _stage.asStateFlow()
    val progress: StateFlow<DrawingProgress> = engine.progress

    private var drawing: ProcessedDrawing? = null
    private var screenAtOpen: ScreenMetrics? = null
    private var lastRun: LastRun? = null
    private var targetApp: String? = null
    private var appInFront: String? = null
    private var pausedAtMillis = 0L
    private var job: Job? = null

    init {
        scope.launch {
            engine.progress.distinctUntilChangedBy { it.state }.collect { progress ->
                when (progress.state) {
                    DrawingProgress.State.PAUSED -> pausedAtMillis = now()
                    DrawingProgress.State.COMPLETED -> if ((_stage.value as? Drawing)?.isStarted == true) {
                        drawing?.let(onFinished)
                        shrinkAfterFinishing()
                    }
                    else -> Unit
                }
            }
        }
    }

    fun open(drawing: ProcessedDrawing) {
        endRun()
        this.drawing = drawing
        screenAtOpen = screen.current()
        _stage.value = Waiting
    }

    fun close() {
        endRun()
        drawing = null
        _stage.value = Closed
    }

    /**
     * Shows the placement frame. The same drawing begins exactly where it was last time, another one upright inside the
     * area that was used, if the screen is still the same.
     */
    fun place() {
        val drawing = drawing ?: return
        endRun()
        job = scope.launch {
            val metrics = screen.current()
            val saved = calibrations.getCalibration()?.takeIf { it.isUsableOn(metrics) }
            val same = lastRun?.takeIf { it.screen == metrics && it.drawing == drawing }?.placement
            _stage.value = if (saved == null) Placing(drawing, same) else {
                Placing(drawing, same ?: DrawingPlacement.fitting(saved.canvas, drawing.aspectRatio), saved.palette, saved.brush)
            }
        }
    }

    fun openMenu() {
        if (_stage.value == Waiting) _stage.value = Menu
    }

    /** Leaves "Finished" readable for a moment, then gets out of the way of the other app's buttons. */
    private fun shrinkAfterFinishing() {
        job = scope.launch {
            delay(FINISHED_MILLIS)
            _stage.value = Waiting
        }
    }

    fun backToWaiting() {
        endRun()
        if (drawing != null) _stage.value = Waiting
    }

    fun captureTools(placement: DrawingPlacement) {
        val placing = _stage.value as? Placing ?: return
        if (placing.tools.isNotEmpty()) _stage.value = Capturing(placing.copy(placement = placement, message = null), placing.tools)
    }

    /** Answers the current [Capturing] question; null skips it. */
    fun captured(point: ScreenPoint?) {
        val stage = _stage.value as? Capturing ?: return
        val target = stage.remaining.first()
        val captured = if (point == null) stage.captured else stage.captured + (target to point)
        val remaining = stage.remaining.drop(1)
        _stage.value = if (remaining.isNotEmpty()) {
            stage.copy(remaining = remaining, captured = captured)
        } else {
            stage.placing.copy(palette = ToolTarget.palette(captured), brush = ToolTarget.brush(captured))
        }
    }

    fun cancelCapture() {
        (_stage.value as? Capturing)?.let { _stage.value = it.placing }
    }

    fun start(placement: DrawingPlacement) {
        val placing = _stage.value as? Placing ?: return
        val placed = placing.copy(placement = placement, message = null)
        val metrics = screen.current()
        val calibration = OverlayCalibration(metrics, placement.bounds(metrics), placing.palette, placing.brush, now())
        val controls = ControlPlacement.find(calibration)
        if (controls == null) {
            _stage.value = placed.copy(message = "Leave some room above or below the drawing for the controls.")
            return
        }
        lastRun = LastRun(placing.drawing, placement, metrics)
        _stage.value = Drawing(controls, isStarted = false)
        job = scope.launch {
            calibrations.saveCalibration(calibration)
            // Wait until the placement window is really gone; the first stroke would land on it.
            delay(WINDOW_SETTLE_MILLIS)
            try {
                engine.start(placing.drawing, placement, calibration, SpeedProfiles.forSpeed(settings.settings.value.drawingSpeed))
                _stage.value = Drawing(controls, isStarted = true)
            } catch (error: DoodleFlowException) {
                _stage.value = placed.copy(message = error.message)
            }
        }
    }

    fun togglePause() {
        when (engine.progress.value.state) {
            DrawingProgress.State.RUNNING -> engine.pause()
            // Touching the pause button already interrupts the stroke and pauses the run, so by the time the
            // click arrives the button says "resume". That click still means "pause".
            DrawingProgress.State.PAUSED -> if (now() - pausedAtMillis > RESUME_GUARD_MILLIS) {
                // Resuming is the user saying that the app in front is the right one.
                targetApp = appInFront
                engine.resume()
            }
            else -> Unit
        }
    }

    /** Never draw into an app the user did not choose: pause as soon as another one comes to the front. */
    fun onAppInFront(packageName: String) {
        if (_stage.value is Drawing) {
            // The shade is never what the user wants to draw on, and its closing is not announced.
            if (packageName != SYSTEM_UI) appInFront = packageName
            if (packageName != targetApp) engine.pause()
        } else if (packageName != SYSTEM_UI) {
            appInFront = packageName
            targetApp = packageName
        }
    }

    /** Every stored position is wrong after a rotation or a display change. */
    fun onScreenChanged() {
        if (_stage.value != Closed && screen.current() != screenAtOpen) {
            screenAtOpen = screen.current()
            backToWaiting()
        }
    }

    private fun endRun() {
        job?.cancel()
        job = null
        engine.stop()
    }

    private class LastRun(val drawing: ProcessedDrawing, val placement: DrawingPlacement, val screen: ScreenMetrics)

    private companion object {
        /** The notification shade comes to the front without the app underneath being announced again. */
        const val SYSTEM_UI = "com.android.systemui"
        const val WINDOW_SETTLE_MILLIS = 400L
        const val FINISHED_MILLIS = 2_000L
        const val RESUME_GUARD_MILLIS = 600L
    }
}
