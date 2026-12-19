package com.doodleflow.core.model

/**
 * Execution state of one drawing run. Terminal states are [State.COMPLETED], [State.STOPPED],
 * [State.CANCELLED] and [State.FAILED]; failures carry a [DrawingFailure] instead of raising through the Flow.
 */
data class DrawingProgress(
    val completedPaths: Int,
    val totalPaths: Int,
    val state: State,
    val failure: DrawingFailure? = null,
    /** Optional non-localised diagnostic shown alongside [failure]; never a substitute for it. */
    val detail: String? = null,
) {
    init {
        require(totalPaths >= 0) { "totalPaths cannot be negative, got $totalPaths" }
        require(completedPaths in 0..totalPaths) { "completedPaths $completedPaths outside 0..$totalPaths" }
        require((state == State.FAILED) == (failure != null)) {
            "only State.FAILED carries a failure, and State.FAILED requires one"
        }
        require(detail == null || failure != null) { "detail is only meaningful with a failure" }
    }

    enum class State { IDLE, RUNNING, PAUSED, COMPLETED, STOPPED, CANCELLED, FAILED }

    companion object {
        val IDLE = DrawingProgress(0, 0, State.IDLE)
    }
}
