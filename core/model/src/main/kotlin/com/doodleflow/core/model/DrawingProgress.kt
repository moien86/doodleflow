package com.doodleflow.core.model

data class DrawingProgress(
    val completedPaths: Int,
    val totalPaths: Int,
    val state: State,
    val failureReason: String? = null,
) {
    enum class State { IDLE, RUNNING, PAUSED, COMPLETED, STOPPED, FAILED }
}
