package com.doodleflow.engine.drawing

import com.doodleflow.core.model.DrawingExecutionConfiguration
import com.doodleflow.core.model.DrawingPath
import com.doodleflow.core.model.DrawingPlacement
import com.doodleflow.core.model.GestureStroke
import kotlin.math.hypot

/** Turns strokes into timed gestures at [placement]. The pen moves at the same speed whatever the shape. */
internal class StrokeMapper(
    private val placement: DrawingPlacement,
    private val execution: DrawingExecutionConfiguration,
) {
    private val diagonal = hypot(placement.width, placement.height)

    fun map(path: DrawingPath): GestureStroke {
        val points = path.points.map(placement::toScreen)
        var length = 0f
        for (i in 1 until points.size) length += hypot(points[i].xPx - points[i - 1].xPx, points[i].yPx - points[i - 1].yPx)
        val duration = (execution.diagonalStrokeMillis * length / diagonal).toLong()
        return GestureStroke(points, duration.coerceAtLeast(execution.minStrokeMillis))
    }
}
