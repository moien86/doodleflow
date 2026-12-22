package com.doodleflow.core.domain.execution

import com.doodleflow.core.model.DrawingExecutionConfiguration
import com.doodleflow.core.model.DrawingSpeed

/** The only place canvas-run timings are defined. */
object SpeedProfiles {
    fun forSpeed(speed: DrawingSpeed): DrawingExecutionConfiguration = when (speed) {
        DrawingSpeed.FAST -> DrawingExecutionConfiguration(
            diagonalStrokeMillis = 350,
            minStrokeMillis = 40,
            pauseAfterStrokeMillis = 10,
            pauseAfterToolChangeMillis = 200,
        )
        DrawingSpeed.NATURAL -> DrawingExecutionConfiguration(
            diagonalStrokeMillis = 800,
            minStrokeMillis = 80,
            pauseAfterStrokeMillis = 40,
            pauseAfterToolChangeMillis = 300,
        )
        DrawingSpeed.DETAILED -> DrawingExecutionConfiguration(
            diagonalStrokeMillis = 1_600,
            minStrokeMillis = 140,
            pauseAfterStrokeMillis = 90,
            pauseAfterToolChangeMillis = 400,
        )
    }
}
