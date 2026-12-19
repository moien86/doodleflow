package com.doodleflow.core.domain.execution

import com.doodleflow.core.model.DrawingSpeed
import com.doodleflow.core.model.StrokeEasing
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Guards the canonical speed table. These numbers are architecture, not a Dev 5 preference: if a profile
 * stops being internally consistent, or a tier stops being slower than the one below it, this fails.
 */
class SpeedProfilesTest {

    private val ordered = listOf(DrawingSpeed.FAST, DrawingSpeed.NATURAL, DrawingSpeed.DETAILED)

    @Test
    fun everySpeedResolvesToAValidProfile() {
        for (speed in ordered) {
            val config = SpeedProfiles.forSpeed(speed)
            assertEquals(speed, config.speed)
            assertTrue(config.timing.strokeDurationMillis > 0, "$speed duration")
            assertTrue(
                config.timing.maxPointIntervalMillis >= config.timing.minPointIntervalMillis,
                "$speed interval band",
            )
            assertTrue(config.timing.jitterFraction in 0f..0.5f, "$speed jitter")
            assertTrue(config.pauseAfterPathMillis >= 0, "$speed path pause")
            assertTrue(config.pauseAfterColorChangeMillis >= 0, "$speed colour pause")
        }
    }

    @Test
    fun tiersStrictlySlowDown() {
        val fast = SpeedProfiles.forSpeed(DrawingSpeed.FAST)
        val natural = SpeedProfiles.forSpeed(DrawingSpeed.NATURAL)
        val detailed = SpeedProfiles.forSpeed(DrawingSpeed.DETAILED)
        assertTrue(fast.timing.strokeDurationMillis < natural.timing.strokeDurationMillis)
        assertTrue(natural.timing.strokeDurationMillis < detailed.timing.strokeDurationMillis)
        assertTrue(fast.pauseAfterPathMillis <= natural.pauseAfterPathMillis)
        assertTrue(natural.pauseAfterPathMillis <= detailed.pauseAfterPathMillis)
    }

    @Test
    fun onlyFastTradesNaturalnessForThroughput() {
        assertEquals(StrokeEasing.CONSTANT, SpeedProfiles.forSpeed(DrawingSpeed.FAST).timing.easing)
        assertEquals(StrokeEasing.EASE_IN_OUT, SpeedProfiles.forSpeed(DrawingSpeed.NATURAL).timing.easing)
        assertEquals(StrokeEasing.EASE_IN_OUT, SpeedProfiles.forSpeed(DrawingSpeed.DETAILED).timing.easing)
    }
}
