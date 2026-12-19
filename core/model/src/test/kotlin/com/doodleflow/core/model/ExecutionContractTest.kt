package com.doodleflow.core.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class ExecutionContractTest {

    @Test
    fun onlyFailedCarriesAFailureAndFailedRequiresOne() {
        assertEquals(
            DrawingFailure.DISPATCHER_UNAVAILABLE,
            DrawingProgress(3, 10, DrawingProgress.State.FAILED, DrawingFailure.DISPATCHER_UNAVAILABLE).failure,
        )
        assertFailsWith<IllegalArgumentException> {
            DrawingProgress(3, 10, DrawingProgress.State.FAILED)
        }
        assertFailsWith<IllegalArgumentException> {
            DrawingProgress(3, 10, DrawingProgress.State.RUNNING, DrawingFailure.INTERRUPTED)
        }
        assertNull(DrawingProgress.IDLE.failure)
    }

    @Test
    fun diagnosticTextOnlyAccompaniesAFailure() {
        assertFailsWith<IllegalArgumentException> {
            DrawingProgress(3, 10, DrawingProgress.State.STOPPED, detail = "stalled")
        }
    }

    @Test
    fun progressCountsStayInsideTheirTotal() {
        val running = DrawingProgress(3, 10, DrawingProgress.State.RUNNING)
        assertEquals(3, running.completedPaths)
        assertEquals(10, running.totalPaths)
        assertFailsWith<IllegalArgumentException> { DrawingProgress(11, 10, DrawingProgress.State.RUNNING) }
        assertFailsWith<IllegalArgumentException> { DrawingProgress(0, -1, DrawingProgress.State.IDLE) }
    }

    @Test
    fun timingBoundsAreEnforced() {
        val valid = StrokeTiming(420L, 16L, 45L, StrokeEasing.EASE_IN_OUT, 0.25f)
        assertFailsWith<IllegalArgumentException> { valid.copy(minPointIntervalMillis = 0L) }
        assertFailsWith<IllegalArgumentException> { valid.copy(maxPointIntervalMillis = 4L) }
        assertFailsWith<IllegalArgumentException> { valid.copy(jitterFraction = 0.9f) }
        assertFailsWith<IllegalArgumentException> { valid.copy(strokeDurationMillis = 0L) }
    }

    @Test
    fun gestureNeedsADispatchablePolyline() {
        assertFailsWith<IllegalArgumentException> {
            GestureStroke(listOf(ScreenPoint(1f, 1f)), 100L)
        }
        assertFailsWith<IllegalArgumentException> {
            GestureStroke(listOf(ScreenPoint(1f, 1f), ScreenPoint(2f, 2f)), 0L)
        }
    }

    @Test
    fun executionPausesCannotBeNegative() {
        val base = DrawingExecutionConfiguration(
            speed = DrawingSpeed.NATURAL,
            timing = StrokeTiming(420L, 16L, 45L, StrokeEasing.EASE_IN_OUT, 0.25f),
        )
        assertFailsWith<IllegalArgumentException> { base.copy(pauseAfterPathMillis = -1L) }
        assertFailsWith<IllegalArgumentException> { base.copy(pauseAfterColorChangeMillis = -1L) }
        assertFailsWith<IllegalArgumentException> { base.copy(pauseAfterBrushChangeMillis = -1L) }
    }

    @Test
    fun processedDrawingHasNoPricingOfItsOwn() {
        val drawing = ProcessedDrawing(
            paths = listOf(DrawingPath(listOf(DrawingPoint(0f, 0f), DrawingPoint(1f, 1f)))),
            aspectRatio = 1f,
        )
        assertEquals(1, drawing.pathCount)
        assertEquals(2, drawing.pointCount)
        assertFailsWith<IllegalArgumentException> { drawing.copy(paths = emptyList()) }
        assertFailsWith<IllegalArgumentException> { drawing.copy(aspectRatio = 0f) }
    }
}
