package com.doodleflow

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.PathMeasure
import android.graphics.RectF
import android.os.Looper
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import com.doodleflow.core.model.CanvasBounds
import com.doodleflow.core.model.DrawingPath
import com.doodleflow.core.model.DrawingPoint
import com.doodleflow.core.model.DrawingProgress.State
import com.doodleflow.core.model.ProcessedDrawing
import com.doodleflow.core.model.ScreenPoint
import com.doodleflow.feature.overlay.service.DoodleFlowAccessibilityService
import com.doodleflow.feature.overlay.session.OverlayStage
import java.io.File
import java.time.Duration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowWindowManagerImpl
import org.robolectric.shadow.api.Shadow

/** Drives the real accessibility service from placement to the last stroke. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xhdpi")
class CanvasRunTest {
    private val controller = Robolectric.buildService(DoodleFlowAccessibilityService::class.java)
    private val service get() = controller.get()
    private val session get() = service.session
    private val gestures get() = shadowOf(service as AccessibilityService).gesturesDispatched
    private val canvas = CanvasBounds(100, 500, 700, 1100)

    private val drawing = ProcessedDrawing(
        paths = listOf(
            DrawingPath(listOf(DrawingPoint(0f, 0f), DrawingPoint(1f, 1f)), colorIndex = 0),
            DrawingPath(listOf(DrawingPoint(1f, 0f), DrawingPoint(0f, 1f)), colorIndex = 1),
        ),
        aspectRatio = 1f,
    )

    @Before
    fun connect() {
        controller.create()
        DoodleFlowAccessibilityService::class.java.getDeclaredMethod("onServiceConnected")
            .apply { isAccessible = true }.invoke(service)
        settle()
    }

    private fun settle(millis: Long = 1_000) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(millis))

    /** The database works on its own threads, in real time. */
    private fun waitUntil(what: String, condition: () -> Boolean) {
        repeat(500) {
            settle(20)
            if (condition()) return
            Thread.sleep(10)
        }
        throw AssertionError("Timed out waiting for: $what")
    }

    private fun waitForGesture(count: Int) = waitUntil("gesture $count") { gestures.size == count }

    private val windows: List<View>
        get() = Shadow.extract<ShadowWindowManagerImpl>(service.getSystemService(Context.WINDOW_SERVICE)).views

    private fun capture(name: String) {
        val view = windows.single()
        val image = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(image))
        val file = File("build/screens/$name.png").apply { parentFile?.mkdirs() }
        file.outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun appInFront(packageName: String) {
        @Suppress("DEPRECATION")
        val event = AccessibilityEvent.obtain(AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED)
        event.packageName = packageName
        event.className = "Activity"
        service.onAccessibilityEvent(event)
    }

    /** Answers the newest gesture the way the platform does. */
    private fun answer(completed: Boolean) {
        val gesture = gestures.last()
        if (completed) gesture.callback().onCompleted(gesture.description()) else gesture.callback().onCancelled(gesture.description())
        settle()
    }

    private fun place() {
        appInFront("com.canvas")
        session.open(drawing)
        settle()
        capture("overlay-bubble")
        windows.single().performClick()
        settle()
        assertEquals(OverlayStage.Menu, session.stage.value)
        capture("overlay-menu")
        session.place()
        waitUntil("placement") { session.stage.value is OverlayStage.Placing }
        settle()
    }

    @Test
    fun drawsEveryStrokeInsideTheCanvas() {
        place()
        capture("overlay-placing")
        session.start(canvas)
        waitForGesture(1)
        settle()
        capture("overlay-drawing")
        answer(completed = true)
        assertEquals(2, gestures.size)
        answer(completed = true)
        assertEquals(State.COMPLETED, session.progress.value.state)

        val area = RectF(canvas.left - 1f, canvas.top - 1f, canvas.right + 1f, canvas.bottom + 1f)
        for (gesture in gestures) {
            val path = gesture.description().getStroke(0).path
            assertTrue(PathMeasure(path, false).length > 800)
            assertTrue(area.contains(RectF().also { @Suppress("DEPRECATION") path.computeBounds(it, true) }))
        }
        session.close()
        settle()
        assertTrue(windows.isEmpty())
    }

    @Test
    fun theBubbleFollowsTheFingerAndSnapsToTheOtherEdge() {
        appInFront("com.canvas")
        session.open(drawing)
        settle()
        val bubble = windows.single()
        fun position() = (bubble.layoutParams as WindowManager.LayoutParams).let { it.x to it.y }
        val (startX, startY) = position()
        fun touch(action: Int, x: Float, y: Float) = bubble.dispatchTouchEvent(MotionEvent.obtain(0, 0, action, x, y, 0))
        // Robolectric keeps the view at the origin, so view and raw positions are the same here.
        touch(MotionEvent.ACTION_DOWN, 20f, 20f)
        touch(MotionEvent.ACTION_MOVE, 20f - 300f, 20f + 200f)
        assertEquals(startX - 300 to startY + 200, position())
        touch(MotionEvent.ACTION_MOVE, 20f - startX, 20f + 200f)
        touch(MotionEvent.ACTION_UP, 20f - startX, 20f + 200f)
        assertEquals(startY + 200f, position().second.toFloat(), 2f)
        assertTrue(position().first < 0) // tucked behind the left edge
        assertEquals(OverlayStage.Waiting, session.stage.value) // a drag is not a tap
        session.close()
        settle()
    }

    @Test
    fun aTouchPausesAndTheInterruptedStrokeIsRepeated() {
        place()
        session.start(canvas)
        waitForGesture(1)
        answer(completed = false)
        assertEquals(State.PAUSED, session.progress.value.state)
        assertEquals(1, gestures.size)
        Thread.sleep(650) // the guard against the touch that caused the pause uses the wall clock
        session.togglePause()
        settle()
        assertEquals(2, gestures.size)
        assertEquals(0, session.progress.value.completedPaths)
    }

    @Test
    fun switchingToAnotherAppPauses() {
        place()
        session.start(canvas)
        waitForGesture(1)
        appInFront("com.messenger")
        settle()
        assertEquals(State.PAUSED, session.progress.value.state)
    }

    @Test
    fun capturedToolsAreTappedBeforeTheirStrokes() {
        place()
        session.captureTools(canvas)
        settle()
        capture("overlay-capturing")
        session.captured(ScreenPoint(40f, 1600f))
        session.captured(ScreenPoint(120f, 1600f))
        session.start(canvas)
        waitForGesture(1)
        val taps = mutableListOf<Boolean>()
        repeat(4) {
            taps += gestures.last().description().getStroke(0).duration == 60L
            answer(completed = true)
        }
        assertEquals(listOf(true, false, true, false), taps)
        assertEquals(State.COMPLETED, session.progress.value.state)
    }

    @Test
    fun switchingTheServiceOffRemovesTheOverlay() {
        place()
        service.onUnbind(null)
        settle()
        assertEquals(OverlayStage.Closed, session.stage.value)
        assertTrue(windows.isEmpty())
        assertFalse(service.dispatcher.isConnected.value)
    }
}
