package com.doodleflow.feature.overlay.session

import com.doodleflow.core.domain.engine.DrawingExecutionEngine
import com.doodleflow.core.domain.repository.CalibrationRepository
import com.doodleflow.core.domain.repository.SettingsRepository
import com.doodleflow.core.model.AppSettings
import com.doodleflow.core.model.CanvasBounds
import com.doodleflow.core.model.DrawingExecutionConfiguration
import com.doodleflow.core.model.DrawingPath
import com.doodleflow.core.model.DrawingPlacement
import com.doodleflow.core.model.DrawingPoint
import com.doodleflow.core.model.DrawingProgress
import com.doodleflow.core.model.DrawingProgress.State
import com.doodleflow.core.model.InkColor
import com.doodleflow.core.model.OverlayCalibration
import com.doodleflow.core.model.ProcessedDrawing
import com.doodleflow.core.model.ScreenMetrics
import com.doodleflow.core.model.ScreenPoint
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class OverlaySessionTest {
    private val canvas = CanvasBounds(100, 500, 900, 1300)
    private val placement = DrawingPlacement.fitting(canvas, 1f)
    private val engine = FakeEngine()
    private val calibrations = FakeCalibrations()
    private var screen = ScreenMetrics(1080, 2400, 420)
    private var clock = 10_000L
    private var finished = 0

    private fun TestScope.session() = OverlaySession(
        engine, calibrations, FakeSettings, { screen }, { finished++ }, backgroundScope, { clock },
    ).also { runCurrent() }

    private fun TestScope.running(drawing: ProcessedDrawing = drawing(0 to 0)): OverlaySession = session().apply {
        onAppInFront("com.canvas")
        open(drawing)
        place()
        runCurrent()
        start(placement)
        advanceTimeBy(1_000)
        runCurrent()
        assertEquals(State.RUNNING, engine.progress.value.state)
    }

    @Test
    fun walksFromWaitingToAFinishedRun() = runTest {
        val session = session()
        session.open(drawing(0 to 0))
        assertEquals(OverlayStage.Waiting, session.stage.value)
        session.place()
        runCurrent()
        assertIs<OverlayStage.Placing>(session.stage.value)
        session.start(placement)
        runCurrent()
        assertEquals(false, assertIs<OverlayStage.Drawing>(session.stage.value).isStarted)
        assertNull(engine.calibration)
        advanceTimeBy(1_000)
        assertEquals(true, assertIs<OverlayStage.Drawing>(session.stage.value).isStarted)
        assertEquals(canvas, engine.calibration?.canvas)
        assertEquals(placement, engine.placement)
        assertEquals(engine.calibration, calibrations.saved)
        engine.finish()
        runCurrent()
        assertEquals(1, finished)
        assertIs<OverlayStage.Drawing>(session.stage.value)
        advanceTimeBy(2_100)
        assertEquals(OverlayStage.Waiting, session.stage.value)
    }

    @Test
    fun closingRightAfterFinishingStaysClosed() = runTest {
        val session = running()
        engine.finish()
        runCurrent()
        session.close()
        advanceTimeBy(3_000)
        assertEquals(OverlayStage.Closed, session.stage.value)
    }

    @Test
    fun theBubbleOpensItsMenuAndFoldsAgain() = runTest {
        val session = session()
        session.openMenu()
        assertEquals(OverlayStage.Closed, session.stage.value)
        session.open(drawing(0 to 0))
        session.openMenu()
        assertEquals(OverlayStage.Menu, session.stage.value)
        session.backToWaiting()
        assertEquals(OverlayStage.Waiting, session.stage.value)
        session.openMenu()
        session.place()
        runCurrent()
        assertIs<OverlayStage.Placing>(session.stage.value)
    }

    @Test
    fun touchingThePauseButtonDoesNotResumeTheRunItJustPaused() = runTest {
        val session = running()
        engine.pause() // what the platform does when a finger lands on the button
        runCurrent()
        clock += 100
        session.togglePause()
        assertEquals(State.PAUSED, engine.progress.value.state)
        clock += 1_000
        session.togglePause()
        assertEquals(State.RUNNING, engine.progress.value.state)
    }

    @Test
    fun pausesWhenAnotherAppComesToTheFrontUntilTheUserResumes() = runTest {
        val session = running()
        session.onAppInFront("com.canvas")
        assertEquals(State.RUNNING, engine.progress.value.state)
        session.onAppInFront("com.messenger")
        runCurrent()
        assertEquals(State.PAUSED, engine.progress.value.state)
        session.onAppInFront("com.canvas")
        clock += 1_000
        session.togglePause()
        session.onAppInFront("com.canvas")
        assertEquals(State.RUNNING, engine.progress.value.state)
    }

    @Test
    fun theNotificationShadePausesButNeverBecomesTheTarget() = runTest {
        val session = running()
        session.onAppInFront("com.android.systemui")
        assertEquals(State.PAUSED, engine.progress.value.state)
        // Closing the shade is not announced, so the user resumes with the shade as the last thing we heard of.
        clock += 1_000
        session.togglePause()
        session.onAppInFront("com.canvas")
        assertEquals(State.RUNNING, engine.progress.value.state)
    }

    @Test
    fun rotationStopsTheRunAndAsksToPlaceAgain() = runTest {
        val session = running()
        session.onScreenChanged()
        assertEquals(State.RUNNING, engine.progress.value.state)
        screen = ScreenMetrics(2400, 1080, 420)
        session.onScreenChanged()
        assertEquals(State.STOPPED, engine.progress.value.state)
        assertEquals(OverlayStage.Waiting, session.stage.value)
        session.place()
        runCurrent()
        assertNull(assertIs<OverlayStage.Placing>(session.stage.value).placement)
    }

    @Test
    fun stoppingOffersTheSamePlacementAgain() = runTest {
        val session = running()
        session.place()
        runCurrent()
        assertEquals(State.STOPPED, engine.progress.value.state)
        assertEquals(placement, assertIs<OverlayStage.Placing>(session.stage.value).placement)
    }

    @Test
    fun aTurnedDrawingComesBackAsItWasAndAnotherOneUpright() = runTest {
        val session = session()
        val turned = DrawingPlacement(540f, 1000f, 600f, 300f, 30f)
        session.open(drawing(0 to 0))
        session.place()
        runCurrent()
        session.start(turned)
        advanceTimeBy(1_000)
        assertEquals(turned, engine.placement)
        val area = assertNotNull(engine.calibration).canvas

        session.close()
        session.open(drawing(0 to 0))
        session.place()
        runCurrent()
        assertEquals(turned, assertIs<OverlayStage.Placing>(session.stage.value).placement)

        session.open(drawing(1 to 0))
        session.place()
        runCurrent()
        assertEquals(DrawingPlacement.fitting(area, 1f), assertIs<OverlayStage.Placing>(session.stage.value).placement)
    }

    @Test
    fun closingBeforeTheFirstStrokeStartsNothing() = runTest {
        val session = session()
        session.open(drawing(0 to 0))
        session.place()
        runCurrent()
        session.start(placement)
        session.close()
        advanceTimeBy(1_000)
        assertNull(engine.calibration)
        assertEquals(OverlayStage.Closed, session.stage.value)
    }

    @Test
    fun aCanvasWithoutRoomForControlsIsRefused() = runTest {
        val session = session()
        session.open(drawing(0 to 0))
        session.place()
        runCurrent()
        session.start(DrawingPlacement(540f, 1200f, 1080f, 2400f))
        assertNotNull(assertIs<OverlayStage.Placing>(session.stage.value).message)
    }

    @Test
    fun capturesOnlyTheToolsTheDrawingNeeds() = runTest {
        val session = session()
        session.open(drawing(0 to 0, 2 to 1, 3 to 0))
        session.place()
        runCurrent()
        session.captureTools(placement)
        val capturing = assertIs<OverlayStage.Capturing>(session.stage.value)
        assertEquals(
            listOf(
                ToolTarget.Swatch(InkColor.BLACK),
                ToolTarget.Swatch(InkColor.PURPLE),
                ToolTarget.Swatch(InkColor.ORANGE),
                ToolTarget.ThinBrush,
                ToolTarget.ThickBrush,
            ),
            capturing.remaining,
        )
        val black = ScreenPoint(10f, 2000f)
        val orange = ScreenPoint(90f, 2000f)
        session.captured(black)
        session.captured(null)
        session.captured(orange)
        session.captured(ScreenPoint(5f, 900f))
        session.captured(ScreenPoint(5f, 600f))
        val placing = assertIs<OverlayStage.Placing>(session.stage.value)
        assertEquals(placement, placing.placement)
        assertEquals(black, placing.palette.locationFor(InkColor.BLACK.ordinal))
        assertEquals(black, placing.palette.locationFor(InkColor.PURPLE.ordinal))
        assertEquals(orange, placing.palette.locationFor(InkColor.ORANGE.ordinal))
        assertEquals(ScreenPoint(5f, 900f), placing.brush?.pointFor(0))
    }

    @Test
    fun aPlainDrawingNeedsNoTools() = runTest {
        val session = session()
        session.open(drawing(0 to 1, 0 to 1))
        session.place()
        runCurrent()
        session.captureTools(placement)
        assertIs<OverlayStage.Placing>(session.stage.value)
    }
}

