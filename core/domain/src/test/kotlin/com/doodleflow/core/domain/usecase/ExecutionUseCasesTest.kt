package com.doodleflow.core.domain.usecase

import com.doodleflow.core.common.DoodleFlowException
import com.doodleflow.core.domain.usecase.execution.ExecuteDrawingUseCase
import com.doodleflow.core.domain.usecase.execution.ExecutionOutcome
import com.doodleflow.core.domain.usecase.execution.ExecutionPreflightUseCase
import com.doodleflow.core.domain.usecase.execution.PreflightFailure
import com.doodleflow.core.domain.usecase.execution.PreflightResult
import com.doodleflow.core.domain.usecase.tokens.ConsumeTokensUseCase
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
        brush = BrushConfiguration(ScreenPoint(2f, 2f)),
    )

    private fun setUp(tokens: Int = 50, calibrated: Boolean = true): Triple<FakeTokenRepository, FakeExecutionEngine, ExecuteDrawingUseCase> {
        val tokenRepo = FakeTokenRepository(tokens)
        val engine = FakeExecutionEngine()
        val store = FakeCalibrationStore(if (calibrated) sampleCalibration() else null)
        val preflight = ExecutionPreflightUseCase(store, store)
        return Triple(tokenRepo, engine, ExecuteDrawingUseCase(ConsumeTokensUseCase(tokenRepo), engine, preflight))
    }

    @Test
    fun chargesOnceAndStartsEngine() = runTest {
        val (tokens, engine, execute) = setUp()
        val outcome = execute(sampleDrawing(), configuration(), 7, "op-1")
        assertEquals(ExecutionOutcome.Started, outcome)
        assertEquals(43, tokens.balance.value.available)
        assertEquals(1, engine.started.size)
    }

    @Test
    fun insufficientBalanceDoesNotStartEngine() = runTest {
        val (tokens, engine, execute) = setUp(tokens = 2)
        val outcome = execute(sampleDrawing(), configuration(), 7, "op-1")
        assertEquals(ExecutionOutcome.InsufficientTokens, outcome)
        assertEquals(2, tokens.balance.value.available)
        assertTrue(engine.started.isEmpty())
    }

    @Test
    fun preflightFailureChargesNothing() = runTest {
        val (tokens, engine, execute) = setUp(calibrated = false)
        val outcome = execute(sampleDrawing(), configuration(), 7, "op-1")
        assertIs<ExecutionOutcome.NotReady>(outcome)
        assertEquals(PreflightFailure.NOT_CALIBRATED, outcome.failure)
        assertEquals(50, tokens.balance.value.available)
        assertTrue(engine.started.isEmpty())
    }

    @Test
    fun repeatedExecutionWithSameReferenceChargesOnlyOnce() = runTest {
        val (tokens, _, execute) = setUp()
        execute(sampleDrawing(), configuration(), 7, "op-1")
        execute(sampleDrawing(), configuration(), 7, "op-1")
        assertEquals(43, tokens.balance.value.available)
        assertEquals(1, tokens.charges.size)
    }

    @Test
    fun engineStartFailurePropagatesAsDrawingExecutionAndIsNotChargedTwiceOnRetry() = runTest {
        val (tokens, engine, execute) = setUp()
        engine.onStart = { throw DoodleFlowException.DrawingExecution("overlay not ready") }
        assertFailsWith<DoodleFlowException.DrawingExecution> {
            execute(sampleDrawing(), configuration(), 7, "op-1")
        }
        assertEquals(43, tokens.balance.value.available)
        engine.onStart = {}
        execute(sampleDrawing(), configuration(), 7, "op-1")
        // Retry with the same reference: idempotent consume, no second charge.
        assertEquals(43, tokens.balance.value.available)
    }

    @Test
    fun unexpectedEngineErrorIsWrapped() = runTest {
        val (_, engine, execute) = setUp()
        engine.onStart = { throw IllegalStateException("boom") }
        assertFailsWith<DoodleFlowException.DrawingExecution> {
            execute(sampleDrawing(), configuration(), 7, "op-1")
        }
    }

    @Test
    fun emptyDrawingIsRejectedBeforeAnyCharge() = runTest {
        val (tokens, _, execute) = setUp()
        assertFailsWith<DoodleFlowException.DrawingExecution> {
            execute(sampleDrawing(paths = 0), configuration(), 7, "op-1")
        }
        assertEquals(50, tokens.balance.value.available)
    }

    @Test
    fun overlayNotReadyIsReportedWithoutCharge() = runTest {
        val (tokens, engine, execute) = setUp()
        val outcome = execute(sampleDrawing(), configuration(), 7, "op-1", overlayReady = false)
        assertEquals(PreflightFailure.OVERLAY_NOT_READY, (outcome as ExecutionOutcome.NotReady).failure)
        assertEquals(50, tokens.balance.value.available)
        assertTrue(engine.started.isEmpty())
    }

    @Test
    fun preflightReportsMissingCalibrationAndInvalidCalibration() = runTest {
        val missing = FakeCalibrationStore(null)
        assertIs<PreflightResult.NotReady>(ExecutionPreflightUseCase(missing, missing)())
        val store = FakeCalibrationStore(sampleCalibration())
        val invalidManager = object : com.doodleflow.core.domain.engine.OverlayCalibrationManager {
            override suspend fun saveCalibration(calibration: com.doodleflow.core.model.OverlayCalibration) {}
            override suspend fun getCalibration() = store.getCalibration()
            override suspend fun validateCalibration(): Boolean = false
        }
        val result = ExecutionPreflightUseCase(store, invalidManager)()
        assertEquals(PreflightFailure.CALIBRATION_INVALID, (result as PreflightResult.NotReady).failure)
    }
}
