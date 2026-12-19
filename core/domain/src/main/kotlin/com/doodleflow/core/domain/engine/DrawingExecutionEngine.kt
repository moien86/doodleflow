package com.doodleflow.core.domain.engine

import com.doodleflow.core.model.DrawingConfiguration
import com.doodleflow.core.model.DrawingExecutionConfiguration
import com.doodleflow.core.model.DrawingProgress
import com.doodleflow.core.model.ProcessedDrawing
import kotlinx.coroutines.flow.Flow

/**
 * Replays a [ProcessedDrawing] as touch gestures on the current screen.
 *
 * Target-application agnostic by contract: it receives normalised strokes plus already-calibrated
 * pixel geometry, and never takes a package name, a screen-coordinate constant, or any
 * Instagram-specific notion. Everything device- and target-specific lives behind
 * [OverlayCalibrationManager] and `com.doodleflow.core.domain.access.GestureDispatcher`.
 *
 * Implementations live in `:engine:drawing`.
 */
interface DrawingExecutionEngine {
    /**
     * Starts a run and returns once it is running; progress arrives through [observeProgress].
     * [configuration] supplies calibrated pixel geometry, [execution] supplies tempo, ordering and pauses
     * (normally from `SpeedProfiles.forSpeed`).
     * Throws `DoodleFlowException.DrawingExecution` when the run cannot start (invalid calibration,
     * dispatcher not connected). Failures during the run surface as
     * [DrawingProgress.State.FAILED] with a [com.doodleflow.core.model.DrawingFailure], never as a Flow error.
     * Calling this while a run is RUNNING or PAUSED throws
     * `DoodleFlowException.DrawingExecution`: one engine instance hosts at most one run, and that is the
     * contract-level double-start guard. Callers must not attempt to serialize it themselves.
     */
    suspend fun startDrawing(
        drawing: ProcessedDrawing,
        configuration: DrawingConfiguration,
        execution: DrawingExecutionConfiguration,
    )

    /** RUNNING to PAUSED. No-op in any other state. */
    suspend fun pauseDrawing()

    /** PAUSED to RUNNING. No-op in any other state. */
    suspend fun resumeDrawing()

    /**
     * Graceful halt: finishes the stroke in flight, then ends in
     * [DrawingProgress.State.STOPPED] with partial output kept.
     */
    suspend fun stopDrawing()

    /**
     * Immediate abort: stops dispatching at the next opportunity and ends in
     * [DrawingProgress.State.CANCELLED]. Partial output is discarded, but the canvas is left where the
     * finger stopped, so callers should treat the target canvas as dirty.
     */
    suspend fun cancelDrawing()

    /** Latest run state; a new collector immediately receives it, initially IDLE. Never completes. */
    fun observeProgress(): Flow<DrawingProgress>
}
