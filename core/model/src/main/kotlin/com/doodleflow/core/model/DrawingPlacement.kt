package com.doodleflow.core.model

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin

/**
 * Where a drawing goes on the screen: a rectangle of [width] x [height] pixels around its centre, turned clockwise.
 * [width] and [height] are measured before turning and need not have the proportions of the drawing.
 *
 * The only place drawing space (0..1) becomes screen pixels. The preview and the run both use [toScreen], so the
 * strokes land where the user saw them.
 */
data class DrawingPlacement(
    val centerX: Float,
    val centerY: Float,
    val width: Float,
    val height: Float,
    val rotationDegrees: Float = 0f,
) {
    private val cos = cos(Math.toRadians(rotationDegrees.toDouble())).toFloat()
    private val sin = sin(Math.toRadians(rotationDegrees.toDouble())).toFloat()

    init {
        require(width > 0f && height > 0f) { "placement must have a size, got ${width}x$height" }
        require(listOf(centerX, centerY, width, height, rotationDegrees).all(Float::isFinite)) { "placement must be finite" }
    }

    /** Size of the upright rectangle around the turned drawing. */
    val outerWidth: Float get() = width * abs(cos) + height * abs(sin)
    val outerHeight: Float get() = width * abs(sin) + height * abs(cos)

    fun screenX(x: Float, y: Float): Float = centerX + (x - 0.5f) * width * cos - (y - 0.5f) * height * sin

    fun screenY(x: Float, y: Float): Float = centerY + (x - 0.5f) * width * sin + (y - 0.5f) * height * cos

    fun toScreen(point: DrawingPoint): ScreenPoint =
        ScreenPoint(screenX(point.x, point.y).coerceAtLeast(0f), screenY(point.x, point.y).coerceAtLeast(0f))

    fun isInside(screen: ScreenMetrics): Boolean =
        centerX - outerWidth / 2 >= -TOLERANCE && centerX + outerWidth / 2 <= screen.widthPx + TOLERANCE &&
            centerY - outerHeight / 2 >= -TOLERANCE && centerY + outerHeight / 2 <= screen.heightPx + TOLERANCE

    /** The whole pixels of [screen] the drawing can touch. */
    fun bounds(screen: ScreenMetrics): CanvasBounds {
        val left = floor(centerX - outerWidth / 2 + ROUNDING).toInt().coerceIn(0, screen.widthPx - 1)
        val top = floor(centerY - outerHeight / 2 + ROUNDING).toInt().coerceIn(0, screen.heightPx - 1)
        return CanvasBounds(
            left = left,
            top = top,
            right = ceil(centerX + outerWidth / 2 - ROUNDING).toInt().coerceIn(left + 1, screen.widthPx),
            bottom = ceil(centerY + outerHeight / 2 - ROUNDING).toInt().coerceIn(top + 1, screen.heightPx),
        )
    }

    companion object {
        private const val TOLERANCE = 0.5f

        /** Keeps 100.0001 from claiming another pixel. */
        private const val ROUNDING = 0.01f

        /** Upright, undistorted, as large as possible and centred in [area]. */
        fun fitting(area: CanvasBounds, aspectRatio: Float): DrawingPlacement {
            val width = minOf(area.widthPx.toFloat(), area.heightPx * aspectRatio)
            return DrawingPlacement(
                centerX = (area.left + area.right) / 2f,
                centerY = (area.top + area.bottom) / 2f,
                width = width,
                height = width / aspectRatio,
            )
        }
    }
}
