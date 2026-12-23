package com.doodleflow.core.model

/** State of one canvas run. Failures are data ([failure]), never an error in the Flow. */
data class DrawingProgress(
    val completedPaths: Int,
    val totalPaths: Int,
    val state: State,
    val failure: DrawingFailure? = null,
) {
    init {
        require(totalPaths >= 0) { "totalPaths cannot be negative, got $totalPaths" }
        require(completedPaths in 0..totalPaths) { "completedPaths $completedPaths outside 0..$totalPaths" }
        require((state == State.FAILED) == (failure != null)) {
            "only State.FAILED carries a failure, and State.FAILED requires one"
        }
    }

    enum class State { IDLE, RUNNING, PAUSED, COMPLETED, STOPPED, FAILED }

    /** True while the engine owns the screen (drawing or paused). */
    val isActive: Boolean get() = state == State.RUNNING || state == State.PAUSED

    companion object {
        val IDLE = DrawingProgress(0, 0, State.IDLE)
    }
}
