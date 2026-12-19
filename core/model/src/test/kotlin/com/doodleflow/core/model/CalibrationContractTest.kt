package com.doodleflow.core.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CalibrationContractTest {

    private val screen = ScreenMetrics(widthPx = 1080, heightPx = 2400, densityDpi = 420)

    private fun brush(min: Int = 0, max: Int = 10) = BrushConfiguration(
        track = BrushTrack(ScreenPoint(100f, 2000f), ScreenPoint(500f, 2000f)),
        minSizeIndex = min,
        maxSizeIndex = max,
    )

    private fun calibration(
        screen: ScreenMetrics = this.screen,
        bounds: CanvasBounds = CanvasBounds(60, 300, 1020, 1620),
    ) = OverlayCalibration(
        screen = screen,
        canvas = CanvasConfiguration(bounds),
        palette = ColorPaletteConfiguration(listOf(ScreenPoint(80f, 1900f), ScreenPoint(160f, 1900f))),
        brush = brush(),
        calibratedAtMillis = 1_700_000_000_000L,
    )

    @Test
    fun brushMapLinearlyAlongTheTrackCentreline() {
        assertEquals(ScreenPoint(100f, 2000f), brush().pointFor(0))
        assertEquals(ScreenPoint(500f, 2000f), brush().pointFor(10))
        assertEquals(ScreenPoint(300f, 2000f), brush().pointFor(5))
    }

    @Test
    fun brushClampsInsteadOfDispatchingOffTrack() {
        val b = brush()
        assertEquals(b.track.start, b.pointFor(-4))
        assertEquals(b.track.end, b.pointFor(99))
    }

    @Test
    fun brushSizeMappingRoundTrips() {
        val b = brush()
        for (index in 0..10) assertEquals(index, b.sizeIndexFor(b.pointFor(index)), "index $index")
    }

    @Test
    fun brushRejectsAnAscendingRange() {
        assertFailsWith<IllegalArgumentException> { brush(min = 5, max = 5) }
        assertFailsWith<IllegalArgumentException> { brush(min = 8, max = 2) }
    }

    @Test
    fun calibrationIsValidOnlyForTheMatchingDisplay() {
        assertTrue(calibration().isValidFor(ScreenMetrics(1080, 2400, 420)))
        assertFalse(calibration().isValidFor(ScreenMetrics(2400, 1080, 420)), "rotation changes size")
        assertFalse(calibration().isValidFor(ScreenMetrics(1080, 2400, 480)), "display size changes density")
    }

    @Test
    fun calibrationRejectsGeometryOutsideTheRecordedScreen() {
        assertTrue(calibration().liesWithinScreen())
        assertFalse(calibration(bounds = CanvasBounds(60, 300, 1200, 1620)).liesWithinScreen())
    }

    @Test
    fun canvasBoundsRequirePositiveAreaAndOnScreenOrigin() {
        assertEquals(960, CanvasBounds(60, 300, 1020, 1620).widthPx)
        assertFailsWith<IllegalArgumentException> { CanvasBounds(0, 0, 0, 100) }
        assertFailsWith<IllegalArgumentException> { CanvasBounds(-10, 0, 100, 100) }
    }

    @Test
    fun paletteOrderIsTheContract() {
        val palette = ColorPaletteConfiguration(listOf(ScreenPoint(10f, 20f), ScreenPoint(30f, 40f)))
        assertEquals(2, palette.size)
        assertEquals(ScreenPoint(30f, 40f), palette.locationFor(1))
        assertFailsWith<IllegalArgumentException> { palette.locationFor(2) }
        assertFailsWith<IllegalArgumentException> { ColorPaletteConfiguration(emptyList()) }
    }

    @Test
    fun drawingSpaceRejectsPixelLookingCoordinates() {
        assertFailsWith<IllegalArgumentException> { DrawingPoint(0.5f, 720f) }
        assertFailsWith<IllegalArgumentException> { DrawingPoint(Float.NaN, 0f) }
        assertFailsWith<IllegalArgumentException> { ScreenPoint(-1f, 0f) }
    }

    @Test
    fun strokeNeedsTwoPointsToBeDispatchable() {
        assertFailsWith<IllegalArgumentException> {
            DrawingPath(listOf(DrawingPoint(0f, 0f)))
        }
        assertEquals(2, DrawingPath(listOf(DrawingPoint(0f, 0f), DrawingPoint(1f, 1f))).pointCount)
    }
}
