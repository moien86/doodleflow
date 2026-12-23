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
}
