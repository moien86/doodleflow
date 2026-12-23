package com.doodleflow.engine.image

import android.net.Uri
import com.doodleflow.core.common.DoodleFlowException
import com.doodleflow.core.domain.engine.ImageProcessingEngine
import com.doodleflow.core.domain.engine.TraceStep
import com.doodleflow.core.model.DrawingQuality
import com.doodleflow.core.model.ProcessedDrawing
import com.doodleflow.core.model.ProcessingConfiguration
import java.io.IOException
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

internal class AndroidImageProcessingEngine @Inject constructor(
    private val decoder: PhotoDecoder,
    private val faces: FaceFinder,
) : ImageProcessingEngine {

    override suspend fun traceImage(
        imageUri: String,
        configuration: ProcessingConfiguration,
        onStep: (TraceStep) -> Unit,
    ): ProcessedDrawing {
        val image = withContext(Dispatchers.IO) {
            try {
                decoder.decode(Uri.parse(imageUri), affordableSize(configuration.workingSizePx))
            } catch (error: IOException) {
                throw unreadable(error)
            } catch (error: SecurityException) {
                // The picker's read grant ends with the process that received it.
                throw unreadable(error)
            }
        }
        return withContext(Dispatchers.Default) {
            val focus = if (configuration.quality == DrawingQuality.MAX) emptyList() else faces.find(image)
            PhotoTracer(image, configuration, focus) { step ->
                ensureActive()
                onStep(step)
            }.trace()
        }
            ?: throw DoodleFlowException.ImageProcessing("There is nothing to trace in this photo. Try one with clearer shapes.")
    }

    override suspend fun styleTemplate(
        template: ProcessedDrawing,
        configuration: ProcessingConfiguration,
        detail: Float,
    ): ProcessedDrawing = withContext(Dispatchers.Default) { TemplateStyler.style(template, configuration.style, detail) }

    /** The largest quality needs about 90 MB for its buffers, which small phones do not give an app. */
    private fun affordableSize(requested: Int): Int {
        val heapMb = Runtime.getRuntime().maxMemory() shr 20
        return if (heapMb < 256) minOf(requested, DrawingQuality.ULTRA.workingSizePx) else requested
    }

    private fun unreadable(cause: Exception) =
        DoodleFlowException.ImageProcessing("This photo could not be opened. Please choose it again.", cause)
}
