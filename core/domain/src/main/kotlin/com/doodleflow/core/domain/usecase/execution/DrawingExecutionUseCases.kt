package com.doodleflow.core.domain.usecase.execution

import com.doodleflow.core.common.DoodleFlowException
import com.doodleflow.core.domain.engine.DrawingExecutionEngine
import com.doodleflow.core.domain.engine.OverlayCalibrationManager
import com.doodleflow.core.domain.repository.CalibrationRepository
import com.doodleflow.core.domain.repository.TokenRepository
import com.doodleflow.core.domain.usecase.tokens.ConsumeTokensUseCase
import com.doodleflow.core.model.DrawingConfiguration
import com.doodleflow.core.model.DrawingProgress
import com.doodleflow.core.model.ProcessedDrawing
import kotlinx.coroutines.flow.Flow
import kotlin.coroutines.cancellation.CancellationException

/** Why a preflight check failed. */
enum class PreflightFailure { NOT_CALIBRATED, CALIBRATION_INVALID, OVERLAY_NOT_READY }

sealed interface PreflightResult {
    data object Ready : PreflightResult
    data class NotReady(val failure: PreflightFailure, val detail: String) : PreflightResult
}

/**
 * Checks everything that must hold before tokens are charged: a calibration exists, the
 * calibration is valid for the current display, and the overlay is ready to draw.
 */
class ExecutionPreflightUseCase(
    private val calibrationRepository: CalibrationRepository,
    private val calibrationManager: OverlayCalibrationManager,
) {
    suspend operator fun invoke(overlayReady: Boolean = true): PreflightResult {
        if (calibrationRepository.getCalibration() == null) {
            return PreflightResult.NotReady(PreflightFailure.NOT_CALIBRATED, "Overlay calibration is missing")
        }
        val valid = try {
            calibrationManager.validateCalibration()
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: DoodleFlowException.Calibration) {
            return PreflightResult.NotReady(
                PreflightFailure.CALIBRATION_INVALID,
                error.message ?: "Calibration is invalid",
            )
        }
        if (!valid) {
            return PreflightResult.NotReady(
                PreflightFailure.CALIBRATION_INVALID,
                "Calibration does not match the current display",
            )
        }
        if (!overlayReady) {
            return PreflightResult.NotReady(PreflightFailure.OVERLAY_NOT_READY, "Overlay is not ready")
        }
        return PreflightResult.Ready
    }
}

/** What [ExecuteDrawingUseCase] did. */
sealed interface ExecutionOutcome {
    /** Tokens were charged and the engine accepted the run. */
    data object Started : ExecutionOutcome
    /** The balance did not cover the cost; nothing was charged and the engine was not started. */
    data object InsufficientTokens : ExecutionOutcome
    /** A preflight check failed; nothing was charged and the engine was not started. */
    data class NotReady(val failure: PreflightFailure, val detail: String) : ExecutionOutcome
    /**
     * This operation reference was already charged (idempotent repeat, e.g. a double tap).
     * Nothing was charged again and the engine was not started a second time.
     */
    data object AlreadyCharged : ExecutionOutcome
}

/**
 * Owns the token lifecycle around one drawing execution.
 *
 * **Reservation policy against the current frozen contract.** `TokenRepository` only offers
 * `consumeTokens(amount, referenceId)`: it charges immediately, atomically with the balance
 * check, and is idempotent per `referenceId`. It has no reserve / commit / release API, so
 * this class does not pretend to reserve: it performs one charge, keyed by a stable
 * reference id, and never issues a second charge for the same reference.
 *
 *  1. validate input (no charge on failure),
 *  2. preflight: calibration valid, overlay ready (no charge on failure),
 *  3. charge once via [ConsumeTokensUseCase] (idempotent per [referenceId]),
 *  4. start the engine.
 *
 * Failure handling with the current contract:
 * - insufficient balance -> [ExecutionOutcome.InsufficientTokens], engine not started;
 * - `startDrawing` throws -> the charge has already happened and there is no refund API in
 *   the contract, so the charge stands and the reference stays used: a retry with the same
 *   reference is NOT charged twice (the repository returns success without charging), it
 *   simply tries to start again. Refunding a failed start requires the reserve/release
 *   contract change described in `agent-reports/agent-03-report.md`;
 * - cancellation during the charge -> the repository's idempotency decides; a retry with the
 *   same reference cannot double-charge.
 *
 * The reference id must be stable for the operation (the project id or the run id chosen
 * when the user confirmed), never a fresh random value per call.
 */
class ExecuteDrawingUseCase(
    private val consumeTokens: ConsumeTokensUseCase,
    private val engine: DrawingExecutionEngine,
    private val preflight: ExecutionPreflightUseCase,
) {
    suspend operator fun invoke(
        drawing: ProcessedDrawing,
        configuration: DrawingConfiguration,
        cost: Int,
        referenceId: String,
        overlayReady: Boolean = true,
    ): ExecutionOutcome {
        require(cost > 0) { "Token cost must be positive" }
        require(referenceId.isNotBlank()) { "Execution referenceId must not be blank" }
        if (drawing.paths.isEmpty()) {
            throw DoodleFlowException.DrawingExecution("Drawing has no paths to execute")
        }

        when (val check = preflight(overlayReady)) {
            is PreflightResult.NotReady -> return ExecutionOutcome.NotReady(check.failure, check.detail)
            PreflightResult.Ready -> Unit
        }

        val charged = consumeTokens(cost, referenceId)
        if (!charged) return ExecutionOutcome.InsufficientTokens

        try {
            engine.startDrawing(drawing, configuration)
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (expected: DoodleFlowException.DrawingExecution) {
            throw expected
        } catch (error: Exception) {
            throw DoodleFlowException.DrawingExecution(error.message ?: "Drawing could not start", error)
        }
        return ExecutionOutcome.Started
    }
}

/** Engine progress, with StateFlow semantics per contract section 3. */
class ObserveDrawingProgressUseCase(private val engine: DrawingExecutionEngine) {
    operator fun invoke(): Flow<DrawingProgress> = engine.observeProgress()
}

class PauseDrawingUseCase(private val engine: DrawingExecutionEngine) {
    suspend operator fun invoke() = engine.pauseDrawing()
}

class ResumeDrawingUseCase(private val engine: DrawingExecutionEngine) {
    suspend operator fun invoke() = engine.resumeDrawing()
}

class StopDrawingUseCase(private val engine: DrawingExecutionEngine) {
    suspend operator fun invoke() = engine.stopDrawing()
}
