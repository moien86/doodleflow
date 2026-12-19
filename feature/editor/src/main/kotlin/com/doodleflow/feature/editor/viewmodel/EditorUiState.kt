package com.doodleflow.feature.editor.viewmodel

import com.doodleflow.core.model.DrawingComplexity
import com.doodleflow.core.model.DrawingConfiguration
import com.doodleflow.core.model.DrawingProgress
import com.doodleflow.core.model.ProcessedDrawing

/** Where the editor takes its source from. Mirrors the domain [com.doodleflow.core.domain.usecase.editor.EditorSource]. */
sealed interface EditorSelection {
    data object None : EditorSelection
    data class Image(val uri: String, val widthPx: Int, val heightPx: Int) : EditorSelection
    data class Template(val templateId: String) : EditorSelection
}

enum class DrawingSpeed(val strokeDelayMs: Long) {
    SLOW(40L),
    NORMAL(16L),
    FAST(8L),
}

enum class EditorValidationIssue {
    NO_SOURCE,
    INVALID_IMAGE,
    SOURCE_NOT_FOUND,
    TEMPLATE_EMPTY,
    CALIBRATION_REQUIRED,
    CALIBRATION_INVALID,
    OVERLAY_NOT_READY,
    INSUFFICIENT_TOKENS,
}

/** The execution phase of the editor. */
sealed interface ExecutionPhase {
    data object Idle : ExecutionPhase
    data object Processing : ExecutionPhase
    data class PreviewReady(val drawing: ProcessedDrawing) : ExecutionPhase
    /** User confirmed; tokens are being charged and the engine asked to start. */
    data object Starting : ExecutionPhase
    data class Running(val progress: DrawingProgress) : ExecutionPhase
    data class Paused(val progress: DrawingProgress) : ExecutionPhase
    data class Completed(val progress: DrawingProgress) : ExecutionPhase
    data class Stopped(val progress: DrawingProgress) : ExecutionPhase
    data class Failed(val reason: String, val progress: DrawingProgress? = null) : ExecutionPhase
    data class Cancelled(val progress: DrawingProgress? = null) : ExecutionPhase
}

data class EditorUiState(
    val selection: EditorSelection = EditorSelection.None,
    val complexity: DrawingComplexity = DrawingComplexity.MEDIUM,
    val speed: DrawingSpeed = DrawingSpeed.NORMAL,
    val invert: Boolean = false,
    val phase: ExecutionPhase = ExecutionPhase.Idle,
    /** Cost of the current selection, always from TokenPricing via EstimateTokenCostUseCase. */
    val estimatedCost: Int? = null,
    val availableTokens: Int? = null,
    /** Non-null when the current selection cannot be processed or executed. */
    val validationIssue: EditorValidationIssue? = null,
    /** Non-fatal message to show (e.g. processing failed). */
    val message: String? = null,
    /** True while the calibration/overlay prerequisite is being checked. */
    val checkingPrerequisites: Boolean = false,
    /** True when the user must grant overlay/accessibility permission before execution. */
    val requiresPermissions: Boolean = false,
) {
    val canProcess: Boolean
        get() = selection != EditorSelection.None && phase !is ExecutionPhase.Processing && phase !is ExecutionPhase.Starting

    /** Confirmation is only allowed on a finished preview with enough tokens and no blocking issue. */
    val canConfirm: Boolean
        get() = phase is ExecutionPhase.PreviewReady &&
            validationIssue == null &&
            estimatedCost != null &&
            (availableTokens == null || availableTokens >= estimatedCost) &&
            !requiresPermissions

    val canCancel: Boolean
        get() = phase is ExecutionPhase.Starting || phase is ExecutionPhase.Running || phase is ExecutionPhase.Paused

    val canPause: Boolean get() = phase is ExecutionPhase.Running
    val canResume: Boolean get() = phase is ExecutionPhase.Paused
}

sealed interface EditorEvent {
    data class SelectImage(val uri: String, val widthPx: Int, val heightPx: Int) : EditorEvent
    data class SelectTemplate(val templateId: String) : EditorEvent
    data class ComplexityChanged(val complexity: DrawingComplexity) : EditorEvent
    data class SpeedChanged(val speed: DrawingSpeed) : EditorEvent
    data class InvertChanged(val invert: Boolean) : EditorEvent
    /** Step 5: request processing and show the preview. */
    data object Process : EditorEvent
    /** Step 8: the user explicitly confirmed execution; this is the only place tokens can be charged. */
    data object ConfirmExecution : EditorEvent
    data object Pause : EditorEvent
    data object Resume : EditorEvent
    data object Cancel : EditorEvent
    data object MessageShown : EditorEvent
    data object RetryPrerequisites : EditorEvent
}

sealed interface EditorEffect {
    data object RequestOverlayPermission : EditorEffect
    data object RequestAccessibility : EditorEffect
    data object OpenCalibration : EditorEffect
    data class ShowMessage(val message: String) : EditorEffect
}
