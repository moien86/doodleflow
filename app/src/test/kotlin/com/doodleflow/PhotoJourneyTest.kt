package com.doodleflow

import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ImageDecoder
import android.net.Uri
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.doodleflow.core.data.store.ProcessedDrawingCodec
import com.doodleflow.feature.creations.DrawingExporter
import java.io.File
import java.nio.IntBuffer
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** A real photo through the real engine at the highest quality, up to the exported file. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xhdpi")
class PhotoJourneyTest {
    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    private fun waitFor(text: String) = rule.waitUntilAtLeastOneExists(hasText(text), timeoutMillis = 60_000)

    private fun capture(name: String) {
        val directory = File("build/screens").apply { mkdirs() }
        val image = rule.runOnUiThread {
            val view = rule.activity.window.decorView
            Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888).also { view.draw(Canvas(it)) }
        }
        File(directory, "$name.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun aPhotoBecomesABlackAndWhiteDrawing() {
        val photo = File(rule.activity.cacheDir, "cat.jpg")
        photo.outputStream().use { out -> javaClass.getResourceAsStream("/cat.jpg")!!.use { it.copyTo(out) } }

        // Robolectric's native code looks up the NIO classes on first use and aborts when two threads do so at once.
        val warmUp = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
        warmUp.copyPixelsToBuffer(IntBuffer.allocate(1))
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(photo))

        waitFor("Featured Templates")
        rule.mainClock.advanceTimeBy(3_000) // the splash screen
        rule.waitForIdle()
        rule.onNodeWithText("Create from Image").performClick()
        waitFor("Select an Image")
        rule.onNodeWithText("Choose from Gallery").performClick()
        rule.waitForIdle()
        rule.runOnUiThread {
            val shadow = shadowOf(rule.activity)
            val request = shadow.nextStartedActivityForResult
            shadow.receiveResult(request.intent, Activity.RESULT_OK, Intent().setData(Uri.fromFile(photo)))
        }
        waitFor("Continue")
        rule.onNodeWithText("Continue").performClick()
        waitFor("Quality")
        rule.onNodeWithText("Quality").performClick()
        capture("photo-quality")
        rule.onNodeWithText("Ultra Max").performScrollTo().performClick()
        rule.waitUntilAtLeastOneExists(hasText("Generate Drawing") and isEnabled(), timeoutMillis = 60_000)
        capture("photo-ultra-max")
        rule.onNodeWithText("Generate Drawing").performClick()

        // Step by step, to see the drawing grow.
        rule.mainClock.autoAdvance = false
        var frame = 0
        while (rule.onAllNodes(hasText("Draw on a Canvas")).fetchSemanticsNodes().isEmpty()) {
            check(frame < 400) { "the drawing was never finished" }
            rule.mainClock.advanceTimeBy(100)
            Thread.sleep(60)
            if (frame % 6 == 0) capture("progress-%02d".format(frame / 6))
            frame++
        }
        rule.mainClock.autoAdvance = true
        rule.waitForIdle()
        capture("photo-creation")

        rule.waitUntilAtLeastOneExists(hasText("Ultra Max", substring = true))
        val saved = File(rule.activity.filesDir, "drawings").listFiles()!!.single()
        val drawing = ProcessedDrawingCodec.decode(saved.readText())
        assertTrue(drawing.isBlackAndWhite)

        val file = File(rule.activity.cacheDir, "export.png").apply { createNewFile() }
        runBlocking { DrawingExporter(rule.activity).saveTo(drawing, Uri.fromFile(file)) }
        file.copyTo(File("build/screens/export-ultra-max.png"), overwrite = true)
        val image = BitmapFactory.decodeFile(file.path)
        val pixels = IntArray(image.width * image.height)
        image.getPixels(pixels, 0, image.width, 0, 0, image.width, image.height)
        assertEquals(setOf(Color.BLACK, Color.WHITE), pixels.toSet())
    }
}
