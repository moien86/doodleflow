package com.doodleflow.engine.image

import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/**
 * The direction in which the forms of a picture run: along hair, around a cheek, down a fold. Computed from the
 * smoothed structure tensor. Stored at 1/[step] of the image size, since neighbouring pixels agree anyway.
 */
internal class FlowField private constructor(
    private val width: Int,
    private val height: Int,
    private val step: Int,
    private val dirX: FloatArray,
    private val dirY: FloatArray,
) {
    fun x(px: Float, py: Float): Float = dirX[index(px, py)]
    fun y(px: Float, py: Float): Float = dirY[index(px, py)]

    private fun index(px: Float, py: Float): Int =
        (py / step).toInt().coerceIn(0, height - 1) * width + (px / step).toInt().coerceIn(0, width - 1)

    companion object {
        /**
         * [sigma] is the size of the forms that count, in image pixels. Where the picture is flat the flow has no
         * direction of its own and turns to a diagonal by [restlessness].
         */
        fun of(image: GrayImage, sigma: Float, step: Int, restlessness: Float): FlowField {
            val source = if (step == 1) image else image.shrunk(step)
            val w = source.width
            val h = source.height
            val xx = FloatArray(w * h)
            val yy = FloatArray(w * h)
            val xy = FloatArray(w * h)
            forEachRow(h) { y ->
                for (x in 0 until w) {
                    val gx = source[x + 1, y - 1] + 2 * source[x + 1, y] + source[x + 1, y + 1] -
                        source[x - 1, y - 1] - 2 * source[x - 1, y] - source[x - 1, y + 1]
                    val gy = source[x - 1, y + 1] + 2 * source[x, y + 1] + source[x + 1, y + 1] -
                        source[x - 1, y - 1] - 2 * source[x, y - 1] - source[x + 1, y - 1]
                    val i = y * w + x
                    xx[i] = gx * gx
                    yy[i] = gy * gy
                    // The gradient of a 45 degree hatch line, as if it were faintly drawn everywhere.
                    xy[i] = gx * gy + restlessness
                }
            }
            val smooth = (sigma / step).coerceAtLeast(0.7f)
            val sxx = GrayImage(w, h, xx).blurred(smooth).values
            val syy = GrayImage(w, h, yy).blurred(smooth).values
            val sxy = GrayImage(w, h, xy).blurred(smooth).values
            forEachRow(h) { y ->
                for (i in y * w until (y + 1) * w) {
                    val along = 0.5f * atan2(2 * sxy[i], sxx[i] - syy[i]) + HALF_PI
                    sxx[i] = cos(along)
                    syy[i] = sin(along)
                }
            }
            return FlowField(w, h, step, sxx, syy)
        }

        private const val HALF_PI = 1.5707964f
    }
}

private fun GrayImage.shrunk(step: Int): GrayImage {
    val w = (width / step).coerceAtLeast(3)
    val h = (height / step).coerceAtLeast(3)
    val out = FloatArray(w * h)
    forEachRow(h) { y ->
        for (x in 0 until w) {
            var sum = 0f
            for (dy in 0 until step) for (dx in 0 until step) sum += this[x * step + dx, y * step + dy]
            out[y * w + x] = sum / (step * step)
        }
    }
    return GrayImage(w, h, out)
}
