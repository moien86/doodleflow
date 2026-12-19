package com.doodleflow.core.domain.execution

import com.doodleflow.core.model.DrawingExecutionConfiguration
import com.doodleflow.core.model.DrawingSpeed
import com.doodleflow.core.model.StrokeEasing
import com.doodleflow.core.model.StrokeOrder
import com.doodleflow.core.model.StrokeTiming

/**
 * Canonical timings for the three user-facing speeds. Owner: Architect. Dev 3 and Dev 5 read these
 * instead of inventing numbers; changing a value is an architecture change request.
 *
 * [StrokeTiming.strokeDurationMillis] is the base duration for a stroke spanning the full canvas
 * diagonal. The drawing engine scales it linearly by the stroke's own length, then clamps the resulting
 * per-point interval into the min/max range, so long strokes stay slow and short ones stay legible.
 */
object SpeedProfiles {
    fun forSpeed(speed: DrawingSpeed): DrawingExecutionConfiguration = when (speed) {
        DrawingSpeed.FAST -> DrawingExecutionConfiguration(
            speed = DrawingSpeed.FAST,
            timing = StrokeTiming(
                strokeDurationMillis = 180L,
                minPointIntervalMillis = 8L,
                maxPointIntervalMillis = 20L,
                easing = StrokeEasing.CONSTANT,
                jitterFraction = 0.15f,
            ),
            order = StrokeOrder.COLOR_GROUPED,
            pauseAfterPathMillis = 0L,
            pauseAfterColorChangeMillis = 40L,
            pauseAfterBrushChangeMillis = 40L,
        )

        DrawingSpeed.NATURAL -> DrawingExecutionConfiguration(
            speed = DrawingSpeed.NATURAL,
            timing = StrokeTiming(
                strokeDurationMillis = 420L,
                minPointIntervalMillis = 16L,
                maxPointIntervalMillis = 45L,
                easing = StrokeEasing.EASE_IN_OUT,
                jitterFraction = 0.25f,
            ),
            order = StrokeOrder.TEMPLATE,
            pauseAfterPathMillis = 60L,
            pauseAfterColorChangeMillis = 120L,
            pauseAfterBrushChangeMillis = 120L,
        )

        DrawingSpeed.DETAILED -> DrawingExecutionConfiguration(
            speed = DrawingSpeed.DETAILED,
            timing = StrokeTiming(
                strokeDurationMillis = 900L,
                minPointIntervalMillis = 28L,
                maxPointIntervalMillis = 80L,
                easing = StrokeEasing.EASE_IN_OUT,
                jitterFraction = 0.10f,
            ),
            order = StrokeOrder.TEMPLATE,
            pauseAfterPathMillis = 140L,
            pauseAfterColorChangeMillis = 260L,
            pauseAfterBrushChangeMillis = 260L,
        )
    }
}
