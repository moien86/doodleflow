package com.doodleflow.engine.drawing

import com.doodleflow.core.model.CanvasBounds
import com.doodleflow.core.model.DrawingExecutionConfiguration
import com.doodleflow.core.model.DrawingPath
import com.doodleflow.core.model.GestureStroke
import com.doodleflow.core.model.ScreenPoint
import kotlin.math.hypot

/**
 * The only place drawing space (0..1) becomes screen pixels. The drawing is fitted inside [canvas] keeping its
 * aspect ratio, centred.
 */
internal class StrokeMapper(
    private val canvas: CanvasBounds,
    aspectRatio: Float,
    private val execution: DrawingExecutionConfiguration,
) {
    private val width = minOf(canvas.widthPx.toFloat(), canvas.heightPx * aspectRatio)
    private val height = width / aspectRatio
    private val left = canvas.left + (canvas.widthPx - width) / 2
    private val top = canvas.top + (canvas.heightPx - height) / 2
    private val diagonal = hypot(canvas.widthPx.toFloat(), canvas.heightPx.toFloat())

    fun map(path: DrawingPath): GestureStroke {
        val points = path.points.map { ScreenPoint(left + it.x * width, top + it.y * height) }
        var length = 0f
        for (i in 1 until points.size) length += hypot(points[i].xPx - points[i - 1].xPx, points[i].yPx - points[i - 1].yPx)
        val duration = (execution.diagonalStrokeMillis * length / diagonal).toLong()
        return GestureStroke(points, duration.coerceAtLeast(execution.minStrokeMillis))
    }
}
