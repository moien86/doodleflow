package com.doodleflow.core.model

/** Tempo of a canvas run. Stroke time scales with stroke length, from [diagonalStrokeMillis] down to [minStrokeMillis]. */
data class DrawingExecutionConfiguration(
    /** Time for a stroke as long as the canvas diagonal. */
    val diagonalStrokeMillis: Long,
    val minStrokeMillis: Long,
    val pauseAfterStrokeMillis: Long,
    /** Pause after tapping a colour swatch or the brush slider, so the target app can react. */
    val pauseAfterToolChangeMillis: Long,
) {
    init {
        require(minStrokeMillis > 0) { "minStrokeMillis must be positive, got $minStrokeMillis" }
        require(diagonalStrokeMillis >= minStrokeMillis) {
            "diagonalStrokeMillis ($diagonalStrokeMillis) must be >= minStrokeMillis ($minStrokeMillis)"
        }
        require(pauseAfterStrokeMillis >= 0 && pauseAfterToolChangeMillis >= 0) { "pauses cannot be negative" }
    }
}
