package com.doodleflow.engine.image

import com.doodleflow.core.domain.engine.TraceStage
import com.doodleflow.core.domain.engine.TraceStep
import com.doodleflow.core.model.DrawingComplexity
import com.doodleflow.core.model.DrawingQuality
import com.doodleflow.core.model.DrawingStyle
import com.doodleflow.core.model.InkColor
import com.doodleflow.core.model.ProcessingConfiguration
import com.google.common.truth.Truth.assertThat
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.sin
import kotlinx.coroutines.CancellationException
import org.junit.Assert.assertThrows
import org.junit.Test

class PhotoTracerTest {
    private val size = 200

    private fun image(pixel: (Int, Int) -> Int) = PixelImage(size, size, IntArray(size * size) { pixel(it % size, it / size) })

    private fun disc(color: Int, radius: Float = 60f) = image { x, y ->
        if (hypot(x - 100f, y - 100f) < radius) color else 0xFFFFFFFF.toInt()
    }

    private fun configuration(style: DrawingStyle, complexity: DrawingComplexity = DrawingComplexity.MEDIUM) =
        ProcessingConfiguration(style, complexity, workingSizePx = size)

    private fun trace(image: PixelImage, configuration: ProcessingConfiguration) = PhotoTracer(image, configuration).trace()

    @Test
    fun `a flat image has nothing to trace`() {
        for (style in DrawingStyle.entries) {
            assertThat(trace(image { _, _ -> 0xFF808080.toInt() }, configuration(style))).isNull()
        }
    }

    @Test
    fun `line art of a disc is its outline`() {
        val drawing = trace(disc(0xFF000000.toInt()), configuration(DrawingStyle.LINE_ART))!!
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
            val drawing = trace(half, configuration(DrawingStyle.PENCIL).copy(invert = invert))!!
            return drawing.paths.map { path -> path.points.map { it.x }.average() }.count { it < 0.49 } / drawing.pathCount.toDouble()
        }
        assertThat(shadedOnLeft(invert = false)).isGreaterThan(0.8)
        assertThat(shadedOnLeft(invert = true)).isLessThan(0.2)
    }

    @Test
    fun `only the artistic style uses coloured ink`() {
        val pinkDisc = disc(0xFFD02070.toInt())
        val artistic = trace(pinkDisc, configuration(DrawingStyle.ARTISTIC))!!
        assertThat(artistic.paths.map { InkColor.of(it.colorIndex) }).contains(InkColor.PINK)
        val sketch = trace(pinkDisc, configuration(DrawingStyle.SKETCH))!!
        assertThat(sketch.paths.map { it.colorIndex }.toSet()).containsExactly(0)
    }

    @Test
    fun `more complexity means more strokes, within its limit`() {
        // Waves of changing contrast. In a perfectly regular pattern rounding decides which edges win.
        val waves = image { x, y ->
            val v = 128 + 60 * sin(x / 9f + y / 17f) + 50 * sin(y / 7f - x / 23f)
            0xFF000000.toInt() or (v.toInt() * 0x010101)
        }
        val counts = DrawingComplexity.entries.map {
            trace(waves, configuration(DrawingStyle.LINE_ART, it))?.pathCount ?: 0
        }
        assertThat(counts).isInOrder()
        assertThat(counts.first()).isAtMost(60)
        assertThat(counts.last()).isGreaterThan(counts.first())
    }

    @Test
    fun `the same photo always gives the same drawing`() {
        val configuration = configuration(DrawingStyle.SKETCH)
        assertThat(trace(disc(0xFF000000.toInt()), configuration))
            .isEqualTo(trace(disc(0xFF000000.toInt()), configuration))
    }

    /** Soft shapes, a hard edge and fine lines: something for every pipeline to work on. */
    private val scene = image { x, y ->
        val shade = 128 + 100 * sin(x / 40f) * sin(y / 55f)
        val v = if (hypot(x - 70f, y - 80f) < 35) 30f else if (y > 140 && x % 9 < 2) 20f else shade
        0xFF000000.toInt() or (v.toInt() * 0x010101)
    }

    @Test
    fun `every quality level draws the photo differently, the higher the finer`() {
        val drawings = DrawingQuality.entries.map { trace(scene, configuration(DrawingStyle.PENCIL).copy(quality = it))!! }
        assertThat(drawings.toSet()).hasSize(3)
        assertThat(drawings.map { it.pathCount }).isInStrictOrder()
    }

    @Test
    fun `ultra max is black and white in every style`() {
        val red = image { x, y -> if (hypot(x - 100f, y - 100f) < 60) 0xFFD02070.toInt() else 0xFFFFE0A0.toInt() }
        for (style in DrawingStyle.entries) {
            val drawing = trace(red, configuration(style).copy(quality = DrawingQuality.ULTRA_MAX))!!
            assertThat(drawing.isBlackAndWhite).isTrue()
            assertThat(drawing.paths.map { it.colorIndex }.toSet()).containsExactly(InkColor.BLACK.ordinal)
        }
    }

    @Test
    fun `features in a face survive where the same faint line elsewhere does not`() {
        // A faint and a strong ring; without focus the strong one uses up what may become a line.
        val rings = image { x, y ->
            val v = when {
                abs(hypot(x - 50f, y - 100f) - 20) < 1.5f -> 188
                abs(hypot(x - 150f, y - 100f) - 40) < 1.5f -> 0
                else -> 225
            }
            0xFF000000.toInt() or (v * 0x010101)
        }
        val configuration = configuration(DrawingStyle.LINE_ART, DrawingComplexity.SIMPLE).copy(quality = DrawingQuality.ULTRA_MAX)
        fun faintPoints(focus: List<FocusArea>) = PhotoTracer(rings, configuration, focus).trace()!!
            .paths.filter { path -> path.points.all { it.x < 0.45f } }.sumOf { it.points.size }
        val plain = faintPoints(emptyList())
        val focused = faintPoints(listOf(FocusArea(50f, 100f, 40f)))
        assertThat(focused).isGreaterThan(plain)
    }

    @Test
    fun `steps come in order and what is inked stays`() {
        for (quality in DrawingQuality.entries) {
            val steps = ArrayList<TraceStep>()
            val result = PhotoTracer(scene, configuration(DrawingStyle.SKETCH).copy(quality = quality)) { steps += it }.trace()!!
            assertThat(steps.map { it.stage }).containsExactlyElementsIn(TraceStage.entries).inOrder()
            assertThat(steps[1].sketch!!.pathCount).isGreaterThan(0)
            // The progress screen draws the lines while the shading is computed, and goes on from there.
            val lines = steps[2].sketch!!.paths
            assertThat(result.paths.take(lines.size)).isEqualTo(lines)
        }
    }

    @Test
    fun `line art has no shading step`() {
        val steps = ArrayList<TraceStep>()
        PhotoTracer(scene, configuration(DrawingStyle.LINE_ART)) { steps += it }.trace()
        assertThat(steps.map { it.stage }).doesNotContain(TraceStage.SHADING)
    }

    @Test
    fun `throwing from a step abandons the work`() {
        assertThrows(CancellationException::class.java) {
            PhotoTracer(scene, configuration(DrawingStyle.SKETCH)) { throw CancellationException() }.trace()
        }
    }

    @Test
    fun `every quality is deterministic`() {
        for (quality in DrawingQuality.entries) {
            val configuration = configuration(DrawingStyle.PENCIL).copy(quality = quality)
            assertThat(trace(scene, configuration)).isEqualTo(trace(scene, configuration))
        }
    }
}
