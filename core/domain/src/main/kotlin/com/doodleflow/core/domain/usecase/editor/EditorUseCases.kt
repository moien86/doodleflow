package com.doodleflow.core.domain.usecase.editor

import com.doodleflow.core.domain.pricing.TokenPricing
import com.doodleflow.core.domain.repository.DrawingRepository
import com.doodleflow.core.domain.usecase.image.ImageValidationResult
import com.doodleflow.core.domain.usecase.image.ProcessImageUseCase
import com.doodleflow.core.domain.usecase.image.ValidateImageInputUseCase
import com.doodleflow.core.model.DrawingComplexity
import com.doodleflow.core.model.DrawingConfiguration
import com.doodleflow.core.model.DrawingProgress
import com.doodleflow.core.model.DrawingStyle
import com.doodleflow.core.model.ProjectSource
import com.doodleflow.core.model.ImageInput
import com.doodleflow.core.model.ProcessedDrawing
import com.doodleflow.core.model.ProcessingConfiguration

/** Where the editor takes its source drawing from. */
sealed interface EditorSource {
    data class Image(val input: ImageInput) : EditorSource
    data class Template(val templateId: String) : EditorSource
}

/** Result of preparing a preview, including its estimated cost from [TokenPricing]. */
data class PreparedPreview(
    val drawing: ProcessedDrawing,
    val estimatedCost: Int,
    val source: ProjectSource,
    val style: DrawingStyle,
    val complexity: DrawingComplexity,
)

/** Why the editor cannot process or execute the current selection. */
enum class EditorValidationError {
    NO_SOURCE,
    SOURCE_NOT_FOUND,
    TEMPLATE_EMPTY,
    INVALID_IMAGE,
    INVALID_CONFIGURATION,
}

sealed interface EditorValidation {
    data object Valid : EditorValidation
    data class Invalid(val error: EditorValidationError, val detail: String) : EditorValidation
}

/**
 * Validates the editor's inputs before processing. Kept separate from the ViewModel so the
 * rules are testable and identical wherever they are called.
 */
class ValidateEditorInputUseCase(
    private val repository: DrawingRepository,
    private val validateImage: ValidateImageInputUseCase = ValidateImageInputUseCase(),
) {
    suspend operator fun invoke(
        source: EditorSource?,
        complexity: DrawingComplexity,
        configuration: DrawingConfiguration? = null,
    ): EditorValidation {
        if (source == null) {
            return invalid(EditorValidationError.NO_SOURCE, "Select an image or a template first")
        }
        when (source) {
            is EditorSource.Image -> when (val result = validateImage(source.input)) {
                is ImageValidationResult.Invalid ->
                    return invalid(EditorValidationError.INVALID_IMAGE, result.reason.name)
                ImageValidationResult.Valid -> Unit
            }
            is EditorSource.Template -> {
                val template = repository.getTemplate(source.templateId)
                    ?: return invalid(EditorValidationError.SOURCE_NOT_FOUND, "Template ${source.templateId} not found")
                if (repository.loadTemplateDrawing(template.id)?.paths.isNullOrEmpty()) {
                    return invalid(EditorValidationError.TEMPLATE_EMPTY, "Template ${template.id} drawing is unavailable")
                }
            }
        }
        return EditorValidation.Valid
    }

    private fun invalid(error: EditorValidationError, detail: String) = EditorValidation.Invalid(error, detail)
}

/**
 * Produces the preview the user confirms before any tokens are charged.
 * - Image source: processed through `ImageProcessingEngine` via [ProcessImageUseCase].
 * - Template source: the template's own paths are used directly, no engine call.
 * The estimated cost always comes from [TokenPricing.costFor] for the selected complexity.
 *
 * Throws [IllegalArgumentException] when the inputs are invalid; callers validate first.
 */
class PrepareEditorPreviewUseCase(
    private val repository: DrawingRepository,
    private val processImage: ProcessImageUseCase,
    private val validate: ValidateEditorInputUseCase = ValidateEditorInputUseCase(repository),
) {
    suspend operator fun invoke(
        source: EditorSource?,
        complexity: DrawingComplexity,
        processing: ProcessingConfiguration = ProcessingConfiguration(complexity = complexity),
        configuration: DrawingConfiguration? = null,
    ): PreparedPreview {
        when (val validation = validate(source, complexity, configuration)) {
            is EditorValidation.Invalid -> throw IllegalArgumentException(validation.detail)
            EditorValidation.Valid -> Unit
        }
        return when (source) {
            is EditorSource.Image -> PreparedPreview(
                drawing = processImage(source.input, processing.copy(complexity = complexity)),
                estimatedCost = TokenPricing.costFor(complexity),
                source = ProjectSource.Image(source.input.uri),
                style = processing.style,
                complexity = complexity,
            )
            is EditorSource.Template -> {
                val template = requireNotNull(repository.getTemplate(source.templateId)) {
                    "Template ${source.templateId} not found"
                }
                val drawing = requireNotNull(repository.loadTemplateDrawing(template.id)) {
                    "Template ${template.id} drawing is unavailable"
                }
                require(drawing.paths.isNotEmpty()) { "Template ${template.id} has no paths" }
                PreparedPreview(drawing, TokenPricing.costFor(complexity),
                    ProjectSource.Template(template.id), template.style, complexity)
            }
            null -> error("unreachable: validated above")
        }
    }
}

/** True when [this] is a terminal state after which the editor may settle its charge. */
fun DrawingProgress.State.isTerminal(): Boolean = when (this) {
    DrawingProgress.State.COMPLETED,
    DrawingProgress.State.STOPPED,
    DrawingProgress.State.CANCELLED,
    DrawingProgress.State.FAILED,
    -> true
    DrawingProgress.State.IDLE,
    DrawingProgress.State.RUNNING,
    DrawingProgress.State.PAUSED,
    -> false
}
