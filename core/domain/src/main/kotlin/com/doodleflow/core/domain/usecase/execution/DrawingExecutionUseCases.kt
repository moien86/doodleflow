package com.doodleflow.core.domain.usecase.execution

import com.doodleflow.core.common.DoodleFlowException
import com.doodleflow.core.domain.engine.DrawingExecutionEngine
import com.doodleflow.core.domain.engine.OverlayCalibrationManager
import com.doodleflow.core.domain.repository.CalibrationRepository
import com.doodleflow.core.domain.repository.TokenRepository
import com.doodleflow.core.domain.usecase.tokens.ReserveTokensUseCase
import com.doodleflow.core.domain.access.GestureDispatcher
import com.doodleflow.core.domain.access.AccessibilityStatus
import com.doodleflow.core.model.TokenBalance
import com.doodleflow.core.model.DrawingProject
import com.doodleflow.core.domain.pricing.TokenPricing
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import com.doodleflow.core.model.DrawingConfiguration
import com.doodleflow.core.model.DrawingProgress
import com.doodleflow.core.model.ProcessedDrawing
import kotlinx.coroutines.flow.Flow
import kotlin.coroutines.cancellation.CancellationException

/** Why a preflight check failed. */
enum class PreflightFailure {
    DRAWING_NOT_READY, NOT_CALIBRATED, CALIBRATION_INVALID, DISPATCHER_UNAVAILABLE,
    OVERLAY_NOT_READY, OVERLAY_READINESS_UNAVAILABLE, INSUFFICIENT_TOKENS,
}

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
    private val dispatcher: GestureDispatcher? = null,
    private val tokenRepository: TokenRepository? = null,
) {
    /** Legacy readiness entry point remains fail-closed without a processed drawing. */
    suspend operator fun invoke(overlayReady: Boolean = true): PreflightResult =
        PreflightResult.NotReady(PreflightFailure.DRAWING_NOT_READY, "A processed drawing is required")

    suspend operator fun invoke(
        drawing: ProcessedDrawing?,
        cost: Int,
        balance: TokenBalance? = null,
        overlayReady: Boolean? = null,
    ): PreflightResult {
        currentCoroutineContext().ensureActive()
        require(cost > 0) { "Token cost must be positive" }
        if (drawing == null || drawing.paths.isEmpty()) {
            return PreflightResult.NotReady(PreflightFailure.DRAWING_NOT_READY, "A processed drawing is required")
        }
        val calibration = calibrationRepository.getCalibration()
        if (calibration == null) {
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
        if (!valid || !calibration.liesWithinScreen()) {
            return PreflightResult.NotReady(
                PreflightFailure.CALIBRATION_INVALID,
                "Calibration does not match the current display",
            )
        }
        if (dispatcher?.currentStatus() != AccessibilityStatus.CONNECTED) {
            return PreflightResult.NotReady(PreflightFailure.DISPATCHER_UNAVAILABLE, "Accessibility service is not connected")
        }
        val available = tokenRepository?.getBalance() ?: balance
        if (available == null || available.available < cost) {
            return PreflightResult.NotReady(PreflightFailure.INSUFFICIENT_TOKENS, "Token balance does not cover this drawing")
        }
        if (overlayReady == false) {
            return PreflightResult.NotReady(PreflightFailure.OVERLAY_NOT_READY, "Overlay is not ready")
        }
        // A caller-supplied Boolean is not the existing domain abstraction required for execution.
        // No frozen domain contract exposes live overlay readiness. Never report Ready on that basis.
        return PreflightResult.NotReady(PreflightFailure.OVERLAY_READINESS_UNAVAILABLE,
            "Live overlay readiness has no domain contract")
    }
}

/** What [ExecuteDrawingUseCase] did. */
sealed interface ExecutionOutcome {
    /** Legacy result retained for source compatibility; never emitted while execution is gated. */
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
    /** Safety contracts are incomplete. No engine operation or token movement occurred. */
    data class Unavailable(val detail: String) : ExecutionOutcome
}

/**
 * Deliberately unavailable until durable pre-reservation attempt persistence, run-attributed
 * engine progress/start ownership, live overlay readiness and genuine :app startup recovery
 * are finalized. PENDING replay is not proof of an unstarted run. Never reserve, release,
 * settle global progress or start an ambiguously owned run. Legacy entry points fail closed.
 */
class ExecuteDrawingUseCase(
    private val reserveTokens: ReserveTokensUseCase,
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
        currentCoroutineContext().ensureActive()
        require(cost > 0) { "Token cost must be positive" }
        require(referenceId.isNotBlank()) { "Execution referenceId must not be blank" }
        return ExecutionOutcome.Unavailable(UNAVAILABLE_REASON)
    }

    /** Canonical project-priced entry point; also unavailable, including on PENDING replay. */
    suspend operator fun invoke(
        project: DrawingProject,
        drawing: ProcessedDrawing,
        configuration: DrawingConfiguration,
        referenceId: String,
    ): ExecutionOutcome = invoke(drawing, configuration, TokenPricing.costFor(project.complexity), referenceId)

    companion object {
        const val UNAVAILABLE_REASON = "Execution disabled: durable attempt persistence, run ownership and live readiness are unresolved"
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

/** Immediate abort, distinct from graceful Stop. Only a proven run owner may invoke this. */
class CancelDrawingUseCase(private val engine: DrawingExecutionEngine) {
    suspend operator fun invoke() = engine.cancelDrawing()
}
