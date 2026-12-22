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
            DrawingProgress(3, 10, DrawingProgress.State.RUNNING, DrawingFailure.DISPATCH_REJECTED)
        }
        assertNull(DrawingProgress.IDLE.failure)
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
    fun gestureNeedsADispatchablePolyline() {
        assertFailsWith<IllegalArgumentException> {
            GestureStroke(listOf(ScreenPoint(1f, 1f)), 100L)
        }
        assertFailsWith<IllegalArgumentException> {
            GestureStroke(listOf(ScreenPoint(1f, 1f), ScreenPoint(2f, 2f)), 0L)
        }
    }

    @Test
    fun executionTimingBoundsAreEnforced() {
        val valid = DrawingExecutionConfiguration(800, 80, 40, 300)
        assertFailsWith<IllegalArgumentException> { valid.copy(minStrokeMillis = 0) }
        assertFailsWith<IllegalArgumentException> { valid.copy(diagonalStrokeMillis = 10) }
        assertFailsWith<IllegalArgumentException> { valid.copy(pauseAfterStrokeMillis = -1) }
        assertFailsWith<IllegalArgumentException> { valid.copy(pauseAfterToolChangeMillis = -1) }
    }

    @Test
    fun processedDrawingNeedsStrokesAndAPositiveAspectRatio() {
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
