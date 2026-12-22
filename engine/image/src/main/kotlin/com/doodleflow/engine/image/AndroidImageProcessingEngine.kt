package com.doodleflow.engine.image

import android.net.Uri
import com.doodleflow.core.common.DoodleFlowException
import com.doodleflow.core.domain.engine.ImageProcessingEngine
import com.doodleflow.core.model.ProcessedDrawing
import com.doodleflow.core.model.ProcessingConfiguration
import java.io.IOException
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal class AndroidImageProcessingEngine @Inject constructor(
    private val decoder: PhotoDecoder,
) : ImageProcessingEngine {

    override suspend fun traceImage(
        imageUri: String,
        configuration: ProcessingConfiguration,
        onTracing: suspend () -> Unit,
    ): ProcessedDrawing {
        val image = withContext(Dispatchers.IO) {
            try {
                decoder.decode(Uri.parse(imageUri), configuration.workingSizePx)
            } catch (error: IOException) {
                throw unreadable(error)
            } catch (error: SecurityException) {
                // The picker's read grant ends with the process that received it.
                throw unreadable(error)
            }
        }
        onTracing()
        return withContext(Dispatchers.Default) { PhotoTracer.trace(image, configuration) }
            ?: throw DoodleFlowException.ImageProcessing("There is nothing to trace in this photo. Try one with clearer shapes.")
    }

    override suspend fun styleTemplate(
        template: ProcessedDrawing,
        configuration: ProcessingConfiguration,
        detail: Float,
    ): ProcessedDrawing = withContext(Dispatchers.Default) { TemplateStyler.style(template, configuration.style, detail) }

    private fun unreadable(cause: Exception) =
        DoodleFlowException.ImageProcessing("This photo could not be opened. Please choose it again.", cause)
}
