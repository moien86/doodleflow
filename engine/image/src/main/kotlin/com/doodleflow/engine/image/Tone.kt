package com.doodleflow.engine.image

import com.doodleflow.core.model.InkColor
import kotlin.math.abs

internal object Tone {
    /**
     * Luminance stretched between its 2nd and 98th percentile, so dull photos still use the full range.
     * Null for a practically flat image, where stretching would only amplify noise.
     */
    fun of(image: PixelImage, invert: Boolean): GrayImage? {
        val histogram = IntArray(LEVELS)
        val values = FloatArray(image.argb.size) { i ->
            val p = image.argb[i]
            val value = (0.299f * (p shr 16 and 0xFF) + 0.587f * (p shr 8 and 0xFF) + 0.114f * (p and 0xFF)) / 255f
            histogram[(value * (LEVELS - 1)).toInt().coerceIn(0, LEVELS - 1)]++
            value
        }
        val black = percentile(histogram, 0.02f, values.size)
        val range = percentile(histogram, 0.98f, values.size) - black
        if (range < MIN_CONTRAST) return null
        for (i in values.indices) {
            val stretched = ((values[i] - black) / range).coerceIn(0f, 1f)
            values[i] = if (invert) 1f - stretched else stretched
        }
        return GrayImage(image.width, image.height, values)
    }

    private fun percentile(histogram: IntArray, fraction: Float, total: Int): Float {
        var left = (total * fraction).toInt()
        for (level in histogram.indices) {
            left -= histogram[level]
            if (left < 0) return level / (LEVELS - 1f)
        }
        return 1f
    }

    private const val LEVELS = 1024
    private const val MIN_CONTRAST = 0.05f
}

internal object Ink {
    /** Ink closest in hue to the photo under [line]; greys and very dark areas stay black. */
    fun closest(image: PixelImage, line: Polyline): Int {
        var r = 0
        var g = 0
        var b = 0
        for (p in line) {
            val pixel = image.argb[p.y.toInt().coerceIn(0, image.height - 1) * image.width + p.x.toInt().coerceIn(0, image.width - 1)]
            r += pixel shr 16 and 0xFF
            g += pixel shr 8 and 0xFF
            b += pixel and 0xFF
        }
        val n = line.size * 255f
        val hue = hueOf(r / n, g / n, b / n) ?: return InkColor.BLACK.ordinal
        return COLORED.minBy { (_, inkHue) -> abs(hue - inkHue).let { minOf(it, 360f - it) } }.first.ordinal
    }

    private fun hueOf(r: Float, g: Float, b: Float): Float? {
        val max = maxOf(r, g, b)
        val chroma = max - minOf(r, g, b)
        if (max < 0.15f || chroma / max < 0.25f) return null
        val sector = when (max) {
            r -> (g - b) / chroma + if (g < b) 6f else 0f
            g -> (b - r) / chroma + 2f
            else -> (r - g) / chroma + 4f
        }
        return sector * 60f
    }

    private val COLORED = InkColor.entries.filter { it != InkColor.BLACK }.map { ink ->
        val c = ink.argb
        ink to checkNotNull(hueOf((c shr 16 and 0xFF) / 255f, (c shr 8 and 0xFF) / 255f, (c and 0xFF) / 255f))
    }
}
