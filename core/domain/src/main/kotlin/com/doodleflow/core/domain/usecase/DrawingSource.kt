package com.doodleflow.core.domain.usecase

import com.doodleflow.core.common.DoodleFlowException
import com.doodleflow.core.domain.engine.ImageProcessingEngine
import com.doodleflow.core.domain.engine.TraceStage
import com.doodleflow.core.domain.engine.TraceStep
import com.doodleflow.core.model.DrawingComplexity
import com.doodleflow.core.model.DrawingTemplate
import com.doodleflow.core.model.ProcessedDrawing
import com.doodleflow.core.model.ProcessingConfiguration
import javax.inject.Inject

/** What the editor draws from. */
sealed interface DrawingSource {
    data class Image(val uri: String) : DrawingSource
    data class Template(val template: DrawingTemplate) : DrawingSource
}

/** Turns a [DrawingSource] into strokes. Free of charge: also used for the live preview. */
class RenderDrawingUseCase @Inject constructor(private val engine: ImageProcessingEngine) {
    suspend operator fun invoke(
        source: DrawingSource,
        configuration: ProcessingConfiguration,
        onStep: (TraceStep) -> Unit = {},
    ): ProcessedDrawing = when (source) {
        is DrawingSource.Image -> engine.traceImage(source.uri, configuration, onStep)
        is DrawingSource.Template -> {
            if (configuration.complexity > source.template.complexity) {
                throw DoodleFlowException.ImageProcessing("This template has no ${configuration.complexity} version")
            }
            onStep(TraceStep(TraceStage.DRAWING_LINES))
            engine.styleTemplate(
                template = source.template.drawing,
                configuration = configuration,
                detail = detailWeight(configuration.complexity) / detailWeight(source.template.complexity),
            )
        }
    }

    private fun detailWeight(complexity: DrawingComplexity): Float = when (complexity) {
        DrawingComplexity.SIMPLE -> 0.35f
        DrawingComplexity.MEDIUM -> 0.6f
        DrawingComplexity.DETAILED -> 0.8f
        DrawingComplexity.HIGH_DETAIL -> 1f
    }
}

/** Levels of detail on offer: photos support all, a template only up to the detail it was drawn with. */
fun DrawingSource.availableComplexities(): List<DrawingComplexity> = when (this) {
    is DrawingSource.Image -> DrawingComplexity.entries
    is DrawingSource.Template -> DrawingComplexity.entries.filter { it <= template.complexity }
}
