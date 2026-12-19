package com.doodleflow.core.model

/**
 * A single screen-space polyline to replay as one touch gesture, produced by the drawing engine
 * from a [DrawingPath] plus calibration. This is the only type the accessibility layer consumes,
 * which keeps the target application out of the execution engine.
 */
data class GestureStroke(
    val points: List<ScreenPoint>,
    val durationMillis: Long,
) {
    init {
        require(points.size >= 2) { "a gesture needs at least two points, got ${points.size}" }
        require(durationMillis > 0) { "gesture duration must be positive, got $durationMillis" }
    }
}
