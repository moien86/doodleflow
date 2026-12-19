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
import com.doodleflow.core.domain.usecase.execution.ExecutionPreflightUseCase
import com.doodleflow.core.domain.usecase.execution.ObserveDrawingProgressUseCase
import com.doodleflow.core.domain.usecase.execution.PauseDrawingUseCase
import com.doodleflow.core.domain.usecase.execution.ResumeDrawingUseCase
import com.doodleflow.core.domain.usecase.execution.StopDrawingUseCase
import com.doodleflow.core.domain.usecase.projects.CreateProjectUseCase
import com.doodleflow.core.domain.usecase.projects.SaveDrawingResultUseCase
import com.doodleflow.core.domain.usecase.tokens.EstimateTokenCostUseCase
import com.doodleflow.core.domain.usecase.tokens.ObserveTokenBalanceUseCase
import com.doodleflow.core.model.DrawingComplexity
import com.doodleflow.core.model.ImageInput
import com.doodleflow.core.model.ProcessingConfiguration
import com.doodleflow.core.model.ProjectSource
import com.doodleflow.core.domain.usecase.projects.LoadProjectUseCase
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import javax.inject.Inject
import kotlin.coroutines.cancellation.CancellationException

/**
 * Editor orchestration: select/load -> configure -> process -> preview -> explicit save.
 * Business rules live in use cases. Execute and global-run controls fail closed until durable
 * attempt persistence and run attribution are available. No tokens move in this ViewModel.
 * Constructor dependencies are retained for compatibility with existing entry points.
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

    private var tokenJob: Job? = null
    private var processJob: Job? = null
    private var selectionJob: Job? = null
    private var validationJob: Job? = null
    private var saveJob: Job? = null
    private var sourceGeneration = 0
    /** The validation issue caused by the selection/calibration, without the token check. */
    private var baseIssue: EditorValidationIssue? = null

    init {
        collectBalance()
        // Global engine progress has no attempt attribution; never adopt or settle it here.
        refreshValidation()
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
                resetOperation()
                _uiState.value = _uiState.value.copy(
                    selection = EditorSelection.Image(event.uri, event.widthPx, event.heightPx),
                    projectId = null, projectName = null, isSaving = false,
                    phase = ExecutionPhase.Idle, message = null,
                )
                refreshValidation()
            }
            is EditorEvent.SelectTemplate -> selectTemplate(event.templateId)
            is EditorEvent.LoadProject -> loadProject(event.projectId)
            is EditorEvent.Save -> save(event.name)
            is EditorEvent.StyleChanged -> {
                resetOperation()
                _uiState.value = _uiState.value.copy(style = event.style, phase = ExecutionPhase.Idle)
                refreshValidation()
            }
            is EditorEvent.ComplexityChanged -> {
                resetOperation()
                _uiState.value = _uiState.value.copy(
                    complexity = event.complexity, phase = ExecutionPhase.Idle,
                    estimatedCost = estimateTokenCost(event.complexity),
                )
                refreshValidation()
            }
            is EditorEvent.SpeedChanged -> {
                _uiState.value = _uiState.value.copy(speed = event.speed)
            }
            is EditorEvent.InvertChanged -> {
                resetOperation()
                _uiState.value = _uiState.value.copy(invert = event.invert, phase = ExecutionPhase.Idle)
                refreshValidation()
            }
            EditorEvent.Process -> process()
            EditorEvent.ConfirmExecution -> confirmExecution()
            EditorEvent.Pause -> unavailableAction("Pause")
            EditorEvent.Resume -> unavailableAction("Resume")
            EditorEvent.Stop -> unavailableAction("Stop")
            EditorEvent.Cancel -> cancelExecution()
            EditorEvent.MessageShown -> _uiState.value = _uiState.value.copy(message = null)
            EditorEvent.RetryPrerequisites -> {
                refreshValidation()
                if (tokenJob?.isActive != true) collectBalance()
            }
        }
    }

    // ---------------------------------------------------------------- prerequisites

    // Preview/selection validation deliberately does not read calibration or permissions.

    // ---------------------------------------------------------------- validation

    private fun refreshValidation() {
        validationJob?.cancel()
        val generation = sourceGeneration
        val state = _uiState.value
        validationJob = viewModelScope.launch {
            try {
                val issue = when (state.selection) {
                    EditorSelection.None -> EditorValidationIssue.NO_SOURCE
                    is EditorSelection.ImageReference ->
                        if (state.phase is ExecutionPhase.PreviewReady) null else EditorValidationIssue.IMAGE_METADATA_REQUIRED
                    else -> when (val result = validateInput(state.selection.toDomain(), state.complexity)) {
                        is EditorValidation.Invalid -> result.error.toIssue()
                        EditorValidation.Valid -> null
                    }
                }
                currentCoroutineContext().ensureActive()
                if (generation != sourceGeneration) return@launch
                baseIssue = issue
                refreshTokenIssue()
            } catch (cancelled: CancellationException) { throw cancelled
            } catch (error: Exception) {
                if (generation != sourceGeneration) return@launch
                baseIssue = if (error is IllegalArgumentException) EditorValidationIssue.INVALID_IMAGE
                    else EditorValidationIssue.SOURCE_NOT_FOUND
                _uiState.value = _uiState.value.copy(message = error.message ?: "Could not validate selection")
                refreshTokenIssue()
            }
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
        if (state.selection is EditorSelection.ImageReference) {
            _uiState.value = state.copy(message = "Provide valid image dimensions before reprocessing",
                validationIssue = EditorValidationIssue.IMAGE_METADATA_REQUIRED)
            return
        }
        if (!state.canProcess) return
        validationJob?.cancel()
        processJob?.cancel()
        val generation = sourceGeneration
        _uiState.value = state.copy(
            phase = ExecutionPhase.Processing,
            message = null,
        )
        processJob = viewModelScope.launch {
            try {
                val current = state
                val validation = validateInput(current.selection.toDomain(), current.complexity)
                currentCoroutineContext().ensureActive()
                if (generation != sourceGeneration) return@launch
                if (validation is EditorValidation.Invalid) {
                    baseIssue = validation.error.toIssue()
                    _uiState.value = _uiState.value.copy(phase = ExecutionPhase.Idle,
                        validationIssue = baseIssue, message = validation.detail)
                    return@launch
                }
                val preview = preparePreview(
                    source = current.selection.toDomain(),
                    complexity = current.complexity,
                    processing = ProcessingConfiguration(
                        complexity = current.complexity,
                        style = current.style,
                        invert = current.invert,
                    ),
                )
                currentCoroutineContext().ensureActive()
                if (generation != sourceGeneration) return@launch
                baseIssue = null
                _uiState.value = _uiState.value.copy(
                    phase = ExecutionPhase.PreviewReady(preview.drawing),
                    estimatedCost = preview.estimatedCost,
                    style = preview.style,
                    complexity = preview.complexity,
                    message = null,
                )
                // The token check is part of validation, not of processing: re-apply it here.
                refreshTokenIssue()
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: DoodleFlowException.ImageProcessing) {
                if (generation != sourceGeneration || !currentCoroutineContext().isActive) return@launch
                _uiState.value = _uiState.value.copy(
                    phase = ExecutionPhase.Failed(error.message ?: "Image processing failed"),
                    message = error.message ?: "Image processing failed",
                )
            } catch (error: IllegalArgumentException) {
                if (generation != sourceGeneration || !currentCoroutineContext().isActive) return@launch
                baseIssue = if (state.selection is EditorSelection.Image) EditorValidationIssue.INVALID_IMAGE
                    else EditorValidationIssue.TEMPLATE_EMPTY
                _uiState.value = _uiState.value.copy(
                    phase = ExecutionPhase.Idle,
                    validationIssue = baseIssue,
                    message = error.message ?: "Invalid input",
                )
            } catch (error: Exception) {
                if (generation != sourceGeneration || !currentCoroutineContext().isActive) return@launch
                _uiState.value = _uiState.value.copy(
                    phase = ExecutionPhase.Failed(error.message ?: "Processing failed"),
                    message = error.message ?: "Processing failed",
                )
            }
        }
    }

    // ---------------------------------------------------------------- execution

    private fun confirmExecution() {
        val message = ExecuteDrawingUseCase.UNAVAILABLE_REASON
        // Preserve a valid preview. Neither token wrappers nor engine/global progress are invoked.
        _uiState.value = _uiState.value.copy(message = message)
        _effects.trySend(EditorEffect.ShowMessage(message))
    }

    private fun unavailableAction(action: String) {
        val message = "$action unavailable: no run owned by this editor"
        _uiState.value = _uiState.value.copy(message = message)
        _effects.trySend(EditorEffect.ShowMessage(message))
    }

    // Engine progress is intentionally not collected: it cannot be attributed to this editor.

    private fun cancelExecution() {
        if (_uiState.value.phase is ExecutionPhase.Processing) {
            resetOperation()
            _uiState.value = _uiState.value.copy(phase = ExecutionPhase.Idle, message = "Preview processing cancelled")
            refreshValidation()
        } else unavailableAction("Cancel")
    }

    private fun selectTemplate(templateId: String) {
        resetOperation()
        val generation = sourceGeneration
        _uiState.value = _uiState.value.copy(selection = EditorSelection.Template(templateId),
            projectId = null, projectName = null, isSaving = false, phase = ExecutionPhase.Idle, message = null)
        selectionJob = viewModelScope.launch {
            try {
                val template = requireNotNull(com.doodleflow.core.domain.usecase.templates.GetTemplateUseCase(drawingRepository)(templateId)) {
                    "Template $templateId not found"
                }
                currentCoroutineContext().ensureActive()
                if (generation != sourceGeneration) return@launch
                _uiState.value = _uiState.value.copy(style = template.style, complexity = template.complexity,
                    estimatedCost = estimateTokenCost(template.complexity))
                process()
            } catch (cancelled: CancellationException) { throw cancelled
            } catch (error: Exception) {
                if (generation != sourceGeneration || !currentCoroutineContext().isActive) return@launch
                baseIssue = EditorValidationIssue.SOURCE_NOT_FOUND
                _uiState.value = _uiState.value.copy(phase = ExecutionPhase.Idle,
                    validationIssue = baseIssue, message = error.message ?: "Could not load template")
            }
        }
    }

    private fun loadProject(projectId: String) {
        resetOperation()
        val generation = sourceGeneration
        _uiState.value = _uiState.value.copy(selection = EditorSelection.None, phase = ExecutionPhase.Idle,
            projectId = null, projectName = null, isSaving = false, message = null)
        selectionJob = viewModelScope.launch {
            try {
                val loaded = LoadProjectUseCase(drawingRepository)(projectId)
                    ?: throw IllegalArgumentException("Project $projectId not found")
                currentCoroutineContext().ensureActive()
                if (generation != sourceGeneration) return@launch
                val project = loaded.project
                val selection = when (val source = project.source) {
                    is ProjectSource.Image -> EditorSelection.ImageReference(source.imageUri)
                    is ProjectSource.Template -> EditorSelection.Template(source.templateId)
                }
                baseIssue = if (loaded.drawing == null) {
                    if (selection is EditorSelection.ImageReference) EditorValidationIssue.IMAGE_METADATA_REQUIRED
                    else EditorValidationIssue.DRAWING_UNAVAILABLE
                } else null
                _uiState.value = _uiState.value.copy(selection = selection, style = project.style,
                    complexity = project.complexity,
                    estimatedCost = estimateTokenCost(project.complexity), projectId = project.id,
                    projectName = project.name, validationIssue = baseIssue,
                    phase = loaded.drawing?.let { ExecutionPhase.PreviewReady(it) } ?: ExecutionPhase.Idle,
                    message = if (loaded.drawing == null) "Stored drawing unavailable; valid input is needed before processing" else null)
                refreshTokenIssue()
            } catch (cancelled: CancellationException) { throw cancelled
            } catch (error: Exception) {
                if (generation != sourceGeneration || !currentCoroutineContext().isActive) return@launch
                baseIssue = EditorValidationIssue.SOURCE_NOT_FOUND
                _uiState.value = _uiState.value.copy(validationIssue = baseIssue,
                    message = error.message ?: "Could not load project")
            }
        }
    }

    private fun save(name: String) {
        val state = _uiState.value
        val preview = state.phase as? ExecutionPhase.PreviewReady ?: return
        if (!state.canSave) return
        val generation = sourceGeneration
        _uiState.value = state.copy(isSaving = true)
        saveJob = viewModelScope.launch {
            try {
                val source = when (val selection = state.selection) {
                    is EditorSelection.Image -> ProjectSource.Image(selection.uri)
                    is EditorSelection.ImageReference -> ProjectSource.Image(selection.uri)
                    is EditorSelection.Template -> ProjectSource.Template(selection.templateId)
                    EditorSelection.None -> error("Select a source before saving")
                }
                val saved = if (state.projectId == null) createProject(name, source, state.style, state.complexity, preview.drawing)
                    else saveDrawingResult(state.projectId, name, preview.drawing,
                        style = state.style, complexity = state.complexity, source = source)
                currentCoroutineContext().ensureActive()
                if (generation != sourceGeneration) return@launch
                _uiState.value = _uiState.value.copy(projectId = saved.id, projectName = saved.name, isSaving = false)
                _effects.trySend(EditorEffect.ProjectSaved(saved.id))
            } catch (cancelled: CancellationException) { throw cancelled
            } catch (error: Exception) {
                if (generation != sourceGeneration || !currentCoroutineContext().isActive) return@launch
                val message = error.message ?: "Could not save project"
                _uiState.value = _uiState.value.copy(isSaving = false, message = message)
                _effects.trySend(EditorEffect.ShowMessage(message))
            }
        }
    }

    private fun resetOperation() {
        sourceGeneration++
        processJob?.cancel()
        selectionJob?.cancel()
        validationJob?.cancel()
        // An explicitly requested save may finish in storage, but cannot mutate a new selection.
        baseIssue = null
        _uiState.value = _uiState.value.copy(validationIssue = null, isSaving = false)
    }

    // ---------------------------------------------------------------- mapping

    private fun EditorSelection.toDomain(): EditorSource? = when (this) {
        EditorSelection.None -> null
        is EditorSelection.ImageReference -> null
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

}
