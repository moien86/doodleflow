package com.doodleflow.feature.overlay.session

import com.doodleflow.core.model.CanvasBounds
import com.doodleflow.core.model.DrawingPlacement
import com.doodleflow.core.model.ScreenMetrics
import kotlin.random.Random
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.Test

class PlacementFrameTest {
    private val screen = ScreenMetrics(1080, 2400, 420)

    private fun frame(centerX: Float, centerY: Float, width: Float, height: Float, rotation: Float = 0f) =
        PlacementFrame.of(DrawingPlacement(centerX, centerY, width, height, rotation), 1080, 2400)

    private fun PlacementFrame.moved(dx: Float, dy: Float) = transformedBy(0f, 0f, dx, dy, 1f, 0f)
    private fun PlacementFrame.zoomed(zoom: Float) = placement.let { transformedBy(it.centerX, it.centerY, 0f, 0f, zoom, 0f) }
    private fun PlacementFrame.twisted(degrees: Float) = placement.let { transformedBy(it.centerX, it.centerY, 0f, 0f, 1f, degrees) }

    private fun assertClose(expected: DrawingPlacement, actual: DrawingPlacement) {
        assertEquals(expected.centerX, actual.centerX, 0.1f)
        assertEquals(expected.centerY, actual.centerY, 0.1f)
        assertEquals(expected.width, actual.width, 0.1f)
        assertEquals(expected.height, actual.height, 0.1f)
        assertEquals(expected.rotationDegrees, actual.rotationDegrees, 0.01f)
    }

    @Test
    fun staysOnTheScreenAndInProportion() {
        val pushed = PlacementFrame.initial(0.5f, 1080, 2400).moved(-5_000f, 5_000f)
        assertEquals(0, pushed.placement.bounds(screen).left)
        assertEquals(2400, pushed.placement.bounds(screen).bottom)
        val largest = pushed.settled().zoomed(100f)
        assertEquals(CanvasBounds(0, 240, 1080, 2400), largest.placement.bounds(screen))
        val smallest = largest.settled().zoomed(0.0001f)
        assertEquals(216f, smallest.placement.height, 0.1f)
        assertEquals(108f, smallest.placement.width, 0.1f)
    }

    @Test
    fun theDrawingWaitsForTheFingersThatWentTooFar() {
        val start = frame(500f, 1000f, 400f, 400f)
        assertClose(start.placement, start.moved(-900f, 0f).moved(900f, 0f).placement)
        val spread = start.transformedBy(400f, 900f, 0f, 0f, 20f, 0f)
        assertClose(start.placement, spread.transformedBy(400f, 900f, 0f, 0f, 1 / 20f, 0f).placement)
        // Once they are gone, the next move begins at the edge.
        assertEquals(300f, start.moved(-900f, 0f).settled().moved(100f, 0f).placement.centerX, 0.1f)
    }

    @Test
    fun fourQuarterTurnsLeadBack() {
        val start = PlacementFrame.initial(0.5f, 1080, 2400).zoomed(3f).settled()
        val landscape = start.turnedByQuarter()
        assertEquals(90f, landscape.placement.rotationDegrees)
        assertTrue(landscape.placement.outerWidth > landscape.placement.outerHeight)
        assertTrue(landscape.placement.isInside(screen))
        assertClose(start.placement, landscape.turnedByQuarter().turnedByQuarter().turnedByQuarter().placement)
        assertEquals(90f, frame(500f, 1000f, 300f, 300f, 45f).turnedByQuarter().placement.rotationDegrees)
    }

    @Test
    fun nearlyStraightBecomesStraight() {
        val start = frame(500f, 1000f, 400f, 300f)
        assertEquals(0f, start.twisted(3f).placement.rotationDegrees)
        assertEquals(10f, start.twisted(3f).twisted(7f).placement.rotationDegrees, 0.01f)
        assertEquals(90f, start.twisted(88f).placement.rotationDegrees)
        assertEquals(-160f, start.twisted(200f).placement.rotationDegrees, 0.01f)
    }

