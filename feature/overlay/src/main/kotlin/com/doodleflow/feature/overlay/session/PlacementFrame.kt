package com.doodleflow.feature.overlay.session

import com.doodleflow.core.model.CanvasBounds
import kotlin.math.roundToInt

/** The rectangle the user drags over the canvas, in screen pixels. Always inside the screen, always in proportion. */
internal data class PlacementFrame(
    val left: Float,
    val top: Float,
    val width: Float,
    private val aspectRatio: Float,
    private val screenWidth: Int,
    private val screenHeight: Int,
) {
    val height: Float get() = width / aspectRatio

    fun movedBy(dx: Float, dy: Float): PlacementFrame = copy(left = left + dx, top = top + dy).fitted()

    /** Grows or shrinks around the centre. */
    fun zoomedBy(factor: Float): PlacementFrame {
        val resized = copy(width = width * factor).fitted()
        return resized.copy(left = left + (width - resized.width) / 2, top = top + (height - resized.height) / 2).fitted()
    }

    /** Moves the bottom right corner, keeping the top left one. */
    fun resizedBy(dx: Float): PlacementFrame {
        val room = minOf(screenWidth - left, (screenHeight - top) * aspectRatio)
        return copy(width = (width + dx).coerceAtMost(room)).fitted()
    }

    private fun fitted(): PlacementFrame {
        val largest = minOf(screenWidth.toFloat(), screenHeight * aspectRatio)
        val fittedWidth = width.coerceIn(minOf(largest, screenWidth * MIN_FRACTION), largest)
        return copy(
            width = fittedWidth,
            left = left.coerceIn(0f, screenWidth - fittedWidth),
            top = top.coerceIn(0f, (screenHeight - fittedWidth / aspectRatio).coerceAtLeast(0f)),
        )
    }

    fun toCanvas(): CanvasBounds {
        val x = left.roundToInt().coerceIn(0, screenWidth - 1)
        val y = top.roundToInt().coerceIn(0, screenHeight - 1)
        return CanvasBounds(
            left = x,
            top = y,
            right = (left + width).roundToInt().coerceIn(x + 1, screenWidth),
            bottom = (top + height).roundToInt().coerceIn(y + 1, screenHeight),
        )
    }

    companion object {
        private const val MIN_FRACTION = 0.2f

        /** Starts at [previous] when there is one, otherwise centred at a comfortable size. */
        fun initial(previous: CanvasBounds?, aspectRatio: Float, screenWidth: Int, screenHeight: Int): PlacementFrame {
            val area = previous ?: CanvasBounds(
                left = (screenWidth * 0.12f).toInt(),
                top = (screenHeight * 0.22f).toInt(),
                right = (screenWidth * 0.88f).toInt(),
                bottom = (screenHeight * 0.72f).toInt(),
            )
            val width = minOf(area.widthPx.toFloat(), area.heightPx * aspectRatio)
            val height = width / aspectRatio
            return PlacementFrame(
                left = area.left + (area.widthPx - width) / 2,
                top = area.top + (area.heightPx - height) / 2,
                width = width,
                aspectRatio = aspectRatio,
                screenWidth = screenWidth,
                screenHeight = screenHeight,
            ).fitted()
        }
    }
}
