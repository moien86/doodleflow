package com.doodleflow.core.model

/**
 * Complete execution settings for one run: tempo, dynamics, ordering and pauses.
 * Kept separate from [DrawingConfiguration] because this is a user preference, while that is
 * device calibration — the two change for different reasons and are persisted differently.
 * Obtain the canonical values for a [DrawingSpeed] from
 * `com.doodleflow.core.domain.execution.SpeedProfiles.forSpeed`.
 */
data class DrawingExecutionConfiguration(
    val speed: DrawingSpeed,
    val timing: StrokeTiming,
    val order: StrokeOrder = StrokeOrder.TEMPLATE,
    /** Hold-off after finishing a stroke, before selecting the next colour or size. */
    val pauseAfterPathMillis: Long = 0L,
    /** Extra hold-off after a palette tap, letting the target app commit the colour. */
    val pauseAfterColorChangeMillis: Long = 0L,
    /** Extra hold-off after a brush-size drag, letting the target app commit the size. */
    val pauseAfterBrushChangeMillis: Long = 0L,
) {
    init {
        require(pauseAfterPathMillis >= 0) { "pauseAfterPathMillis cannot be negative" }
        require(pauseAfterColorChangeMillis >= 0) { "pauseAfterColorChangeMillis cannot be negative" }
        require(pauseAfterBrushChangeMillis >= 0) { "pauseAfterBrushChangeMillis cannot be negative" }
    }
}
