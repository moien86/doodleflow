package com.doodleflow.core.domain.usecase.image

import com.doodleflow.core.common.DoodleFlowException
import com.doodleflow.core.domain.engine.ImageProcessingEngine
import com.doodleflow.core.model.ImageInput
import com.doodleflow.core.model.ProcessedDrawing
import com.doodleflow.core.model.ProcessingConfiguration
import kotlin.coroutines.cancellation.CancellationException

/** Result of validating an [ImageInput] before it is sent to the engine. */
sealed interface ImageValidationResult {
    data object Valid : ImageValidationResult
    data class Invalid(val reason: Reason) : ImageValidationResult {
        enum class Reason { EMPTY_URI, UNSUPPORTED_SCHEME, NON_POSITIVE_DIMENSIONS, DIMENSIONS_TOO_LARGE }
    }
}

/**
 * Validates image input and processing configuration without touching the engine.
 * The limits below are conservative guards for the engine, not product settings.
 */
class ValidateImageInputUseCase {
    operator fun invoke(input: ImageInput): ImageValidationResult {
        if (input.uri.isBlank()) return invalid(ImageValidationResult.Invalid.Reason.EMPTY_URI)
        val scheme = input.uri.substringBefore(':', missingDelimiterValue = "").lowercase()
        if (scheme != "content" && scheme != "file") {
            return invalid(ImageValidationResult.Invalid.Reason.UNSUPPORTED_SCHEME)
        }
        if (input.widthPx <= 0 || input.heightPx <= 0) {
            return invalid(ImageValidationResult.Invalid.Reason.NON_POSITIVE_DIMENSIONS)
        }
        if (input.widthPx > MAX_DIMENSION_PX || input.heightPx > MAX_DIMENSION_PX) {
            return invalid(ImageValidationResult.Invalid.Reason.DIMENSIONS_TOO_LARGE)
        }
        return ImageValidationResult.Valid
    }

    operator fun invoke(input: ImageInput, configuration: ProcessingConfiguration): ImageValidationResult {
        val inputResult = invoke(input)
        if (inputResult !is ImageValidationResult.Valid) return inputResult
        if (configuration.targetWidth <= 0 || configuration.targetHeight <= 0 ||
            configuration.targetWidth > MAX_DIMENSION_PX || configuration.targetHeight > MAX_DIMENSION_PX
        ) {
            return invalid(ImageValidationResult.Invalid.Reason.NON_POSITIVE_DIMENSIONS)
        }
        return ImageValidationResult.Valid
    }

    private fun invalid(reason: ImageValidationResult.Invalid.Reason) = ImageValidationResult.Invalid(reason)

    companion object {
        const val MAX_DIMENSION_PX = 8192
    }
}

/**
 * Validates the input, then asks [ImageProcessingEngine] for a [ProcessedDrawing].
 *
 * Failures:
 * - invalid input/configuration -> [DoodleFlowException.ImageProcessing] (the engine is not called)
 * - engine returns a drawing with no paths -> [DoodleFlowException.ImageProcessing]
 * - engine throws [DoodleFlowException.ImageProcessing] -> propagated unchanged
 * - engine throws any other exception -> wrapped in [DoodleFlowException.ImageProcessing]
 * - [CancellationException] -> always rethrown, never wrapped (contract section 3)
 */
class ProcessImageUseCase(
    private val engine: ImageProcessingEngine,
    private val validate: ValidateImageInputUseCase = ValidateImageInputUseCase(),
) {
    suspend operator fun invoke(
        input: ImageInput,
        configuration: ProcessingConfiguration,
    ): ProcessedDrawing {
        when (val validation = validate(input, configuration)) {
            is ImageValidationResult.Invalid ->
                throw DoodleFlowException.ImageProcessing("Invalid image input: ${validation.reason}")
            ImageValidationResult.Valid -> Unit
        }
        val drawing = try {
            engine.processImage(input, configuration)
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (expected: DoodleFlowException.ImageProcessing) {
            throw expected
        } catch (error: Exception) {
            throw DoodleFlowException.ImageProcessing(
                error.message ?: "Image processing failed",
                error,
            )
        }
        if (drawing.paths.isEmpty()) {
            throw DoodleFlowException.ImageProcessing("Image processing produced no drawing paths")
        }
        return drawing
    }
}
