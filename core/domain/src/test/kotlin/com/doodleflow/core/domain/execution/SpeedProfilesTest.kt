package com.doodleflow.core.domain.execution

import com.doodleflow.core.model.DrawingSpeed
import kotlin.test.Test
import kotlin.test.assertTrue

class SpeedProfilesTest {
    @Test
    fun tiersStrictlySlowDown() {
        val tiers = listOf(DrawingSpeed.FAST, DrawingSpeed.NATURAL, DrawingSpeed.DETAILED).map(SpeedProfiles::forSpeed)
        tiers.zipWithNext { faster, slower ->
            assertTrue(faster.diagonalStrokeMillis < slower.diagonalStrokeMillis)
            assertTrue(faster.pauseAfterStrokeMillis < slower.pauseAfterStrokeMillis)
        }
    }
}
