package com.doodleflow.core.model

/**
 * Per-stroke gesture dynamics. All durations are wall-clock milliseconds; the engine converts them into
 * `Path` + `GestureDescription` timings and must never exceed the platform's gesture duration or
 * simultaneous-stroke limits.
 */
data class StrokeTiming(
    val strokeDurationMillis: Long,
    val minPointIntervalMillis: Long,
    val maxPointIntervalMillis: Long,
    val easing: StrokeEasing,
    /** Fractional +/- timing noise applied to each interval, 0..0.5; makes replay look hand-drawn. */
    val jitterFraction: Float,
) {
    init {
        require(strokeDurationMillis > 0) { "strokeDurationMillis must be positive, got $strokeDurationMillis" }
        require(minPointIntervalMillis > 0) { "minPointIntervalMillis must be positive, got $minPointIntervalMillis" }
        require(maxPointIntervalMillis >= minPointIntervalMillis) {
            "maxPointIntervalMillis ($maxPointIntervalMillis) must be >= min ($minPointIntervalMillis)"
        }
        require(jitterFraction in 0f..0.5f) { "jitterFraction must be within 0..0.5, got $jitterFraction" }
    }
}
