package com.doodleflow.engine.image

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.doodleflow.core.common.DoodleFlowException
import com.doodleflow.core.model.DrawingComplexity
import com.doodleflow.core.model.DrawingStyle
import com.doodleflow.core.model.ProcessingConfiguration
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Decodes real picture files and traces them through the whole engine. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [27, 34])
class PhotoToDrawingTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val engine = AndroidImageProcessingEngine(PhotoDecoder(context), FaceFinder())

    private fun picture(format: Bitmap.CompressFormat, draw: Canvas.() -> Unit): String {
        val bitmap = Bitmap.createBitmap(1200, 800, Bitmap.Config.ARGB_8888)
        Canvas(bitmap).apply { drawColor(Color.WHITE) }.draw()
        val file = File(context.cacheDir, "picture")
        file.outputStream().use { bitmap.compress(format, 95, it) }
        return Uri.fromFile(file).toString()
    }

    @Test
    fun tracesEveryStyleFromAPhoto() = runBlocking {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.DKGRAY }
        for (format in listOf(Bitmap.CompressFormat.JPEG, Bitmap.CompressFormat.PNG)) {
            val uri = picture(format) { drawCircle(600f, 400f, 250f, paint) }
            for (style in DrawingStyle.entries) {
                val drawing = engine.traceImage(uri, ProcessingConfiguration(style, DrawingComplexity.MEDIUM))
                assertEquals(1.5f, drawing.aspectRatio, 0.02f)
                val points = drawing.paths.flatMap { it.points }
                assertTrue(points.minOf { it.x } in 0.25f..0.33f && points.maxOf { it.x } in 0.67f..0.75f)
            }
        }
    }

    @Test
    fun explainsWhatIsWrongWithABadPicture() {
        val blank = picture(Bitmap.CompressFormat.PNG) {}
        for (uri in listOf(blank, "file:///does/not/exist.jpg", Uri.fromFile(File(context.cacheDir, "text").apply { writeText("hi") }).toString())) {
            val error = assertThrows(DoodleFlowException.ImageProcessing::class.java) {
                runBlocking { engine.traceImage(uri, ProcessingConfiguration()) }
            }
            assertTrue(error.message.isNotBlank())
        }
    }
}
