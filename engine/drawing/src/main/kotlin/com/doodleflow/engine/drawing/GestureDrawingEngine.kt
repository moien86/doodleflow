package com.doodleflow.engine.drawing

import com.doodleflow.core.common.DoodleFlowException
import com.doodleflow.core.domain.access.DispatchOutcome
import com.doodleflow.core.domain.access.GestureDispatcher
import com.doodleflow.core.domain.access.ScreenMetricsProvider
import com.doodleflow.core.domain.engine.DrawingExecutionEngine
import com.doodleflow.core.model.DrawingExecutionConfiguration
import com.doodleflow.core.model.DrawingFailure
import com.doodleflow.core.model.DrawingPath
import com.doodleflow.core.model.DrawingPlacement
import com.doodleflow.core.model.DrawingProgress
import com.doodleflow.core.model.DrawingProgress.State
import com.doodleflow.core.model.GestureStroke
import com.doodleflow.core.model.OverlayCalibration
import com.doodleflow.core.model.ProcessedDrawing
import com.doodleflow.core.model.ScreenPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Replays strokes one after another through [dispatcher]. [scope] must be single-threaded (the main thread). */
internal class GestureDrawingEngine(
    private val dispatcher: GestureDispatcher,
    private val screen: ScreenMetricsProvider,
    private val scope: CoroutineScope,
) : DrawingExecutionEngine {

    private val _progress = MutableStateFlow(DrawingProgress.IDLE)
    override val progress: StateFlow<DrawingProgress> = _progress.asStateFlow()

    private var job: Job? = null

    override fun start(
        drawing: ProcessedDrawing,
        placement: DrawingPlacement,
        calibration: OverlayCalibration,
        execution: DrawingExecutionConfiguration,
    ) {
        if (_progress.value.isActive) throw DoodleFlowException.DrawingExecution("A drawing is already in progress")
        if (!dispatcher.isConnected.value) {
            throw DoodleFlowException.DrawingExecution("The DoodleFlow accessibility service is not running")
        }
        if (!calibration.isUsableOn(screen.current()) || !placement.isInside(calibration.screen)) {
            throw DoodleFlowException.DrawingExecution("The screen changed. Place the drawing again.")
        }
        // Grouping by tool (stable, so drawing order is kept inside a group) minimises trips to the toolbar.
        val strokes = drawing.paths
            .groupBy { calibration.palette.locationFor(it.colorIndex) to calibration.brush?.pointFor(it.brushSizeIndex) }
        val previous = job
        // Before the progress restarts: the old run must not take the new state for its own.
        previous?.cancel()
        _progress.value = DrawingProgress(0, drawing.pathCount, State.RUNNING)
        job = scope.launch {
            // Its last stroke may still be in flight; never let two runs share the screen.
            previous?.join()
            val failure = run(strokes, StrokeMapper(placement, execution), execution)
            _progress.update {
                when {
                    failure != null -> it.copy(state = State.FAILED, failure = failure)
                    it.completedPaths == it.totalPaths -> it.copy(state = State.COMPLETED)
                    else -> it
                }
            }
        }
    }

    private suspend fun run(
        groups: Map<Pair<ScreenPoint?, ScreenPoint?>, List<DrawingPath>>,
        mapper: StrokeMapper,
        execution: DrawingExecutionConfiguration,
    ): DrawingFailure? {
        var currentColor: ScreenPoint? = null
        var currentBrush: ScreenPoint? = null
        for ((tool, paths) in groups) {
            val (color, brush) = tool
            for ((target, current) in listOf(color to currentColor, brush to currentBrush)) {
                if (target == null || target == current) continue
                perform(tap(target))?.let { return it }
                if (stopped) return null
                delay(execution.pauseAfterToolChangeMillis)
            }
            currentColor = color
            currentBrush = brush
            for (path in paths) {
                perform(mapper.map(path))?.let { return it }
                if (stopped) return null
                _progress.update { it.copy(completedPaths = it.completedPaths + 1) }
                delay(execution.pauseAfterStrokeMillis)
            }
        }
        return null
    }

    /**
     * Sends [stroke], repeating it for as long as the user interrupts it. Returns the failure that ends the run,
     * or null when the stroke was drawn or the run was stopped.
     */
    private suspend fun perform(stroke: GestureStroke): DrawingFailure? {
        while (true) {
            _progress.first { it.state != State.PAUSED }
            if (stopped) return null
            if (!dispatcher.isConnected.value) return DrawingFailure.DISPATCHER_UNAVAILABLE
            when (dispatcher.dispatch(stroke)) {
                DispatchOutcome.COMPLETED -> return null
                // The user touched the screen: hand it over, and redraw this stroke once they resume.
                DispatchOutcome.CANCELLED -> pause()
                DispatchOutcome.NOT_DISPATCHED ->
                    return if (dispatcher.isConnected.value) DrawingFailure.DISPATCH_REJECTED
                    else DrawingFailure.DISPATCHER_UNAVAILABLE
            }
        }
    }

    private val stopped: Boolean get() = _progress.value.state == State.STOPPED

    private fun tap(point: ScreenPoint) = GestureStroke(listOf(point, point), TAP_MILLIS)

    override fun pause() = transition(State.RUNNING, State.PAUSED)

    override fun resume() = transition(State.PAUSED, State.RUNNING)

    override fun stop() {
        _progress.update { if (it.isActive) it.copy(state = State.STOPPED) else it }
    }

    private fun transition(from: State, to: State) {
        _progress.update { if (it.state == from) it.copy(state = to) else it }
    }

    private companion object {
        const val TAP_MILLIS = 60L
    }
}
