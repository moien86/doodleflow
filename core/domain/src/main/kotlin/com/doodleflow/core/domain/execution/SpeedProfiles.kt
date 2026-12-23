package com.doodleflow.core.domain.execution

import com.doodleflow.core.model.DrawingExecutionConfiguration
import com.doodleflow.core.model.DrawingSpeed
import com.doodleflow.core.model.ProcessedDrawing
import kotlin.math.hypot

/** The only place canvas-run timings are defined. */
object SpeedProfiles {
    /** Roughly how long [drawing] takes on a canvas of its own proportions, without tool changes. */
    fun estimateMillis(drawing: ProcessedDrawing, speed: DrawingSpeed): Long {
        val execution = forSpeed(speed)
        val width = drawing.aspectRatio
        val diagonal = hypot(width, 1f)
        return drawing.paths.sumOf { path ->
            var length = 0f
            for (i in 1 until path.points.size) {
                val a = path.points[i - 1]
                val b = path.points[i]
                length += hypot((b.x - a.x) * width, b.y - a.y)
            }
            maxOf(execution.minStrokeMillis, (execution.diagonalStrokeMillis * length / diagonal).toLong()) +
                execution.pauseAfterStrokeMillis
        }
    }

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
