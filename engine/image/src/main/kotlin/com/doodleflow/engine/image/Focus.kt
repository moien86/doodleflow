package com.doodleflow.engine.image

import kotlin.math.hypot

/** A round area, in pixels of the working image, that deserves more care than the rest. Usually a face. */
internal data class FocusArea(val x: Float, val y: Float, val radius: Float) {
    fun scaled(factor: Float) = FocusArea(x * factor, y * factor, radius * factor)
}

/** 1 inside a focus area, fading to 0 around it. */
internal fun List<FocusArea>.weightAt(x: Float, y: Float): Float {
    var weight = 0f
    for (area in this) {
        val distance = hypot(x - area.x, y - area.y) / area.radius
        weight = maxOf(weight, ((FADE_END - distance) / (FADE_END - 1f)).coerceIn(0f, 1f))
    }
    return weight
}

private const val FADE_END = 1.5f
