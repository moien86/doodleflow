package com.doodleflow.feature.overlay.session

import kotlin.math.cos
import kotlin.math.sin

/**
 * Where the bubble rests: always against the left or right edge, at a height kept as a fraction of the screen so
 * it survives rotation. All results are in screen pixels.
 */
internal data class BubblePlacement(val onRight: Boolean = true, val heightFraction: Float = 0.5f) {

    /** Top left corner of the resting bubble. It is tucked partly behind the edge to cover as little as possible. */
    fun restingCorner(screenWidth: Int, screenHeight: Int, size: Int): Pair<Int, Int> {
        val tucked = (size * TUCKED).toInt()
        val x = if (onRight) screenWidth - size + tucked else -tucked
        return x to (screenHeight * heightFraction - size / 2f).toInt().coerceIn(0, (screenHeight - size).coerceAtLeast(0))
    }

    /** Centre of the opened bubble: fully visible, and moved up or down if the fan would not fit. */
    fun menuCentre(screenWidth: Int, screenHeight: Int, size: Int, radius: Int): Pair<Int, Int> {
        val x = if (onRight) screenWidth - size * 3 / 4 else size * 3 / 4
        val reach = radius + size
        return x to (screenHeight * heightFraction).toInt().coerceIn(reach, maxOf(reach, screenHeight - reach))
    }

    companion object {
        private const val TUCKED = 0.3f
        private const val HIGHEST = 0.08f
        private const val LOWEST = 0.92f

        /** Snaps a bubble dropped with its centre at ([x], [y]) to the nearer side edge. */
        fun droppedAt(x: Float, y: Float, screenWidth: Int, screenHeight: Int) =
            BubblePlacement(x >= screenWidth / 2f, (y / screenHeight).coerceIn(HIGHEST, LOWEST))

        /** Offsets of [count] actions on an arc that opens towards the middle of the screen, top to bottom. */
        fun fan(count: Int, radius: Float, onRight: Boolean): List<Pair<Float, Float>> = List(count) { i ->
            val angle = Math.toRadians(if (count == 1) 0.0 else -SPREAD + 2 * SPREAD * i / (count - 1))
            val x = radius * cos(angle).toFloat()
            (if (onRight) -x else x) to radius * sin(angle).toFloat()
        }

        private const val SPREAD = 58.0
    }
}
