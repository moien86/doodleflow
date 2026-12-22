package com.doodleflow

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import java.io.File
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Walks through the real app, with its real dependency graph, database and files. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xhdpi")
class AppJourneyTest {
    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    private fun waitFor(text: String) = rule.waitUntilAtLeastOneExists(hasText(text), timeoutMillis = 15_000)

    private fun tap(text: String) = rule.onNodeWithText(text).performClick()

    private fun tapTab(label: String) = rule.onAllNodesWithText(label).onFirst().performClick()

    /** Pictures for reviewing the design, in app/build/screens. */
    private fun capture(name: String) {
        Thread.sleep(300) // lets thumbnails load from disk
        val directory = File("build/screens").apply { mkdirs() }
        val image = rule.runOnIdle {
            val view = rule.activity.window.decorView
            Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888).also { view.draw(Canvas(it)) }
        }
        File(directory, "$name.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun aTemplateBecomesACreation() {
        rule.mainClock.autoAdvance = false
        rule.mainClock.advanceTimeBy(600)
        capture("splash")
        rule.mainClock.autoAdvance = true
        waitFor("Featured Templates")
        waitFor("250")
        rule.mainClock.advanceTimeBy(3_000)
        capture("home")

        tapTab("Explore")
        waitFor("Search templates…")
        waitFor("Heart Sketch")
        capture("explore")
        rule.onNodeWithText("Search templates…").performTextInput("cute")
        waitFor("Cute Cat")
        rule.onNodeWithText("Cute Cat").performClick()

        waitFor("Generate Drawing")
        rule.waitForIdle()
        capture("editor")
        tap("Complexity")
        capture("editor-complexity")
        tap("Generate Drawing")
        waitFor("Draw on a Canvas")
        capture("creation")
        rule.onNodeWithContentDescription("Add to favorites").performClick()
        rule.waitUntilAtLeastOneExists(hasContentDescription("Remove from favorites"), timeoutMillis = 15_000)

        tap("Draw on a Canvas")
        waitFor("Agree and open Settings")
        capture("canvas-setup")
        rule.onNodeWithContentDescription("Back").performClick()
        waitFor("Share")
        rule.onNodeWithContentDescription("Back").performClick()

        waitFor("Featured Templates")
        tapTab("My Creations")
        waitFor("Favorites")
        waitFor("Cute Cat")
        capture("creations")
        tapTab("Settings")
        waitFor("Token Balance")
        capture("settings-light")
        tap("Dark")
        capture("settings-dark")
        tapTab("Home")
        waitFor("Featured Templates")
        capture("home-dark")
        rule.onNodeWithText("Create from Image").performClick()
        waitFor("Select an Image")
        capture("import-dark")
    }
}
