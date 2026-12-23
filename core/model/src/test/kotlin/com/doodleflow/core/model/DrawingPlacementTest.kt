package com.doodleflow.core.model

import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DrawingPlacementTest {
    private val screen = ScreenMetrics(1080, 2400, 420)

    private fun assertAt(x: Float, y: Float, point: ScreenPoint) {
        assertEquals(x, point.xPx, 0.01f)
        assertEquals(y, point.yPx, 0.01f)
    }

    @Test
    fun fitsUprightAndCentred() {
        val placement = DrawingPlacement.fitting(CanvasBounds(100, 200, 900, 1000), 2f)
        assertAt(100f, 400f, placement.toScreen(DrawingPoint(0f, 0f)))
        assertAt(900f, 800f, placement.toScreen(DrawingPoint(1f, 1f)))
        assertEquals(CanvasBounds(100, 400, 900, 800), placement.bounds(screen))
    }

    @Test
    fun turnsClockwiseAroundTheCentre() {
        val placement = DrawingPlacement(500f, 1000f, 400f, 200f, 90f)
        assertAt(600f, 800f, placement.toScreen(DrawingPoint(0f, 0f)))
        assertAt(600f, 1200f, placement.toScreen(DrawingPoint(1f, 0f)))
        assertEquals(CanvasBounds(400, 800, 600, 1200), placement.bounds(screen))
        val tilted = placement.copy(rotationDegrees = 45f)
        assertEquals(424.26f, tilted.outerWidth, 0.01f)
        assertAt(500f, 1000f, tilted.toScreen(DrawingPoint(0.5f, 0.5f)))
    }

    @Test
    fun knowsWhenItLeavesTheScreen() {
        val placement = DrawingPlacement(540f, 1200f, 1080f, 400f)
        assertTrue(placement.isInside(screen))
        assertFalse(placement.copy(rotationDegrees = 10f, height = 2400f).isInside(screen))
        assertFalse(placement.copy(centerX = 530f).isInside(screen))
        assertFailsWith<IllegalArgumentException> { placement.copy(width = 0f) }
        assertFailsWith<IllegalArgumentException> { placement.copy(rotationDegrees = Float.NaN) }
    }
}
