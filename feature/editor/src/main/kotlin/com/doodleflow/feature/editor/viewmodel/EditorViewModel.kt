package com.doodleflow.feature.editor.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.doodleflow.core.common.DoodleFlowException
import com.doodleflow.core.domain.repository.DrawingRepository
import com.doodleflow.core.domain.usecase.calibration.GetCalibrationUseCase
import com.doodleflow.core.domain.usecase.calibration.ValidateCalibrationUseCase
import com.doodleflow.core.domain.usecase.editor.EditorSource
import com.doodleflow.core.domain.usecase.editor.EditorValidation
import com.doodleflow.core.domain.usecase.editor.EditorValidationError
import com.doodleflow.core.domain.usecase.editor.PrepareEditorPreviewUseCase
import com.doodleflow.core.domain.usecase.editor.ValidateEditorInputUseCase
import com.doodleflow.core.domain.usecase.execution.ExecuteDrawingUseCase
import com.doodleflow.core.domain.usecase.execution.ExecutionOutcome
import com.doodleflow.core.domain.usecase.execution.ExecutionPreflightUseCase
import com.doodleflow.core.domain.usecase.execution.ObserveDrawingProgressUseCase
import com.doodleflow.core.domain.usecase.execution.PauseDrawingUseCase
import com.doodleflow.core.domain.usecase.execution.PreflightFailure
import com.doodleflow.core.domain.usecase.execution.PreflightResult
import com.doodleflow.core.domain.usecase.execution.ResumeDrawingUseCase
import com.doodleflow.core.domain.usecase.execution.StopDrawingUseCase
import com.doodleflow.core.domain.usecase.projects.CreateProjectUseCase
import com.doodleflow.core.domain.usecase.projects.SaveDrawingResultUseCase
import com.doodleflow.core.domain.usecase.tokens.EstimateTokenCostUseCase
import com.doodleflow.core.domain.usecase.tokens.ObserveTokenBalanceUseCase
import com.doodleflow.core.model.DrawingComplexity
import com.doodleflow.core.model.DrawingConfiguration
import com.doodleflow.core.model.DrawingProgress
import com.doodleflow.core.model.ImageInput
import com.doodleflow.core.model.OverlayCalibration
import com.doodleflow.core.model.ProcessedDrawing
import com.doodleflow.core.model.ProcessingConfiguration
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import java.util.UUID
import javax.inject.Inject
import kotlin.coroutines.cancellation.CancellationException

/**
 * Editor orchestration: select -> configure -> process -> preview -> confirm -> execute.
 *
 * Business rules live in the use cases; this class only sequences them and maps results to
 * [EditorUiState]. Tokens are charged only inside [onEvent] for [EditorEvent.ConfirmExecution],
 * which the UI must send only after the user presses the explicit confirm button. Nothing here
 * sends an Instagram message; execution is performed by the drawing engine/overlay only.
 */