/** One stroke per pair of colour and brush size. */
internal fun drawing(vararg strokes: Pair<Int, Int>) = ProcessedDrawing(
    strokes.map { (color, brush) -> DrawingPath(listOf(DrawingPoint(0f, 0f), DrawingPoint(1f, 1f)), color, brush) },
    aspectRatio = 1f,
)

private class FakeEngine : DrawingExecutionEngine {
    override val progress = MutableStateFlow(DrawingProgress.IDLE)
    var calibration: OverlayCalibration? = null
    var placement: DrawingPlacement? = null

    override fun start(
        drawing: ProcessedDrawing,
        placement: DrawingPlacement,
        calibration: OverlayCalibration,
        execution: DrawingExecutionConfiguration,
    ) {
        this.placement = placement
        this.calibration = calibration
        progress.value = DrawingProgress(0, drawing.pathCount, State.RUNNING)
    }

    override fun pause() = move(State.RUNNING, State.PAUSED)
    override fun resume() = move(State.PAUSED, State.RUNNING)
    override fun stop() {
        if (progress.value.isActive) progress.value = progress.value.copy(state = State.STOPPED)
    }

    fun finish() {
        progress.value = progress.value.let { it.copy(completedPaths = it.totalPaths, state = State.COMPLETED) }
    }

    private fun move(from: State, to: State) {
        if (progress.value.state == from) progress.value = progress.value.copy(state = to)
    }
}

private class FakeCalibrations : CalibrationRepository {
    var saved: OverlayCalibration? = null
    override fun observeCalibration() = MutableStateFlow(saved)
    override suspend fun getCalibration() = saved
    override suspend fun saveCalibration(calibration: OverlayCalibration) { saved = calibration }
    override suspend fun clearCalibration() { saved = null }
}

private object FakeSettings : SettingsRepository {
    override val settings = MutableStateFlow(AppSettings())
    override fun update(transform: (AppSettings) -> AppSettings) { settings.value = transform(settings.value) }
}
