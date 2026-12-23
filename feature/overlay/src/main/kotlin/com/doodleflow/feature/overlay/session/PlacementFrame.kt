package com.doodleflow.feature.overlay.session

import com.doodleflow.core.model.CanvasBounds
import com.doodleflow.core.model.DrawingPlacement
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

/** Handles on the frame, at a position in drawing space. */
internal enum class Grip(val x: Float, val y: Float) {
    ROTATE(0f, 0f),
    RESIZE(1f, 1f),
    WIDTH(1f, 0.5f),
    HEIGHT(0.5f, 1f),
}

/**
 * The drawing while the user moves, resizes and turns it. The fields are what the fingers ask for; [placement] is what
 * they get: inside the screen, not too small, and exactly straight when nearly straight. Keeping both means that the
 * drawing stays under the fingers after it touched a limit. Call [settled] when the fingers leave.
 */
internal data class PlacementFrame(
    private val centerX: Float,
    private val centerY: Float,
    private val width: Float,
    private val height: Float,
    private val rotation: Float,
    private val screenWidth: Int,
    private val screenHeight: Int,
) {
    private val smallestLength = minOf(screenWidth, screenHeight) * 0.2f
    private val smallestSide = minOf(screenWidth, screenHeight) * 0.05f

    val placement: DrawingPlacement = run {
        val grown = maxOf(1f, smallestLength / maxOf(width, height))
        val asked = DrawingPlacement(0f, 0f, width * grown, height * grown, snapped(rotation))
        val scale = minOf(1f, screenWidth / asked.outerWidth, screenHeight / asked.outerHeight)
        val halfWidth = asked.outerWidth * scale / 2
        val halfHeight = asked.outerHeight * scale / 2
        asked.copy(
            centerX = centerX.coerceIn(halfWidth, maxOf(halfWidth, screenWidth - halfWidth)),
            centerY = centerY.coerceIn(halfHeight, maxOf(halfHeight, screenHeight - halfHeight)),
            width = asked.width * scale,
            height = asked.height * scale,
        )
    }

    fun settled(): PlacementFrame = of(placement, screenWidth, screenHeight)

    /** Follows one or more fingers around their centre at [x], [y]. */
    fun transformedBy(x: Float, y: Float, panX: Float, panY: Float, zoom: Float, degrees: Float): PlacementFrame {
        val (dx, dy) = turned((centerX - x) * zoom, (centerY - y) * zoom, degrees)
        return copy(
            centerX = x + dx + panX,
            centerY = y + dy + panY,
            width = width * zoom,
            height = height * zoom,
            rotation = rotation + degrees,
        )
    }

    /** Portrait to landscape and back, by going on to the next straight position. Keeps the size it was given, so a full turn leads back to where it started. */
    fun turnedByQuarter(): PlacementFrame = copy(rotation = (floor(snapped(rotation) / 90f) + 1) * 90f)

    /** Pulls [grip] of a settled frame from one screen position to another. */
    fun pulled(grip: Grip, fromX: Float, fromY: Float, toX: Float, toY: Float, stretch: Boolean): PlacementFrame {
        if (grip == Grip.ROTATE) {
            val before = atan2(fromY - centerY, fromX - centerX)
            val after = atan2(toY - centerY, toX - centerX)
            return copy(rotation = rotation + Math.toDegrees((after - before).toDouble()).toFloat())
        }
        val (pullX, pullY) = turned(toX - fromX, toY - fromY, -rotation)
        val newWidth: Float
        val newHeight: Float
        if (grip == Grip.RESIZE && !stretch) {
            // How far the pull goes along the diagonal.
            val factor = ((width + pullX) * width + (height + pullY) * height) / (width * width + height * height)
            val smallest = minOf(1f, smallestLength / maxOf(width, height))
            newWidth = width * factor.coerceAtLeast(smallest)
            newHeight = height * factor.coerceAtLeast(smallest)
        } else {
            newWidth = if (grip == Grip.HEIGHT) width else (width + pullX).coerceAtLeast(minOf(width, smallestSide))
            newHeight = if (grip == Grip.WIDTH) height else (height + pullY).coerceAtLeast(minOf(height, smallestSide))
        }
        val part = roomFor(newWidth, newHeight)
        return resizedTo(width + (newWidth - width) * part, height + (newHeight - height) * part)
    }

    /** Keeps the corner opposite of [Grip.RESIZE] where it is. */
    private fun resizedTo(newWidth: Float, newHeight: Float): PlacementFrame {
        val (dx, dy) = turned((newWidth - width) / 2, (newHeight - height) / 2, rotation)
        return copy(centerX = centerX + dx, centerY = centerY + dy, width = newWidth, height = newHeight)
    }

    /** How much of the way to a new size, 0..1, fits on the screen. The corners move in straight lines. */
    private fun roomFor(newWidth: Float, newHeight: Float): Float {
        val from = raw()
        val to = resizedTo(newWidth, newHeight).raw()
        var part = 1f
        fun limit(start: Float, end: Float, size: Int) {
            if (end < -SLACK && end < start) part = minOf(part, ((start + SLACK) / (start - end)).coerceAtLeast(0f))
            if (end > size + SLACK && end > start) part = minOf(part, ((size + SLACK - start) / (end - start)).coerceAtLeast(0f))
        }
        for (x in listOf(0f, 1f)) for (y in listOf(0f, 1f)) {
            limit(from.screenX(x, y), to.screenX(x, y), screenWidth)
            limit(from.screenY(x, y), to.screenY(x, y), screenHeight)
        }
        return part
    }

    private fun raw() = DrawingPlacement(centerX, centerY, width, height, rotation)

    companion object {
        private const val SNAP_DEGREES = 4f
        private const val SLACK = 0.01f

        fun of(placement: DrawingPlacement, screenWidth: Int, screenHeight: Int) = with(placement) {
            PlacementFrame(centerX, centerY, width, height, rotationDegrees, screenWidth, screenHeight)
        }

        /** Centred at a comfortable size. */
        fun initial(aspectRatio: Float, screenWidth: Int, screenHeight: Int): PlacementFrame {
            val area = CanvasBounds(
                left = (screenWidth * 0.12f).toInt(),
                top = (screenHeight * 0.22f).toInt(),
                right = (screenWidth * 0.88f).toInt(),
                bottom = (screenHeight * 0.72f).toInt(),
            )
            return of(DrawingPlacement.fitting(area, aspectRatio), screenWidth, screenHeight).settled()
        }

        /** In -180..180, and exactly straight when it is nearly that. */
        private fun snapped(degrees: Float): Float {
            val straight = (degrees / 90f).roundToInt() * 90f
            val result = (if (abs(degrees - straight) <= SNAP_DEGREES) straight else degrees) % 360f
            return if (result > 180f) result - 360f else if (result <= -180f) result + 360f else result
        }

        private fun turned(x: Float, y: Float, degrees: Float): Pair<Float, Float> {
            val angle = Math.toRadians(degrees.toDouble())
            val cos = cos(angle).toFloat()
            val sin = sin(angle).toFloat()
            return x * cos - y * sin to x * sin + y * cos
        }
    }
}

/** The closest handle within [reach] pixels. */
internal fun DrawingPlacement.gripAt(x: Float, y: Float, reach: Float, grips: List<Grip>): Grip? = grips
    .associateWith { hypot(screenX(it.x, it.y) - x, screenY(it.x, it.y) - y) }
    .filterValues { it <= reach }
    .minByOrNull { it.value }?.key