@HiltViewModel
class EditorViewModel @Inject constructor(
    private val drawingRepository: DrawingRepository,
    private val createProject: CreateProjectUseCase,
    private val saveDrawingResult: SaveDrawingResultUseCase,
    private val preparePreview: PrepareEditorPreviewUseCase,
    private val validateInput: ValidateEditorInputUseCase,
    private val executeDrawing: ExecuteDrawingUseCase,
    private val preflight: ExecutionPreflightUseCase,
    private val observeProgress: ObserveDrawingProgressUseCase,
    private val pauseDrawing: PauseDrawingUseCase,
    private val resumeDrawing: ResumeDrawingUseCase,
    private val stopDrawing: StopDrawingUseCase,
    private val observeTokenBalance: ObserveTokenBalanceUseCase,
    private val estimateTokenCost: EstimateTokenCostUseCase,
    private val getCalibration: GetCalibrationUseCase,
    private val validateCalibration: ValidateCalibrationUseCase,
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        EditorUiState(estimatedCost = estimateTokenCost(DrawingComplexity.MEDIUM)),
    )
    val uiState: StateFlow<EditorUiState> = _uiState.asStateFlow()

    private val _effects = Channel<EditorEffect>(Channel.BUFFERED)
    val effects: Flow<EditorEffect> = _effects.receiveAsFlow()

    private var calibration: OverlayCalibration? = null
    private var tokenJob: Job? = null
    private var processJob: Job? = null
    private var executionJob: Job? = null
    private var progressJob: Job? = null

    /**
     * Stable operation reference for the token charge. Chosen once per confirmed preview and
     * reused for any retry of the same operation, so the idempotent consume can never charge
     * twice. Reset only when a new preview is prepared.
     */
    private var operationReferenceId: String? = null
    private var projectId: String? = null
    /** The validation issue caused by the selection/calibration, without the token check. */
    private var baseIssue: EditorValidationIssue? = null

    init {
        collectBalance()
        observeProgress().let { flow ->
            progressJob = viewModelScope.launch {
                flow.collect { progress -> onProgress(progress) }
            }
        }
        refreshPrerequisites()
    }

    private fun collectBalance() {
        tokenJob?.cancel()
        tokenJob = viewModelScope.launch {
            try {
                observeTokenBalance().collect { balance ->
                    _uiState.value = _uiState.value.copy(availableTokens = balance.available)
                    refreshTokenIssue()
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                _uiState.value = _uiState.value.copy(message = error.message ?: "Could not load token balance")
            }
        }
    }

    // ---------------------------------------------------------------- events

    fun onEvent(event: EditorEvent) {
        when (event) {
            is EditorEvent.SelectImage -> {
                _uiState.value = _uiState.value.copy(
                    selection = EditorSelection.Image(event.uri, event.widthPx, event.heightPx),
                    phase = ExecutionPhase.Idle,
                    message = null,
                )
                resetOperation()
                refreshValidation()
            }
            is EditorEvent.SelectTemplate -> {
                _uiState.value = _uiState.value.copy(
                    selection = EditorSelection.Template(event.templateId),
                    phase = ExecutionPhase.Idle,
                    message = null,
                )
                resetOperation()
                refreshValidation()
            }
            is EditorEvent.ComplexityChanged -> {
                _uiState.value = _uiState.value.copy(
                    complexity = event.complexity,
                    estimatedCost = estimateTokenCost(event.complexity),
                )
                // A complexity change invalidates the previewed drawing: the engine output
                // depends on it, so the user must process again before confirming.
                if (_uiState.value.phase is ExecutionPhase.PreviewReady) {
                    _uiState.value = _uiState.value.copy(phase = ExecutionPhase.Idle)
                    resetOperation()
                }
                refreshTokenIssue()
            }
            is EditorEvent.SpeedChanged -> {
                _uiState.value = _uiState.value.copy(speed = event.speed)
            }
            is EditorEvent.InvertChanged -> {
                _uiState.value = _uiState.value.copy(invert = event.invert, phase = ExecutionPhase.Idle)
                resetOperation()
            }
            EditorEvent.Process -> process()
            EditorEvent.ConfirmExecution -> confirmExecution()
            EditorEvent.Pause -> if (_uiState.value.canPause) launchQuietly { pauseDrawing() }
            EditorEvent.Resume -> if (_uiState.value.canResume) launchQuietly { resumeDrawing() }
            EditorEvent.Cancel -> cancelExecution()
            EditorEvent.MessageShown -> _uiState.value = _uiState.value.copy(message = null)
            EditorEvent.RetryPrerequisites -> {
                refreshPrerequisites()
                collectBalance()
            }
        }
    }

    // ---------------------------------------------------------------- prerequisites

    private fun refreshPrerequisites() {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(checkingPrerequisites = true)
            try {
                val stored = getCalibration()
                val valid = if (stored == null) false else validateCalibration()
                calibration = if (valid) stored else null
                _uiState.value = _uiState.value.copy(
                    checkingPrerequisites = false,
                    requiresPermissions = false,
                )
                refreshValidation()
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                calibration = null
                _uiState.value = _uiState.value.copy(
                    checkingPrerequisites = false,
                    requiresPermissions = false,
                    message = error.message ?: "Could not check overlay calibration",
                )
                refreshValidation()
            }
        }
    }

    private fun drawingConfiguration(): DrawingConfiguration? =
        calibration?.let { c ->
            DrawingConfiguration(
                canvas = c.canvas,
                palette = c.palette,
                brush = c.brush.copy(strokeDelayMs = _uiState.value.speed.strokeDelayMs),
            )
        }

    // ---------------------------------------------------------------- validation

    private fun refreshValidation() {
        viewModelScope.launch {
            val state = _uiState.value
            val source = state.selection.toDomain()
            baseIssue = if (source == null) {
                EditorValidationIssue.NO_SOURCE
            } else {
                when (val result = validateInput(source, state.complexity, drawingConfiguration())) {
                    is EditorValidation.Invalid -> result.error.toIssue()
                    EditorValidation.Valid ->
                        if (state.requiresPermissions) EditorValidationIssue.OVERLAY_NOT_READY else null
                }
            }
            refreshTokenIssue()
        }
    }

    private fun refreshTokenIssue() {
        val state = _uiState.value
        val cost = state.estimatedCost
        val available = state.availableTokens
        val base = baseIssue
        val issue = when {
            cost != null && available != null && available < cost -> EditorValidationIssue.INSUFFICIENT_TOKENS
            else -> base
        }
        if (state.validationIssue != issue) _uiState.value = state.copy(validationIssue = issue)
    }

    // ---------------------------------------------------------------- processing

    private fun process() {
        val state = _uiState.value
        if (!state.canProcess) return
        processJob?.cancel()
        _uiState.value = state.copy(
            phase = ExecutionPhase.Processing,
            message = null,
        )
        processJob = viewModelScope.launch {
            try {
                // Execution preflight (calibration valid + overlay ready) before any processing.
                when (val check = preflight(overlayReady = true)) {
                    is PreflightResult.NotReady -> {
                        onNotReady(check.failure, check.detail)
                        return@launch
                    }
                    PreflightResult.Ready -> Unit
                }
                val current = _uiState.value
                val preview = preparePreview(
                    source = current.selection.toDomain(),
                    complexity = current.complexity,
                    processing = ProcessingConfiguration(
                        complexity = current.complexity,
                        invert = current.invert,
                    ),
                    configuration = drawingConfiguration(),
                )
                // New preview -> new operation reference. From here until the next preview the
                // reference stays fixed, so a repeated confirm can never charge twice.
                operationReferenceId = UUID.randomUUID().toString()
                _uiState.value = _uiState.value.copy(
                    phase = ExecutionPhase.PreviewReady(preview.drawing),
                    estimatedCost = preview.estimatedCost,
                    message = null,
                )
                // The token check is part of validation, not of processing: re-apply it here.
                refreshTokenIssue()
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: DoodleFlowException.ImageProcessing) {
                _uiState.value = _uiState.value.copy(
                    phase = ExecutionPhase.Failed(error.message ?: "Image processing failed"),
                    message = error.message ?: "Image processing failed",
                )
            } catch (error: IllegalArgumentException) {
                _uiState.value = _uiState.value.copy(
                    phase = ExecutionPhase.Idle,
                    message = error.message ?: "Invalid input",
                )
            } catch (error: Exception) {
                _uiState.value = _uiState.value.copy(
                    phase = ExecutionPhase.Failed(error.message ?: "Processing failed"),
                    message = error.message ?: "Processing failed",
                )
            }
        }
    }

    // ---------------------------------------------------------------- execution

    private fun confirmExecution() {
        val state = _uiState.value
        val preview = state.phase as? ExecutionPhase.PreviewReady ?: return
        val configuration = drawingConfiguration()
        val reference = operationReferenceId
        if (configuration == null || reference == null) {
            _uiState.value = state.copy(
                validationIssue = EditorValidationIssue.CALIBRATION_REQUIRED,
                message = "Calibrate the overlay before drawing",
            )
            return
        }
        if (state.availableTokens != null && state.estimatedCost != null && state.availableTokens < state.estimatedCost) {
            _uiState.value = state.copy(
                validationIssue = EditorValidationIssue.INSUFFICIENT_TOKENS,
                message = "Not enough tokens for this drawing",
            )
            return
        }
        if (executionJob?.isActive == true) return

        val cost = state.estimatedCost ?: estimateTokenCost(state.complexity)
        _uiState.value = state.copy(phase = ExecutionPhase.Starting, message = null)

        executionJob = viewModelScope.launch {
            try {
                // Charge once (idempotent per reference), then start the engine.
                val outcome = executeDrawing(
                    drawing = preview.drawing,
                    configuration = configuration,
                    cost = cost,
                    referenceId = reference,
                    overlayReady = true,
                )
                when (outcome) {
                    ExecutionOutcome.Started -> {
                        persistResult(preview.drawing)
                        _uiState.value = _uiState.value.copy(
                            phase = ExecutionPhase.Running(
                                DrawingProgress(0, preview.drawing.paths.size, DrawingProgress.State.RUNNING),
                            ),
                        )
                    }
                    ExecutionOutcome.InsufficientTokens -> {
                        operationReferenceId = null
                        _uiState.value = _uiState.value.copy(
                            phase = ExecutionPhase.PreviewReady(preview.drawing),
                            validationIssue = EditorValidationIssue.INSUFFICIENT_TOKENS,
                            message = "Not enough tokens for this drawing",
                        )
                    }
                    is ExecutionOutcome.NotReady -> onNotReady(outcome.failure, outcome.detail, preview)
                    ExecutionOutcome.AlreadyCharged -> {
                        // The same operation was already charged in this process: start it
                        // without charging again (the use case never charges twice).
                        _uiState.value = _uiState.value.copy(
                            phase = ExecutionPhase.Running(
                                DrawingProgress(0, preview.drawing.paths.size, DrawingProgress.State.RUNNING),
                            ),
                        )
                    }
                }
            } catch (cancellation: CancellationException) {
                // The charge may or may not have happened; the reference stays fixed, so a retry
                // with the same preview cannot charge twice.
                _uiState.value = _uiState.value.copy(
                    phase = ExecutionPhase.Cancelled(null),
                    message = "Execution was cancelled",
                )
                throw cancellation
            } catch (error: DoodleFlowException.DrawingExecution) {
                // Charge already happened and the frozen contract has no refund API.
                val message = error.message ?: "Drawing could not start"
                _uiState.value = _uiState.value.copy(
                    phase = ExecutionPhase.Failed(message, null),
                    message = message,
                )
                _effects.trySend(EditorEffect.ShowMessage(message))
            } catch (error: Exception) {
                _uiState.value = _uiState.value.copy(
                    phase = ExecutionPhase.Failed(error.message ?: "Drawing could not start", null),
                    message = error.message ?: "Drawing could not start",
                )
            }
        }
    }

    private fun onProgress(progress: DrawingProgress) {
        val state = _uiState.value
        when (progress.state) {
            DrawingProgress.State.IDLE -> Unit
            DrawingProgress.State.RUNNING -> _uiState.value = state.copy(phase = ExecutionPhase.Running(progress))
            DrawingProgress.State.PAUSED -> _uiState.value = state.copy(phase = ExecutionPhase.Paused(progress))
            DrawingProgress.State.COMPLETED -> _uiState.value = state.copy(
                phase = ExecutionPhase.Completed(progress),
                message = null,
            )
            DrawingProgress.State.STOPPED -> _uiState.value = state.copy(
                phase = ExecutionPhase.Stopped(progress),
                message = "Drawing stopped",
            )
            DrawingProgress.State.FAILED -> _uiState.value = state.copy(
                phase = ExecutionPhase.Failed(progress.failureReason ?: "Drawing failed", progress),
                message = progress.failureReason ?: "Drawing failed",
            )
        }
    }

    private fun cancelExecution() {
        val state = _uiState.value
        if (!state.canCancel) return
        viewModelScope.launch {
            try {
                stopDrawing()
                val progress = state.phase.progressOrNull()
                _uiState.value = _uiState.value.copy(
                    phase = ExecutionPhase.Cancelled(progress),
                    message = "Drawing cancelled",
                )
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                _uiState.value = _uiState.value.copy(message = error.message ?: "Could not stop the drawing")
            }
        }
    }

    private fun onNotReady(failure: PreflightFailure, detail: String, restorePreview: ExecutionPhase.PreviewReady? = null) {
        val issue = when (failure) {
            PreflightFailure.NOT_CALIBRATED -> EditorValidationIssue.CALIBRATION_REQUIRED
            PreflightFailure.CALIBRATION_INVALID -> EditorValidationIssue.CALIBRATION_INVALID
            PreflightFailure.OVERLAY_NOT_READY -> EditorValidationIssue.OVERLAY_NOT_READY
        }
        _uiState.value = _uiState.value.copy(
            phase = restorePreview ?: ExecutionPhase.Idle,
            validationIssue = issue,
            requiresPermissions = true,
            message = detail,
        )
        _effects.trySend(EditorEffect.OpenCalibration)
    }

    private suspend fun persistResult(drawing: ProcessedDrawing) {
        try {
            val existing = projectId
            if (existing == null) {
                val created = createProject(
                    name = defaultProjectName(),
                    templateId = (_uiState.value.selection as? EditorSelection.Template)?.templateId,
                    drawing = drawing,
                )
                projectId = created.id
            } else {
                saveDrawingResult(
                    projectId = existing,
                    name = defaultProjectName(),
                    drawing = drawing,
                    templateId = (_uiState.value.selection as? EditorSelection.Template)?.templateId,
                )
            }
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            // Persistence failure must not undo a started drawing; surface it as a message.
            _effects.trySend(EditorEffect.ShowMessage(error.message ?: "Could not save the project"))
        }
    }

    private fun defaultProjectName(): String =
        "Drawing " + java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.US)
            .format(java.util.Date())

    private fun resetOperation() {
        operationReferenceId = null
    }

    private fun launchQuietly(block: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                block()
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                _uiState.value = _uiState.value.copy(message = error.message ?: "Action failed")
            }
        }
    }

    // ---------------------------------------------------------------- mapping

    private fun EditorSelection.toDomain(): EditorSource? = when (this) {
        EditorSelection.None -> null
        is EditorSelection.Image -> EditorSource.Image(ImageInput(uri, widthPx, heightPx))
        is EditorSelection.Template -> EditorSource.Template(templateId)
    }

    private fun EditorValidationError.toIssue(): EditorValidationIssue = when (this) {
        EditorValidationError.NO_SOURCE -> EditorValidationIssue.NO_SOURCE
        EditorValidationError.INVALID_IMAGE -> EditorValidationIssue.INVALID_IMAGE
        EditorValidationError.SOURCE_NOT_FOUND -> EditorValidationIssue.SOURCE_NOT_FOUND
        EditorValidationError.TEMPLATE_EMPTY -> EditorValidationIssue.TEMPLATE_EMPTY
        EditorValidationError.INVALID_CONFIGURATION -> EditorValidationIssue.CALIBRATION_REQUIRED
    }

    private fun ExecutionPhase.progressOrNull(): DrawingProgress? = when (this) {
        is ExecutionPhase.Running -> progress
        is ExecutionPhase.Paused -> progress
        is ExecutionPhase.Completed -> progress
        is ExecutionPhase.Stopped -> progress
        is ExecutionPhase.Failed -> progress
        is ExecutionPhase.Cancelled -> progress
        else -> null
    }
}
