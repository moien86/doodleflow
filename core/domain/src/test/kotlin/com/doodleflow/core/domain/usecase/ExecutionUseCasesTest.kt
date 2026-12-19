package com.doodleflow.core.domain.usecase

import com.doodleflow.core.common.DoodleFlowException
import com.doodleflow.core.domain.usecase.execution.ExecuteDrawingUseCase
import com.doodleflow.core.domain.usecase.execution.ExecutionOutcome
import com.doodleflow.core.domain.usecase.execution.ExecutionPreflightUseCase
import com.doodleflow.core.domain.usecase.execution.PreflightFailure
import com.doodleflow.core.domain.usecase.execution.PreflightResult
import com.doodleflow.core.domain.usecase.tokens.ReserveTokensUseCase
import com.doodleflow.core.domain.usecase.execution.*
import com.doodleflow.core.domain.usecase.editor.isTerminal
import com.doodleflow.core.domain.access.AccessibilityStatus
import com.doodleflow.core.model.*
import kotlinx.coroutines.flow.first
import kotlin.test.assertFalse
import com.doodleflow.core.model.BrushConfiguration
import com.doodleflow.core.model.CanvasBounds
import com.doodleflow.core.model.CanvasConfiguration
import com.doodleflow.core.model.ColorPaletteConfiguration
import com.doodleflow.core.model.DrawingConfiguration
import com.doodleflow.core.model.ScreenPoint
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertTrue

class ExecutionUseCasesTest {
    private fun configuration() = DrawingConfiguration(
        canvas = CanvasConfiguration(CanvasBounds(0, 0, 100, 100)),
        palette = ColorPaletteConfiguration(listOf(ScreenPoint(1f, 1f))),
        brush = BrushConfiguration(BrushTrack(ScreenPoint(2f, 2f), ScreenPoint(3f, 2f)), 0, 3),
    )

    private fun setUp(tokens: Int = 50, calibrated: Boolean = true): Triple<FakeTokenRepository, FakeExecutionEngine, ExecuteDrawingUseCase> {
        val tokenRepo = FakeTokenRepository(tokens)
        val engine = FakeExecutionEngine()
        val store = FakeCalibrationStore(if (calibrated) sampleCalibration() else null)
        val preflight = ExecutionPreflightUseCase(store, store)
        return Triple(tokenRepo, engine, ExecuteDrawingUseCase(ReserveTokensUseCase(tokenRepo), engine, preflight))
    }

    @Test
    fun executionFailsClosedWithoutTokenMovementOrEngineStart() = runTest {
        val (tokens, engine, execute) = setUp()
        val outcome = execute(sampleDrawing(), configuration(), 7, "op-1")
        assertIs<ExecutionOutcome.Unavailable>(outcome)
        assertEquals(50, tokens.balance.value.available)
        assertTrue(tokens.reserveCalls.isEmpty())
        assertTrue(engine.started.isEmpty())
    }

    @Test
    fun insufficientBalanceDoesNotStartEngine() = runTest {
        val (tokens, engine, execute) = setUp(tokens = 2)
        val outcome = execute(sampleDrawing(), configuration(), 7, "op-1")
        assertIs<ExecutionOutcome.Unavailable>(outcome)
        assertEquals(2, tokens.balance.value.available)
        assertTrue(engine.started.isEmpty())
    }

    @Test
    fun preflightFailureChargesNothing() = runTest {
        val (tokens, engine, execute) = setUp(calibrated = false)
        val outcome = execute(sampleDrawing(), configuration(), 7, "op-1")
        assertIs<ExecutionOutcome.Unavailable>(outcome)
        assertTrue(tokens.reserveCalls.isEmpty())
        assertEquals(50, tokens.balance.value.available)
        assertTrue(engine.started.isEmpty())
    }

    @Test
    fun repeatedExecutionNeverReservesOrStartsWhileGated() = runTest {
        val (tokens, _, execute) = setUp()
        execute(sampleDrawing(), configuration(), 7, "op-1")
        execute(sampleDrawing(), configuration(), 7, "op-1")
        assertEquals(50, tokens.balance.value.available)
        assertTrue(tokens.reserveCalls.isEmpty())
    }

    @Test
    fun ambiguousActiveRunIsNeverStartedOrReleasedOnRetry() = runTest {
        val (tokens, engine, execute) = setUp()
        val hold = assertIs<ReservationOutcome.Reserved>(ReserveTokensUseCase(tokens)(7, "p#a")).reservation
        engine.progress.value = DrawingProgress(0, 1, DrawingProgress.State.RUNNING)
        engine.onStart = { error("duplicate start") }
        repeat(2) { assertIs<ExecutionOutcome.Unavailable>(execute(sampleDrawing(), configuration(), 7, "p#a")) }
        assertEquals(hold, tokens.getReservation(hold.id))
        assertEquals(TokenBalance(43, 7), tokens.balance.value)
        assertTrue(engine.started.isEmpty())
    }