    @Test
    fun fingersTurnTheDrawingAroundThemselves() {
        val turned = frame(500f, 1000f, 200f, 200f).transformedBy(400f, 1000f, 10f, 0f, 2f, 90f).placement
        assertClose(DrawingPlacement(410f, 1200f, 400f, 400f, 90f), turned)
    }

    @Test
    fun theCornerKeepsProportionsAndTheOppositeCorner() {
        val start = frame(700f, 700f, 400f, 200f)
        val grown = start.pulled(Grip.RESIZE, 900f, 800f, 1_000f, 850f, stretch = false).placement
        assertClose(DrawingPlacement(750f, 725f, 500f, 250f), grown)
        val most = start.pulled(Grip.RESIZE, 900f, 800f, 9_000f, 8_000f, stretch = false).placement
        assertEquals(CanvasBounds(500, 600, 1080, 890), most.bounds(screen))
    }

    @Test
    fun stretchingChangesOneSideOrBoth() {
        val start = frame(500f, 700f, 400f, 200f)
        assertClose(DrawingPlacement(550f, 700f, 500f, 200f), start.pulled(Grip.WIDTH, 700f, 700f, 800f, 790f, true).placement)
        assertClose(DrawingPlacement(500f, 750f, 400f, 300f), start.pulled(Grip.HEIGHT, 500f, 800f, 540f, 900f, true).placement)
        assertClose(DrawingPlacement(550f, 675f, 500f, 150f), start.pulled(Grip.RESIZE, 700f, 800f, 800f, 750f, true).placement)
        // Pulling follows the turned sides: the width of this one points down.
        val turned = frame(500f, 700f, 400f, 200f, 90f).pulled(Grip.WIDTH, 500f, 900f, 560f, 1_000f, true).placement
        assertClose(DrawingPlacement(500f, 750f, 500f, 200f, 90f), turned)
        // A side cannot be pulled through the opposite one.
        assertTrue(start.pulled(Grip.WIDTH, 700f, 700f, 0f, 700f, true).placement.width >= 54f)
    }

    @Test
    fun theRotateHandleFollowsTheFinger() {
        val start = frame(500f, 1000f, 400f, 400f)
        val turned = start.pulled(Grip.ROTATE, 300f, 800f, 700f, 800f, false).placement
        assertClose(DrawingPlacement(500f, 1000f, 400f, 400f, 90f), turned)
    }

    @Test
    fun handlesAreFoundWhereTheyAreDrawn() {
        val placement = DrawingPlacement(500f, 1000f, 400f, 200f, 90f)
        assertEquals(Grip.RESIZE, placement.gripAt(405f, 1195f, 40f, Grip.entries))
        assertEquals(Grip.ROTATE, placement.gripAt(600f, 800f, 40f, Grip.entries))
        assertEquals(Grip.WIDTH, placement.gripAt(500f, 1200f, 40f, Grip.entries))
        assertNull(placement.gripAt(500f, 1200f, 40f, listOf(Grip.RESIZE)))
        assertNull(placement.gripAt(500f, 1000f, 40f, Grip.entries))
    }

    @Test
    fun nothingTheFingersDoLeavesTheScreen() {
        val random = Random(7)
        fun some(range: Float) = (random.nextFloat() - 0.5f) * 2 * range
        repeat(200) {
            var frame = PlacementFrame.initial(0.2f + random.nextFloat() * 4, 1080, 2400)
            repeat(40) {
                frame = when (random.nextInt(3)) {
                    0 -> frame.transformedBy(540f + some(500f), 1200f + some(1_000f), some(400f), some(400f), 1 + some(0.6f), some(60f))
                    1 -> frame.settled().pulled(Grip.entries.random(random), 300f, 300f, 300f + some(900f), 300f + some(900f), random.nextBoolean())
                    else -> frame.turnedByQuarter()
                }
                assertTrue(frame.placement.isInside(screen), "$frame ${frame.placement}")
            }
        }
    }
}
