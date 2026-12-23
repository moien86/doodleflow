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
import android.view.ViewGroup
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import com.doodleflow.core.model.CanvasBounds
import com.doodleflow.core.model.DrawingPath
import com.doodleflow.core.model.DrawingPlacement
import com.doodleflow.core.model.DrawingPoint
import com.doodleflow.core.model.DrawingProgress.State
import com.doodleflow.core.model.ProcessedDrawing
import com.doodleflow.core.model.ScreenPoint
import com.doodleflow.feature.overlay.service.DoodleFlowAccessibilityService
import com.doodleflow.feature.overlay.session.OverlayStage
import java.io.File
import java.time.Duration
import kotlin.math.abs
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
    private val placement = DrawingPlacement.fitting(canvas, 1f)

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

    private fun capture(name: String): Bitmap {
        val view = windows.single()
        val image = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(image))
        val file = File("build/screens/$name.png").apply { parentFile?.mkdirs() }
        file.outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return image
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

    private fun place(drawing: ProcessedDrawing = this.drawing) {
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
        session.start(placement)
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

    /** Middle of the control with this text or description, in the window. */
    private fun positionOf(label: String): Pair<Float, Float> {
        // Without a real display, layout only happens when somebody draws.
        capture("overlay-placing")
        fun all(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::all)
        val root = (windows.single() as ViewGroup).getChildAt(0) as RootForTest
        val node = all(root.semanticsOwner.unmergedRootSemanticsNode).first { node ->
            node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == label } == true ||
                node.config.getOrNull(SemanticsProperties.ContentDescription)?.contains(label) == true
        }
        return node.boundsInRoot.center.let { it.x to it.y }
    }

    private var touchTime = 0L

    /** Moves fingers along straight lines, all at once. Each finger is a start and an end. */
    private fun drag(vararg fingers: Pair<Pair<Float, Float>, Pair<Float, Float>>) {
        val view = windows.single()
        fun send(action: Int, count: Int, part: Float) {
            touchTime += 16
            val properties = Array(count) { MotionEvent.PointerProperties().apply { id = it; toolType = MotionEvent.TOOL_TYPE_FINGER } }
            val positions = Array(count) { index ->
                val (from, to) = fingers[index]
                MotionEvent.PointerCoords().apply {
                    x = from.first + (to.first - from.first) * part
                    y = from.second + (to.second - from.second) * part
                    pressure = 1f
                    size = 1f
                }
            }
            view.dispatchTouchEvent(
                MotionEvent.obtain(0, touchTime, action, count, properties, positions, 0, 0, 1f, 1f, 0, 0, 0x1002, 0),
            )
            settle(16)
        }
        send(MotionEvent.ACTION_DOWN, 1, 0f)
        for (i in 1 until fingers.size) send(MotionEvent.ACTION_POINTER_DOWN or (i shl 8), i + 1, 0f)
        for (step in 1..20) send(MotionEvent.ACTION_MOVE, fingers.size, step / 20f)
        for (i in fingers.size - 1 downTo 1) send(MotionEvent.ACTION_POINTER_UP or (i shl 8), i + 1, 1f)
        send(MotionEvent.ACTION_UP, 1, 1f)
        settle()
    }

    private fun tap(label: String) = positionOf(label).let { drag(it to it) }

    /** An asymmetric figure, so that a mirrored or wrongly turned run cannot look right by accident. */
    private val flag = ProcessedDrawing(
        paths = listOf(
            DrawingPath(listOf(DrawingPoint(0f, 1f), DrawingPoint(0f, 0f), DrawingPoint(1f, 0.1f), DrawingPoint(0f, 0.5f)), colorIndex = 1),
            DrawingPath(listOf(DrawingPoint(0.3f, 0.9f), DrawingPoint(0.9f, 0.9f), DrawingPoint(0.9f, 0.6f)), colorIndex = 1),
        ),
        aspectRatio = 0.8f,
    )

    /** Starts from the button and checks that every stroke runs over ink of the [preview]. Returns its outer size. */
    private fun startAndCompareWith(preview: Bitmap): RectF {
        tap("Start")
        waitForGesture(1)
        answer(completed = true)
        answer(completed = true)
        assertEquals(State.COMPLETED, session.progress.value.state)
        val outer = RectF()
        for (gesture in gestures) {
            val path = gesture.description().getStroke(0).path
            outer.union(RectF().also { @Suppress("DEPRECATION") path.computeBounds(it, true) })
            val measure = PathMeasure(path, false)
            val at = FloatArray(2)
            for (i in 0..200) {
                measure.getPosTan(measure.length * i / 200, at, null)
                val pixel = preview.getPixel(at[0].toInt().coerceIn(0, preview.width - 1), at[1].toInt().coerceIn(0, preview.height - 1))
                val isInk = android.graphics.Color.red(pixel) - android.graphics.Color.green(pixel) > 80
                assertTrue("no ink in the preview at ${at[0]}, ${at[1]}", isInk)
            }
        }
        return outer
    }

    private fun waitForPicture() {
        repeat(10) {
            settle(100)
            Thread.sleep(30)
        }
    }

    @Test
    fun theRunFollowsWhatTheFingersMadeOfTheDrawing() {
        place(flag)
        waitForPicture()
        // Two fingers: smaller, turned by about 30 degrees and moved.
        val (x, y) = 420f to 900f
        drag((x - 200f to y) to (x - 130f + 40f to y - 75f - 60f), (x + 200f to y) to (x + 130f + 40f to y + 75f - 60f))
        tap("Stretch")
        waitForPicture()
        val (handleX, handleY) = positionOf("Resize")
        drag((handleX to handleY) to (handleX + 90f to handleY + 220f))
        waitForPicture()
        val preview = capture("overlay-transformed")
        val outer = startAndCompareWith(preview)
        assertTrue(outer.width() > 200 && outer.height() > 200)
    }

    @Test
    fun aQuarterTurnMakesPortraitLandscape() {
        place(flag)
        waitForPicture()
        tap("Turn 90°")
        waitForPicture()
        val outer = startAndCompareWith(capture("overlay-turned"))
        assertEquals(1 / 0.8f, outer.width() / outer.height(), 0.01f)
    }

    @Test
    fun theRotateHandleTurnsFreelyAndTheCornerKeepsTheProportions() {
        place(flag)
        waitForPicture()
        val (cornerX, cornerY) = positionOf("Resize")
        drag((cornerX to cornerY) to (cornerX - 150f to cornerY - 20f))
        val (rotateX, rotateY) = positionOf("Rotate")
        drag((rotateX to rotateY) to (rotateX + 250f to rotateY - 60f))
        waitForPicture()
        val preview = capture("overlay-rotated")
        startAndCompareWith(preview)
        // The first stroke begins with the left side of the drawing, its second ends with a piece of the right side.
        val sides = gestures.map { gesture ->
            val measure = PathMeasure(gesture.description().getStroke(0).path, false)
            val from = FloatArray(2).also { measure.getPosTan(0f, it, null) }
            val direction = FloatArray(2).also { measure.getPosTan(5f, null, it) }
            from to direction
        }
        // Up along the left side and right along the bottom: still at a right angle, but not upright.
        val (up, right) = sides.map { it.second }
        assertEquals(0f, up[0] * right[0] + up[1] * right[1], 0.01f)
        assertTrue(abs(up[0]) > 0.1f)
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
        session.start(placement)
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
        session.start(placement)
        waitForGesture(1)
        appInFront("com.messenger")
        settle()
        assertEquals(State.PAUSED, session.progress.value.state)
    }

    @Test
    fun capturedToolsAreTappedBeforeTheirStrokes() {
        place()
        session.captureTools(placement)
        settle()
        capture("overlay-capturing")
        session.captured(ScreenPoint(40f, 1600f))
        session.captured(ScreenPoint(120f, 1600f))
        session.start(placement)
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
