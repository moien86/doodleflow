package com.doodleflow.engine.image

import com.doodleflow.core.model.DrawingComplexity
import com.doodleflow.core.model.DrawingStyle
import com.doodleflow.core.model.InkColor
import com.doodleflow.core.model.ProcessingConfiguration
import com.google.common.truth.Truth.assertThat
import kotlin.math.abs
import kotlin.math.hypot
import org.junit.Test

class PhotoTracerTest {
    private val size = 200

    private fun image(pixel: (Int, Int) -> Int) = PixelImage(size, size, IntArray(size * size) { pixel(it % size, it / size) })

    private fun disc(color: Int, radius: Float = 60f) = image { x, y ->
        if (hypot(x - 100f, y - 100f) < radius) color else 0xFFFFFFFF.toInt()
    }

    private fun configuration(style: DrawingStyle, complexity: DrawingComplexity = DrawingComplexity.MEDIUM) =
        ProcessingConfiguration(style, complexity, workingSizePx = size)

    @Test
    fun `a flat image has nothing to trace`() {
        for (style in DrawingStyle.entries) {
            assertThat(PhotoTracer.trace(image { _, _ -> 0xFF808080.toInt() }, configuration(style))).isNull()
        }
    }

    @Test
    fun `line art of a disc is its outline`() {
        val drawing = PhotoTracer.trace(disc(0xFF000000.toInt()), configuration(DrawingStyle.LINE_ART))!!
        val points = drawing.paths.flatMap { it.points }
        for (p in points) {
            val radius = hypot(p.x * (size - 1) - 100f, p.y * (size - 1) - 100f)
            assertThat(abs(radius - 60f)).isLessThan(3f)
        }
        // The whole circle is covered, not only an arc of it.
        assertThat(points.minOf { it.x }).isLessThan(0.23f)
        assertThat(points.maxOf { it.x }).isGreaterThan(0.77f)
        assertThat(points.minOf { it.y }).isLessThan(0.23f)
        assertThat(points.maxOf { it.y }).isGreaterThan(0.77f)
    }

    @Test
    fun `pencil shades the dark side and invert shades the other`() {
        val half = image { x, _ -> if (x < size / 2) 0xFF101010.toInt() else 0xFFF0F0F0.toInt() }
        fun shadedOnLeft(invert: Boolean): Double {
            val drawing = PhotoTracer.trace(half, configuration(DrawingStyle.PENCIL).copy(invert = invert))!!
            return drawing.paths.map { path -> path.points.map { it.x }.average() }.count { it < 0.49 } / drawing.pathCount.toDouble()
        }
        assertThat(shadedOnLeft(invert = false)).isGreaterThan(0.8)
        assertThat(shadedOnLeft(invert = true)).isLessThan(0.2)
    }

    @Test
    fun `only the artistic style uses coloured ink`() {
        val pinkDisc = disc(0xFFD02070.toInt())
        val artistic = PhotoTracer.trace(pinkDisc, configuration(DrawingStyle.ARTISTIC))!!
        assertThat(artistic.paths.map { InkColor.of(it.colorIndex) }).contains(InkColor.PINK)
        val sketch = PhotoTracer.trace(pinkDisc, configuration(DrawingStyle.SKETCH))!!
        assertThat(sketch.paths.map { it.colorIndex }.toSet()).containsExactly(0)
    }

    @Test
    fun `more complexity means more strokes, within its limit`() {
        val stripes = image { x, y -> if ((x / 6 + y / 6) % 2 == 0) 0xFF000000.toInt() else 0xFFFFFFFF.toInt() }
        val counts = DrawingComplexity.entries.map {
            PhotoTracer.trace(stripes, configuration(DrawingStyle.LINE_ART, it))?.pathCount ?: 0
        }
        assertThat(counts).isInOrder()
        assertThat(counts.first()).isAtMost(60)
        assertThat(counts.last()).isGreaterThan(counts.first())
    }

    @Test
    fun `the same photo always gives the same drawing`() {
        val configuration = configuration(DrawingStyle.SKETCH)
        assertThat(PhotoTracer.trace(disc(0xFF000000.toInt()), configuration))
            .isEqualTo(PhotoTracer.trace(disc(0xFF000000.toInt()), configuration))
    }
}
