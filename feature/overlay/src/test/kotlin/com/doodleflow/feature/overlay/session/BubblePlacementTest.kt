package com.doodleflow.feature.overlay.session

import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.Test

class BubblePlacementTest {
    @Test
    fun snapsToTheNearerEdgeAndStaysReachable() {
        assertEquals(BubblePlacement(onRight = false, heightFraction = 0.25f), BubblePlacement.droppedAt(300f, 500f, 1000, 2000))
        assertEquals(true, BubblePlacement.droppedAt(700f, 500f, 1000, 2000).onRight)
        for (y in listOf(-50f, 0f, 2000f, 2100f)) {
            val (_, top) = BubblePlacement.droppedAt(0f, y, 1000, 2000).restingCorner(1000, 2000, 150)
            assertTrue(top in 0..1850)
        }
    }

    @Test
    fun theWholeFanFitsWhereverTheBubbleRests() {
        for ((width, height) in listOf(1080 to 2400, 2400 to 1080)) for (onRight in listOf(true, false)) for (at in listOf(0.08f, 0.5f, 0.92f)) {
            val (x, y) = BubblePlacement(onRight, at).menuCentre(width, height, 143, 286)
            for ((dx, dy) in BubblePlacement.fan(3, 286f, onRight)) {
                assertTrue(x + dx in 66f..width - 66f, "x at $at")
                assertTrue(y + dy in 66f..height - 66f, "y at $at")
            }
        }
    }
}
