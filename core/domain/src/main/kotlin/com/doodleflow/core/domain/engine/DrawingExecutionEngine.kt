package com.doodleflow.core.domain.engine

import com.doodleflow.core.model.DrawingExecutionConfiguration
import com.doodleflow.core.model.DrawingPlacement
import com.doodleflow.core.model.DrawingProgress
import com.doodleflow.core.model.OverlayCalibration
import com.doodleflow.core.model.ProcessedDrawing
import kotlinx.coroutines.flow.StateFlow

/** Replays a drawing onto the calibrated canvas through `GestureDispatcher`. Hosts one run at a time. */
interface DrawingExecutionEngine {
    val progress: StateFlow<DrawingProgress>

    /**
     * Starts a run at [placement] with the tools of [calibration] and returns immediately; follow it through [progress].
     * @throws com.doodleflow.core.common.DoodleFlowException.DrawingExecution when a run is already active, the
     * dispatcher is not connected, or the placement or calibration does not fit the current display.
     */
    fun start(
        drawing: ProcessedDrawing,
        placement: DrawingPlacement,
        calibration: OverlayCalibration,
        execution: DrawingExecutionConfiguration,
    )

    /**
     * Pauses at the next stroke boundary. A run also pauses by itself when the user touches the screen; the
     * interrupted stroke is drawn again after [resume].
     */
    fun pause()

    fun resume()

    /** Ends the run after the stroke in flight. What was already drawn stays on the canvas. */
    fun stop()
}