    @Test
    fun unavailableExecutionDoesNotProbeEngineOrSweepReservations() = runTest {
        val (tokens, engine, execute) = setUp()
        engine.onStart = { error("boom") }
        assertIs<ExecutionOutcome.Unavailable>(execute(sampleDrawing(), configuration(), 7, "op-1"))
        assertEquals(0, tokens.broadSweeps); assertEquals(0, tokens.staleSweeps)
    }

    @Test
    fun emptyDrawingIsRejectedBeforeAnyCharge() = runTest {
        val (tokens, _, execute) = setUp()
        assertFailsWith<IllegalArgumentException> { sampleDrawing(paths = 0) }
        val store = FakeCalibrationStore(sampleCalibration())
        val result = ExecutionPreflightUseCase(store, store)(drawing = null, cost = 7)
        assertEquals(PreflightFailure.DRAWING_NOT_READY, (result as PreflightResult.NotReady).failure)
        assertEquals(50, tokens.balance.value.available)
    }

    @Test
    fun overlayNotReadyIsReportedWithoutCharge() = runTest {
        val (tokens, engine, execute) = setUp()
        val outcome = execute(sampleDrawing(), configuration(), 7, "op-1", overlayReady = false)
        assertIs<ExecutionOutcome.Unavailable>(outcome)
        val store = FakeCalibrationStore(sampleCalibration())
        val check = ExecutionPreflightUseCase(store, store, FakeGestureDispatcher(), tokens)(sampleDrawing(), 7, overlayReady = false)
        assertEquals(PreflightFailure.OVERLAY_NOT_READY, (check as PreflightResult.NotReady).failure)
        assertEquals(50, tokens.balance.value.available)
        assertTrue(engine.started.isEmpty())
    }

    @Test
    fun preflightReportsMissingCalibrationAndInvalidCalibration() = runTest {
        val missing = FakeCalibrationStore(null)
        val absent = ExecutionPreflightUseCase(missing, missing)(sampleDrawing(), 7)
        assertEquals(PreflightFailure.NOT_CALIBRATED, (absent as PreflightResult.NotReady).failure)
        val store = FakeCalibrationStore(sampleCalibration()).apply { valid = false }
        val result = ExecutionPreflightUseCase(store, store)(sampleDrawing(), 7)
        assertEquals(PreflightFailure.CALIBRATION_INVALID, (result as PreflightResult.NotReady).failure)
    }

    @Test fun preflightChecksLiveDispatcherAffordabilityAndReportsOverlayContractGate() = runTest {
        val store = FakeCalibrationStore(sampleCalibration())
        val dispatcher = FakeGestureDispatcher(AccessibilityStatus.ENABLED_NOT_CONNECTED)
        val tokens = FakeTokenRepository(2)
        val preflight = ExecutionPreflightUseCase(store, store, dispatcher, tokens)
        assertEquals(PreflightFailure.DISPATCHER_UNAVAILABLE, (preflight(sampleDrawing(), 7) as PreflightResult.NotReady).failure)
        dispatcher.status = AccessibilityStatus.CONNECTED
        assertEquals(PreflightFailure.INSUFFICIENT_TOKENS, (preflight(sampleDrawing(), 7) as PreflightResult.NotReady).failure)
        tokens.balance.value = TokenBalance(50)
        assertEquals(PreflightFailure.OVERLAY_READINESS_UNAVAILABLE,
            (preflight(sampleDrawing(), 7, overlayReady = true) as PreflightResult.NotReady).failure)
        assertTrue(tokens.reserveCalls.isEmpty())
    }

    @Test fun progressAndStopCancelUseCanonicalDistinctContracts() = runTest {
        val engine = FakeExecutionEngine()
        assertEquals(DrawingProgress.IDLE, ObserveDrawingProgressUseCase(engine)().first())
        PauseDrawingUseCase(engine)(); ResumeDrawingUseCase(engine)(); StopDrawingUseCase(engine)(); CancelDrawingUseCase(engine)()
        assertEquals(1, engine.stops); assertEquals(1, engine.cancels)
        assertTrue(DrawingProgress.State.CANCELLED.isTerminal()); assertTrue(DrawingProgress.State.STOPPED.isTerminal())
        assertFalse(DrawingProgress.State.PAUSED.isTerminal())
    }
}
