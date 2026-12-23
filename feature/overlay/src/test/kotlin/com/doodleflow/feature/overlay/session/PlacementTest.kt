package com.doodleflow.feature.overlay.session

import com.doodleflow.core.model.BrushConfiguration
import com.doodleflow.core.model.BrushTrack
import com.doodleflow.core.model.CanvasBounds
import com.doodleflow.core.model.ColorPaletteConfiguration
import com.doodleflow.core.model.OverlayCalibration
import com.doodleflow.core.model.ScreenMetrics
import com.doodleflow.core.model.ScreenPoint
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.Test

class PlacementTest {
    private val screen = ScreenMetrics(1080, 2400, 420)

    private fun controls(canvas: CanvasBounds, vararg tools: ScreenPoint) =
        ControlPlacement.find(OverlayCalibration(screen, canvas, ColorPaletteConfiguration(tools.toList()), null, 0))

    @Test
    fun controlsAvoidTheCanvas() {
        assertTrue(assertNotNull(controls(CanvasBounds(0, 600, 1080, 2400))).yPx < 600)
        assertTrue(assertNotNull(controls(CanvasBounds(0, 0, 1080, 1800))).yPx >= 1800)
        assertNull(controls(CanvasBounds(0, 0, 1080, 2400)))
    }

    @Test
    fun controlsAvoidTools() {
        val canvas = CanvasBounds(0, 600, 1080, 2400)
        val free = assertNotNull(controls(canvas))
        val moved = assertNotNull(controls(canvas, ScreenPoint(540f, free.yPx + 40)))
        assertTrue(moved != free)
    }

    @Test
    fun controlsAvoidTheWholeBrushSlider() {
        val canvas = CanvasBounds(0, 600, 1080, 1800)
        val y = assertNotNull(controls(canvas)).yPx + 40
        // Both ends are clear of the controls, the middle is not.
        val slider = BrushConfiguration(BrushTrack(ScreenPoint(20f, y), ScreenPoint(1060f, y)))
        val found = assertNotNull(ControlPlacement.find(OverlayCalibration(screen, canvas, ColorPaletteConfiguration(emptyList()), slider, 0)))
        assertTrue(found.yPx > y || found.yPx + ControlPlacement.HEIGHT_DP * 420 / 160f < y)
    }

    @Test
    fun frameStaysOnScreenAndInProportion() {
        var frame = PlacementFrame.initial(null, 0.5f, 1080, 2400)
        frame = frame.movedBy(-5_000f, 5_000f)
        assertEquals(0f, frame.left)
        assertEquals(2400f, frame.top + frame.height, 0.5f)
        frame = frame.zoomedBy(100f)
        assertEquals(1080f, frame.width)
        assertEquals(CanvasBounds(0, 240, 1080, 2400), frame.toCanvas())
        frame = frame.zoomedBy(0.0001f)
        assertEquals(216f, frame.width)
        assertEquals(frame.width * 2, frame.height)
    }

    @Test
    fun cornerResizeKeepsTheOppositeCorner() {
        val frame = PlacementFrame.initial(CanvasBounds(500, 500, 900, 900), 1f, 1080, 2400)
        val grown = frame.resizedBy(10_000f)
        assertEquals(500f, grown.left)
        assertEquals(500f, grown.top)
        assertEquals(580f, grown.width)
    }
}
