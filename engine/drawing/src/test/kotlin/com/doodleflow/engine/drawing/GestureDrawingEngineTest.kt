package com.doodleflow.engine.drawing

import com.doodleflow.core.common.DoodleFlowException
import com.doodleflow.core.domain.access.DispatchOutcome
import com.doodleflow.core.domain.access.GestureDispatcher
import com.doodleflow.core.model.BrushConfiguration
import com.doodleflow.core.model.BrushTrack
import com.doodleflow.core.model.CanvasBounds
import com.doodleflow.core.model.ColorPaletteConfiguration
import com.doodleflow.core.model.DrawingExecutionConfiguration
import com.doodleflow.core.model.DrawingFailure
import com.doodleflow.core.model.DrawingPath
import com.doodleflow.core.model.DrawingPlacement
import com.doodleflow.core.model.DrawingPoint
import com.doodleflow.core.model.DrawingProgress.State
import com.doodleflow.core.model.GestureStroke
import com.doodleflow.core.model.OverlayCalibration
import com.doodleflow.core.model.ProcessedDrawing
import com.doodleflow.core.model.ScreenMetrics
import com.doodleflow.core.model.ScreenPoint
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertThrows
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class GestureDrawingEngineTest {
    private val screen = ScreenMetrics(1000, 2000, 400)
    private val calibration = OverlayCalibration(screen, CanvasBounds(100, 200, 900, 1000), calibratedAtMillis = 1)
    private val execution = DrawingExecutionConfiguration(1_000, 50, 10, 100)

    private class FakeDispatcher : GestureDispatcher {
        override val isConnected = MutableStateFlow(true)
        val sent = mutableListOf<GestureStroke>()
        val outcomes = ArrayDeque<DispatchOutcome>()
        override suspend fun dispatch(stroke: GestureStroke): DispatchOutcome {
            sent += stroke
            delay(stroke.durationMillis)
            return outcomes.removeFirstOrNull() ?: DispatchOutcome.COMPLETED
        }
    }

    private val dispatcher = FakeDispatcher()

    private fun TestScope.engine(display: ScreenMetrics = screen) = GestureDrawingEngine(dispatcher, { display }, this)

    /** Upright inside the canvas of [calibration]. */
    private fun GestureDrawingEngine.run(
        drawing: ProcessedDrawing,
        calibration: OverlayCalibration,
        execution: DrawingExecutionConfiguration,
        placement: DrawingPlacement = DrawingPlacement.fitting(calibration.canvas, drawing.aspectRatio),
    ) = start(drawing, placement, calibration, execution)

    private fun line(y: Float, color: Int = 0, brush: Int = 0) =
        DrawingPath(listOf(DrawingPoint(0f, y), DrawingPoint(1f, y)), color, brush)

    private fun drawing(vararg paths: DrawingPath, aspectRatio: Float = 1f) = ProcessedDrawing(paths.toList(), aspectRatio)

    @Test
    fun `draws every stroke and completes`() = runTest {
        val engine = engine()
        engine.run(drawing(line(0f), line(1f)), calibration, execution)
        advanceUntilIdle()
        assertThat(engine.progress.value.state).isEqualTo(State.COMPLETED)
        assertThat(engine.progress.value.completedPaths).isEqualTo(2)
        assertThat(dispatcher.sent.map { it.points }).containsExactly(
            listOf(ScreenPoint(100f, 200f), ScreenPoint(900f, 200f)),
            listOf(ScreenPoint(100f, 1000f), ScreenPoint(900f, 1000f)),
        ).inOrder()
    }

    @Test
    fun `a wide drawing is centred without distortion`() = runTest {
        engine().run(drawing(line(0f), line(1f), aspectRatio = 2f), calibration, execution)
        advanceUntilIdle()
        assertThat(dispatcher.sent.map { it.points.first().yPx }).containsExactly(400f, 800f).inOrder()
    }

    @Test
    fun `a turned and stretched drawing is dispatched exactly there`() = runTest {
        val placement = DrawingPlacement(500f, 900f, 600f, 200f, 90f)
        engine().run(drawing(line(0f), line(1f)), calibration, execution, placement)
        advanceUntilIdle()
        val expected = listOf(600f to 600f, 600f to 1200f, 400f to 600f, 400f to 1200f)
        dispatcher.sent.flatMap { it.points }.zip(expected).forEach { (point, target) ->
            assertThat(point.xPx).isWithin(0.01f).of(target.first)
            assertThat(point.yPx).isWithin(0.01f).of(target.second)
        }
        assertThat(dispatcher.sent).hasSize(2)
    }

    @Test
    fun `a placement beyond the screen is refused`() = runTest {
        val engine = engine()
        assertThrows(DoodleFlowException.DrawingExecution::class.java) {
            engine.run(drawing(line(0f)), calibration, execution, DrawingPlacement(100f, 900f, 600f, 200f))
        }
    }

    @Test
    fun `touching the screen pauses, and resuming redraws the interrupted stroke`() = runTest {
        val engine = engine()
        dispatcher.outcomes += DispatchOutcome.CANCELLED
        engine.run(drawing(line(0f), line(1f)), calibration, execution)
        advanceUntilIdle()
        assertThat(engine.progress.value.state).isEqualTo(State.PAUSED)
        assertThat(engine.progress.value.completedPaths).isEqualTo(0)

        engine.resume()
        advanceUntilIdle()
        assertThat(engine.progress.value.state).isEqualTo(State.COMPLETED)
        assertThat(dispatcher.sent).hasSize(3)
        assertThat(dispatcher.sent[0]).isEqualTo(dispatcher.sent[1])
    }

    @Test
    fun `stop ends after the stroke in flight, also while paused`() = runTest {
        val engine = engine()
        engine.run(drawing(line(0f), line(0.5f), line(1f)), calibration, execution)
        advanceTimeBy(100)
        engine.stop()
        advanceUntilIdle()
        assertThat(engine.progress.value.state).isEqualTo(State.STOPPED)
        assertThat(dispatcher.sent).hasSize(1)

        engine.run(drawing(line(0f), line(1f)), calibration, execution)
        advanceTimeBy(100)
        engine.pause()
        advanceUntilIdle()
        engine.stop()
        advanceUntilIdle()
        assertThat(engine.progress.value.state).isEqualTo(State.STOPPED)
        assertThat(dispatcher.sent).hasSize(2)
    }

    @Test
    fun `restarting right after stop never runs two drawings at once`() = runTest {
        val engine = engine()
        engine.run(drawing(line(0f), line(0.5f), line(1f)), calibration, execution)
        advanceTimeBy(100)
        engine.stop()
        engine.run(drawing(line(0.2f), line(0.8f)), calibration, execution)
        advanceUntilIdle()
        assertThat(engine.progress.value.state).isEqualTo(State.COMPLETED)
        assertThat(dispatcher.sent.map { it.points.first().yPx }).containsExactly(200f, 360f, 840f).inOrder()
    }

    @Test
    fun `the stroke of a stopped run does not count for the next one`() = runTest {
        val engine = engine()
        engine.run(drawing(line(0f), line(0.5f), line(1f)), calibration, execution)
        advanceTimeBy(100)
        engine.stop()
        engine.run(drawing(line(0.2f), line(0.8f)), calibration, execution)
        // Longer than what was left of the old stroke, shorter than the first new one.
        val stroke = dispatcher.sent.first().durationMillis
        advanceTimeBy(stroke - 20)
        assertThat(engine.progress.value.state).isEqualTo(State.RUNNING)
        assertThat(engine.progress.value.completedPaths).isEqualTo(0)
        advanceUntilIdle()
        assertThat(engine.progress.value.completedPaths).isEqualTo(2)
    }

    @Test
    fun `losing the service fails the run`() = runTest {
        val engine = engine()
        engine.run(drawing(line(0f), line(1f)), calibration, execution)
        advanceTimeBy(100)
        dispatcher.isConnected.value = false
        advanceUntilIdle()
        assertThat(engine.progress.value.failure).isEqualTo(DrawingFailure.DISPATCHER_UNAVAILABLE)
    }

    @Test
    fun `a refused gesture fails the run`() = runTest {
        val engine = engine()
        dispatcher.outcomes += DispatchOutcome.NOT_DISPATCHED
        engine.run(drawing(line(0f)), calibration, execution)
        advanceUntilIdle()
        assertThat(engine.progress.value.failure).isEqualTo(DrawingFailure.DISPATCH_REJECTED)
    }

    @Test
    fun `each colour and brush is selected once`() = runTest {
        val black = ScreenPoint(50f, 1900f)
        val pink = ScreenPoint(150f, 1900f)
        val brush = BrushConfiguration(BrushTrack(ScreenPoint(20f, 1500f), ScreenPoint(20f, 1200f)))
        engine().run(drawing(line(0f, 0), line(0.3f, 1), line(0.6f, 0), line(0.9f, 1)),
            calibration.copy(palette = ColorPaletteConfiguration(listOf(black, pink)), brush = brush),
            execution,
        )
        advanceUntilIdle()
        val taps = dispatcher.sent.filter { it.points.toSet().size == 1 }.map { it.points.first() }
        assertThat(taps).containsExactly(black, ScreenPoint(20f, 1500f), pink).inOrder()
        assertThat(dispatcher.sent).hasSize(3 + 4)
    }

    @Test
    fun `refuses to start twice, disconnected or on a changed screen`() = runTest {
        val engine = engine()
        engine.run(drawing(line(0f)), calibration, execution)
        assertThrows(DoodleFlowException.DrawingExecution::class.java) { engine.run(drawing(line(0f)), calibration, execution) }
        advanceUntilIdle()
        assertThrows(DoodleFlowException.DrawingExecution::class.java) {
            engine(display = ScreenMetrics(2000, 1000, 400)).run(drawing(line(0f)), calibration, execution)
        }
        dispatcher.isConnected.value = false
        assertThrows(DoodleFlowException.DrawingExecution::class.java) { engine.run(drawing(line(0f)), calibration, execution) }
    }
}
