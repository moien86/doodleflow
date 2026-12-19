package com.doodleflow.feature.editor.viewmodel

import com.doodleflow.core.domain.engine.DrawingExecutionEngine
import com.doodleflow.core.domain.engine.ImageProcessingEngine
import com.doodleflow.core.domain.engine.OverlayCalibrationManager
import com.doodleflow.core.domain.repository.CalibrationRepository
import com.doodleflow.core.domain.repository.DrawingRepository
import com.doodleflow.core.domain.repository.TokenRepository
import com.doodleflow.core.domain.usecase.calibration.GetCalibrationUseCase
import com.doodleflow.core.domain.usecase.calibration.ValidateCalibrationUseCase
import com.doodleflow.core.domain.usecase.editor.PrepareEditorPreviewUseCase
import com.doodleflow.core.domain.usecase.editor.ValidateEditorInputUseCase
import com.doodleflow.core.domain.usecase.execution.ExecuteDrawingUseCase
import com.doodleflow.core.domain.usecase.execution.ExecutionPreflightUseCase
import com.doodleflow.core.domain.usecase.execution.ObserveDrawingProgressUseCase
import com.doodleflow.core.domain.usecase.execution.PauseDrawingUseCase
import com.doodleflow.core.domain.usecase.execution.ResumeDrawingUseCase
import com.doodleflow.core.domain.usecase.execution.StopDrawingUseCase
import com.doodleflow.core.domain.usecase.image.ProcessImageUseCase
import com.doodleflow.core.domain.usecase.projects.CreateProjectUseCase
import com.doodleflow.core.domain.usecase.projects.SaveDrawingResultUseCase
import com.doodleflow.core.domain.usecase.tokens.ReserveTokensUseCase
import com.doodleflow.core.model.*
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.first
import kotlin.test.assertFalse
import com.doodleflow.core.domain.usecase.tokens.EstimateTokenCostUseCase
import com.doodleflow.core.domain.usecase.tokens.ObserveTokenBalanceUseCase
import com.doodleflow.core.model.BrushConfiguration
import com.doodleflow.core.model.CanvasBounds
import com.doodleflow.core.model.CanvasConfiguration
import com.doodleflow.core.model.ColorPaletteConfiguration
import com.doodleflow.core.model.DrawingCategory
import com.doodleflow.core.model.DrawingComplexity
import com.doodleflow.core.model.DrawingConfiguration
import com.doodleflow.core.model.DrawingPoint
import com.doodleflow.core.model.DrawingPath
import com.doodleflow.core.model.DrawingProgress
import com.doodleflow.core.model.DrawingProject
import com.doodleflow.core.model.DrawingTemplate
import com.doodleflow.core.model.ImageInput
import com.doodleflow.core.model.OverlayCalibration
import com.doodleflow.core.model.ProcessedDrawing
import com.doodleflow.core.model.ProcessingConfiguration
import com.doodleflow.core.model.ScreenMetrics
import com.doodleflow.core.model.ScreenPoint
import com.doodleflow.core.model.TokenBalance
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class EditorViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    @BeforeTest fun setUp() = Dispatchers.setMain(dispatcher)
    @AfterTest fun tearDown() = Dispatchers.resetMain()

    private class Repo : DrawingRepository {
        val templates = MutableStateFlow<List<DrawingTemplate>>(emptyList())
        val projects = MutableStateFlow<List<DrawingProject>>(emptyList())
        override fun observeTemplates(category: DrawingCategory?): Flow<List<DrawingTemplate>> = templates
        var lookup: (suspend (String) -> DrawingTemplate?)? = null
        override suspend fun getTemplate(templateId: String): DrawingTemplate? =
            lookup?.invoke(templateId) ?: templates.value.find { it.id == templateId }
        override suspend fun saveProject(project: DrawingProject) {
            projects.value = projects.value.filterNot { it.id == project.id } + project
        }
        override fun observeProjects(): Flow<List<DrawingProject>> = projects
        val drawings = mutableMapOf<String, ProcessedDrawing>()
        val templateDrawings = mutableMapOf<String, ProcessedDrawing>()
        override suspend fun getProject(projectId: String) = projects.value.find { it.id == projectId }
        override suspend fun deleteProject(projectId: String) {}
        override suspend fun loadDrawing(projectId: String) = drawings[projectId]
        override suspend fun saveDrawing(projectId: String, drawing: ProcessedDrawing) { drawings[projectId] = drawing }
        override suspend fun loadTemplateDrawing(templateId: String) = templateDrawings[templateId]
    }

    private class Tokens(initial: Int) : TokenRepository {
        val balance = MutableStateFlow(TokenBalance(initial))
        val reserveCalls = mutableListOf<Pair<Int, String>>()
        override fun observeBalance(): Flow<TokenBalance> = balance
        override suspend fun getBalance() = balance.value
        override suspend fun reserveTokens(amount: Int, referenceId: String, ttlMillis: Long): ReservationOutcome {
            reserveCalls += amount to referenceId; error("No reservation while execution gated")
        }
        override suspend fun commitReservation(reservationId: String): Boolean = error("No settlement")
        override suspend fun releaseReservation(reservationId: String): Boolean = error("No settlement")
        override suspend fun releasePendingReservations(): Int = error("No startup sweep")
        override suspend fun expireStaleReservations(nowMillis: Long): Int = error("No sweep")
        override suspend fun findReservationByReference(referenceId: String): TokenReservation? = null
        override suspend fun getReservation(reservationId: String): TokenReservation? = null
        override suspend fun getPendingReservations(): List<TokenReservation> = emptyList()
        override suspend fun grantInitialBalance(): Boolean = error("No grant in VM")
        override fun observeTransactions(limit: Int): Flow<List<TokenTransaction>> = MutableStateFlow(emptyList())
    }

    private class Calibration(val valid: Boolean = true) : CalibrationRepository, OverlayCalibrationManager {
        val value = OverlayCalibration(
            screen = ScreenMetrics(1080, 1920, 420),
            canvas = CanvasConfiguration(CanvasBounds(0, 0, 1080, 1080)),
            palette = ColorPaletteConfiguration(listOf(ScreenPoint(1f, 1f))),
            brush = BrushConfiguration(BrushTrack(ScreenPoint(2f, 2f), ScreenPoint(3f, 2f)), 0, 3),
            calibratedAtMillis = 1L,
        )
        override suspend fun saveCalibration(calibration: OverlayCalibration) {}
        override suspend fun getCalibration(): OverlayCalibration? = value
        override suspend fun validateCalibration(): Boolean = valid
        override suspend fun clearCalibration() {}
        override fun observeCalibration(): Flow<OverlayCalibration?> = MutableStateFlow(value)
        override suspend fun getValidCalibration() = if (valid) value else null
    }

    private class ImageEngine : ImageProcessingEngine {
        var fail: Exception? = null
        var calls = 0
        var handler: (suspend (ImageInput) -> ProcessedDrawing)? = null
        override suspend fun processImage(input: ImageInput, configuration: ProcessingConfiguration): ProcessedDrawing {
            calls++
            handler?.let { return it(input) }
            fail?.let { throw it }
            return ProcessedDrawing(
                paths = listOf(DrawingPath(listOf(DrawingPoint(0.1f, 0.1f), DrawingPoint(0.9f, 0.9f)))),
                aspectRatio = 1f,
            )
        }
    }

    private class ExecutionEngine : DrawingExecutionEngine {
        val progress = MutableStateFlow(DrawingProgress(0, 0, DrawingProgress.State.IDLE))
        var starts = 0
        override suspend fun startDrawing(drawing: ProcessedDrawing, configuration: DrawingConfiguration, execution: DrawingExecutionConfiguration) { starts++ }
        override suspend fun pauseDrawing() {}
        override suspend fun resumeDrawing() {}
        override suspend fun stopDrawing() { error("Must not control global run") }
        override suspend fun cancelDrawing() { error("Must not control global run") }
        override fun observeProgress(): Flow<DrawingProgress> = progress
    }

    private class Fixture(initialTokens: Int = 50, validCalibration: Boolean = true) {
        val repo = Repo()
        val tokens = Tokens(initialTokens)
        val calibration = Calibration(validCalibration)
        val imageEngine = ImageEngine()
        val executionEngine = ExecutionEngine()
        val viewModel = EditorViewModel(
            drawingRepository = repo,
            createProject = CreateProjectUseCase(repo),
            saveDrawingResult = SaveDrawingResultUseCase(repo),
            preparePreview = PrepareEditorPreviewUseCase(repo, ProcessImageUseCase(imageEngine)),
            validateInput = ValidateEditorInputUseCase(repo),
            executeDrawing = ExecuteDrawingUseCase(
                ReserveTokensUseCase(tokens),
                executionEngine,
                ExecutionPreflightUseCase(calibration, calibration),
            ),
            preflight = ExecutionPreflightUseCase(calibration, calibration),
            observeProgress = ObserveDrawingProgressUseCase(executionEngine),
            pauseDrawing = PauseDrawingUseCase(executionEngine),
            resumeDrawing = ResumeDrawingUseCase(executionEngine),
            stopDrawing = StopDrawingUseCase(executionEngine),
            observeTokenBalance = ObserveTokenBalanceUseCase(tokens),
            estimateTokenCost = EstimateTokenCostUseCase(),
            getCalibration = GetCalibrationUseCase(calibration),
            validateCalibration = ValidateCalibrationUseCase(calibration, calibration),
        )
    }

    @Test
    fun startsWithNoSourceAndMediumCost() = runTest(dispatcher) {
        val f = Fixture()
        dispatcher.scheduler.advanceUntilIdle()
        val state = f.viewModel.uiState.value
        assertEquals(EditorSelection.None, state.selection)
        assertEquals(7, state.estimatedCost)
        assertEquals(EditorValidationIssue.NO_SOURCE, state.validationIssue)
        assertEquals(false, state.canConfirm)
    }

    @Test
    fun selectingImageAndProcessingShowsPreviewWithEstimatedCost() = runTest(dispatcher) {
        val f = Fixture()
        dispatcher.scheduler.advanceUntilIdle()
        f.viewModel.onEvent(EditorEvent.SelectImage("content://img/1", 100, 100))
        dispatcher.scheduler.advanceUntilIdle()
        f.viewModel.onEvent(EditorEvent.ComplexityChanged(DrawingComplexity.DETAILED))
        dispatcher.scheduler.advanceUntilIdle()
        assertEquals(15, f.viewModel.uiState.value.estimatedCost)

        f.viewModel.onEvent(EditorEvent.Process)
        dispatcher.scheduler.advanceUntilIdle()
        val state = f.viewModel.uiState.value
        assertIs<ExecutionPhase.PreviewReady>(state.phase)
        assertEquals(15, state.estimatedCost)
        assertEquals(DrawingComplexity.DETAILED, state.complexity)
        assertEquals(null, state.validationIssue)
        assertEquals(false, state.requiresPermissions)
        assertFalse(state.canConfirm)
        assertTrue(state.canSave)
        // Processing alone never charges.
        assertTrue(f.tokens.reserveCalls.isEmpty())
    }

    @Test
    fun confirmFailsClosedWithZeroTokenMovementAndKeepsPreview() = runTest(dispatcher) {
        val f = Fixture()
        dispatcher.scheduler.advanceUntilIdle()
        f.viewModel.onEvent(EditorEvent.SelectImage("content://img/1", 100, 100))
        f.viewModel.onEvent(EditorEvent.ComplexityChanged(DrawingComplexity.SIMPLE))
        dispatcher.scheduler.advanceUntilIdle()
        f.viewModel.onEvent(EditorEvent.Process)
        dispatcher.scheduler.advanceUntilIdle()
        f.viewModel.onEvent(EditorEvent.ConfirmExecution)
        dispatcher.scheduler.advanceUntilIdle()
        // A repeated confirm (double tap) must not charge again or start again.
        f.viewModel.onEvent(EditorEvent.ConfirmExecution)
        dispatcher.scheduler.advanceUntilIdle()
        assertTrue(f.tokens.reserveCalls.isEmpty())
        assertEquals(50, f.tokens.balance.value.available)
        assertEquals(0, f.executionEngine.starts)
        assertTrue(f.repo.projects.value.isEmpty())
        assertIs<ExecutionPhase.PreviewReady>(f.viewModel.uiState.value.phase)
        assertIs<EditorEffect.ShowMessage>(f.viewModel.effects.first())
    }

    @Test
    fun insufficientBalanceBlocksConfirmation() = runTest(dispatcher) {
        val f = Fixture(initialTokens = 2)
        dispatcher.scheduler.advanceUntilIdle()
        f.viewModel.onEvent(EditorEvent.SelectImage("content://img/1", 100, 100))
        f.viewModel.onEvent(EditorEvent.ComplexityChanged(DrawingComplexity.MEDIUM))
        dispatcher.scheduler.advanceUntilIdle()
        f.viewModel.onEvent(EditorEvent.Process)
        dispatcher.scheduler.advanceUntilIdle()
        val state = f.viewModel.uiState.value
        assertEquals(EditorValidationIssue.INSUFFICIENT_TOKENS, state.validationIssue)
        assertEquals(false, state.canConfirm)
        f.viewModel.onEvent(EditorEvent.ConfirmExecution)
        dispatcher.scheduler.advanceUntilIdle()
        assertTrue(f.tokens.reserveCalls.isEmpty())
        assertEquals(0, f.executionEngine.starts)
    }

    @Test
    fun invalidImageInputIsReportedWithoutCallingEngine() = runTest(dispatcher) {
        val f = Fixture()
        dispatcher.scheduler.advanceUntilIdle()
        f.viewModel.onEvent(EditorEvent.SelectImage("", 0, 0))
        dispatcher.scheduler.advanceUntilIdle()
        assertEquals(EditorValidationIssue.INVALID_IMAGE, f.viewModel.uiState.value.validationIssue)
        f.viewModel.onEvent(EditorEvent.Process)
        dispatcher.scheduler.advanceUntilIdle()
        assertEquals(0, f.imageEngine.calls)
        assertEquals(ExecutionPhase.Idle, f.viewModel.uiState.value.phase)
    }

    @Test
    fun processingFailureIsShownAsFailedPhase() = runTest(dispatcher) {
        val f = Fixture()
        dispatcher.scheduler.advanceUntilIdle()
        f.imageEngine.fail = com.doodleflow.core.common.DoodleFlowException.ImageProcessing("no paths found")
        f.viewModel.onEvent(EditorEvent.SelectImage("content://img/1", 100, 100))
        dispatcher.scheduler.advanceUntilIdle()
        f.viewModel.onEvent(EditorEvent.Process)
        dispatcher.scheduler.advanceUntilIdle()
        val phase = f.viewModel.uiState.value.phase
        assertIs<ExecutionPhase.Failed>(phase)
        assertEquals("no paths found", phase.reason)
        assertTrue(f.tokens.reserveCalls.isEmpty())
    }

    @Test
    fun previewWorksBeforeCalibrationAndPermissions() = runTest(dispatcher) {
        val f = Fixture(validCalibration = false)
        dispatcher.scheduler.advanceUntilIdle()
        f.viewModel.onEvent(EditorEvent.SelectImage("content://img/1", 100, 100))
        dispatcher.scheduler.advanceUntilIdle()
        f.viewModel.onEvent(EditorEvent.Process)
        dispatcher.scheduler.advanceUntilIdle()
        val state = f.viewModel.uiState.value
        assertIs<ExecutionPhase.PreviewReady>(state.phase)
        assertEquals(null, state.validationIssue)
        assertEquals(1, f.imageEngine.calls)
        assertTrue(f.tokens.reserveCalls.isEmpty())
    }

    @Test
    fun templateSelectionUsesStoredRatioStyleAndExplicitSaveWithoutExecution() = runTest(dispatcher) {
        val f = Fixture()
        f.repo.templates.value = listOf(
            DrawingTemplate(
                "t1", "Cat", DrawingCategory.CUTE_DOODLES, DrawingStyle.SKETCH, DrawingComplexity.SIMPLE, "file:///thumb/t1",
            ),
        )
        dispatcher.scheduler.advanceUntilIdle()
        f.repo.templateDrawings["t1"] = ProcessedDrawing(listOf(DrawingPath(listOf(DrawingPoint(0f, 0f), DrawingPoint(1f, 1f)))), 2.5f)
        f.viewModel.onEvent(EditorEvent.SelectTemplate("t1"))
        dispatcher.scheduler.advanceUntilIdle()
        f.viewModel.onEvent(EditorEvent.ComplexityChanged(DrawingComplexity.HIGH_DETAIL))
        dispatcher.scheduler.advanceUntilIdle()
        f.viewModel.onEvent(EditorEvent.Process)
        dispatcher.scheduler.advanceUntilIdle()
        assertEquals(25, f.viewModel.uiState.value.estimatedCost)
        f.viewModel.onEvent(EditorEvent.ConfirmExecution)
        dispatcher.scheduler.advanceUntilIdle()
        val preview = assertIs<ExecutionPhase.PreviewReady>(f.viewModel.uiState.value.phase)
        assertEquals(2.5f, preview.drawing.aspectRatio)
        assertEquals(DrawingStyle.SKETCH, f.viewModel.uiState.value.style)
        f.executionEngine.progress.value = DrawingProgress(1, 1, DrawingProgress.State.COMPLETED)
        dispatcher.scheduler.advanceUntilIdle()
        assertIs<ExecutionPhase.PreviewReady>(f.viewModel.uiState.value.phase)
        f.viewModel.onEvent(EditorEvent.Save("Template artwork"))
        dispatcher.scheduler.advanceUntilIdle()
        assertEquals(50, f.tokens.balance.value.available)
        val project = f.repo.projects.value.single()
        assertEquals(ProjectSource.Template("t1"), project.source)
        assertEquals(DrawingComplexity.HIGH_DETAIL, project.complexity)
        assertEquals(preview.drawing, f.repo.drawings[project.id])
        assertEquals(0, f.imageEngine.calls)
    }

    @Test
    fun stopAndCancelDoNotControlAnAmbiguousGlobalRun() = runTest(dispatcher) {
        val f = Fixture()
        dispatcher.scheduler.advanceUntilIdle()
        f.viewModel.onEvent(EditorEvent.SelectImage("content://img/1", 100, 100))
        dispatcher.scheduler.advanceUntilIdle()
        f.viewModel.onEvent(EditorEvent.Process)
        dispatcher.scheduler.advanceUntilIdle()
        f.viewModel.onEvent(EditorEvent.ConfirmExecution)
        dispatcher.scheduler.advanceUntilIdle()
        assertFalse(f.viewModel.uiState.value.canCancel)
        f.viewModel.onEvent(EditorEvent.Stop)
        f.viewModel.onEvent(EditorEvent.Cancel)
        dispatcher.scheduler.advanceUntilIdle()
        assertIs<ExecutionPhase.PreviewReady>(f.viewModel.uiState.value.phase)
        assertTrue(f.tokens.reserveCalls.isEmpty())
    }

    @Test
    fun unrelatedGlobalEngineFailureCannotOverwritePreview() = runTest(dispatcher) {
        val f = Fixture()
        dispatcher.scheduler.advanceUntilIdle()
        f.viewModel.onEvent(EditorEvent.SelectImage("content://img/1", 100, 100))
        dispatcher.scheduler.advanceUntilIdle()
        f.viewModel.onEvent(EditorEvent.Process)
        dispatcher.scheduler.advanceUntilIdle()
        f.viewModel.onEvent(EditorEvent.ConfirmExecution)
        dispatcher.scheduler.advanceUntilIdle()
        f.executionEngine.progress.value = DrawingProgress(0, 1, DrawingProgress.State.FAILED, DrawingFailure.DISPATCH_REJECTED, "gesture rejected")
        dispatcher.scheduler.advanceUntilIdle()
        val phase = f.viewModel.uiState.value.phase
        assertIs<ExecutionPhase.PreviewReady>(phase)
        assertTrue(f.tokens.reserveCalls.isEmpty())
    }

    @Test fun directTemplateInitializationAndUnavailableDrawingAreExplicit() = runTest(dispatcher) {
        val f = Fixture(); dispatcher.scheduler.advanceUntilIdle()
        f.repo.templates.value = listOf(DrawingTemplate("t", "Artwork", DrawingCategory.MINIMAL,
            DrawingStyle.MONOCHROME, DrawingComplexity.SIMPLE, "file:///thumb"))
        f.viewModel.onEvent(EditorEvent.SelectTemplate("t")); dispatcher.scheduler.advanceUntilIdle()
        assertEquals(EditorValidationIssue.TEMPLATE_EMPTY, f.viewModel.uiState.value.validationIssue)
        val drawing = ProcessedDrawing(listOf(DrawingPath(listOf(DrawingPoint(0f, 0f), DrawingPoint(1f, 1f)))), 3f)
        f.repo.templateDrawings["t"] = drawing
        f.viewModel.onEvent(EditorEvent.SelectTemplate("t")); dispatcher.scheduler.advanceUntilIdle()
        assertEquals(drawing, assertIs<ExecutionPhase.PreviewReady>(f.viewModel.uiState.value.phase).drawing)
        assertEquals(DrawingStyle.MONOCHROME, f.viewModel.uiState.value.style)
        assertEquals(3, f.viewModel.uiState.value.estimatedCost)
        assertEquals(0, f.imageEngine.calls)
        assertTrue(f.tokens.reserveCalls.isEmpty())
    }

    @Test fun loadProjectReloadsStoredStrokesAndNotFoundIsExplicit() = runTest(dispatcher) {
        val f = Fixture(); dispatcher.scheduler.advanceUntilIdle()
        val project = DrawingProject("p1", "Stored", ProjectSource.Image("content://old"), DrawingStyle.CARTOON, DrawingComplexity.HIGH_DETAIL, 1)
        val drawing = ProcessedDrawing(listOf(DrawingPath(listOf(DrawingPoint(0f, 0f), DrawingPoint(1f, 1f)))), 1.7f)
        f.repo.projects.value = listOf(project); f.repo.drawings["p1"] = drawing
        f.viewModel.onEvent(EditorEvent.LoadProject("p1")); dispatcher.scheduler.advanceUntilIdle()
        val state = f.viewModel.uiState.value
        assertEquals(EditorSelection.ImageReference("content://old"), state.selection)
        assertEquals(drawing, assertIs<ExecutionPhase.PreviewReady>(state.phase).drawing)
        assertEquals(DrawingStyle.CARTOON, state.style); assertEquals(25, state.estimatedCost)
        assertEquals(DrawingSpeed.NATURAL, state.speed) // Default current preference, not persisted restoration.
        assertEquals(0, f.imageEngine.calls)
        f.viewModel.onEvent(EditorEvent.RetryPrerequisites); dispatcher.scheduler.advanceUntilIdle()
        assertEquals(state.phase, f.viewModel.uiState.value.phase)
        f.viewModel.onEvent(EditorEvent.Process); dispatcher.scheduler.advanceUntilIdle()
        assertEquals(EditorValidationIssue.IMAGE_METADATA_REQUIRED, f.viewModel.uiState.value.validationIssue)
        assertEquals(0, f.imageEngine.calls)
        f.viewModel.onEvent(EditorEvent.LoadProject("missing")); dispatcher.scheduler.advanceUntilIdle()
        assertEquals(EditorValidationIssue.SOURCE_NOT_FOUND, f.viewModel.uiState.value.validationIssue)
        assertTrue(f.tokens.reserveCalls.isEmpty())
    }

    @Test fun supersededProcessingSuccessAndFailureCannotOverwriteNewSource() = runTest(dispatcher) {
        for (fail in listOf(false, true)) {
            val f = Fixture(); dispatcher.scheduler.advanceUntilIdle()
            val release = CompletableDeferred<Unit>()
            f.imageEngine.handler = { input ->
                if (input.uri.endsWith("old")) withContext(NonCancellable) {
                    release.await()
                    if (fail) error("obsolete error")
                }
                ProcessedDrawing(listOf(DrawingPath(listOf(DrawingPoint(0f, 0f), DrawingPoint(1f, 1f)))), if (input.uri.endsWith("old")) 1f else 2f)
            }
            f.viewModel.onEvent(EditorEvent.SelectImage("content://old", 100, 100)); dispatcher.scheduler.runCurrent()
            f.viewModel.onEvent(EditorEvent.Process); dispatcher.scheduler.runCurrent()
            f.viewModel.onEvent(EditorEvent.SelectImage("content://new", 200, 100)); dispatcher.scheduler.runCurrent()
            f.viewModel.onEvent(EditorEvent.Process); dispatcher.scheduler.runCurrent()
            release.complete(Unit); dispatcher.scheduler.advanceUntilIdle()
            val state = f.viewModel.uiState.value
            assertEquals(EditorSelection.Image("content://new", 200, 100), state.selection)
            assertEquals(2f, assertIs<ExecutionPhase.PreviewReady>(state.phase).drawing.aspectRatio)
            assertEquals(null, state.message)
            assertTrue(f.tokens.reserveCalls.isEmpty())
        }
    }

    @Test fun supersededTemplateValidationCannotOverwriteImageSelection() = runTest(dispatcher) {
        val f = Fixture(); dispatcher.scheduler.advanceUntilIdle()
        val release = CompletableDeferred<Unit>()
        f.repo.lookup = { withContext(NonCancellable) { release.await(); throw IllegalStateException("obsolete lookup") } }
        f.viewModel.onEvent(EditorEvent.SelectTemplate("old"))
        f.viewModel.onEvent(EditorEvent.ComplexityChanged(DrawingComplexity.DETAILED))
        dispatcher.scheduler.runCurrent()
        f.viewModel.onEvent(EditorEvent.SelectImage("content://new", 100, 100)); dispatcher.scheduler.runCurrent()
        f.viewModel.onEvent(EditorEvent.Process); dispatcher.scheduler.runCurrent()
        release.complete(Unit); dispatcher.scheduler.advanceUntilIdle()
        assertIs<ExecutionPhase.PreviewReady>(f.viewModel.uiState.value.phase)
        assertEquals(null, f.viewModel.uiState.value.message)
    }

    @Test fun saveIsExplicitAndRetryPreservesValidPreviewAndCurrentPreferences() = runTest(dispatcher) {
        val f = Fixture(); dispatcher.scheduler.advanceUntilIdle()
        f.viewModel.onEvent(EditorEvent.SelectImage("content://img", 100, 100)); dispatcher.scheduler.advanceUntilIdle()
        f.viewModel.onEvent(EditorEvent.StyleChanged(DrawingStyle.CARTOON)); dispatcher.scheduler.advanceUntilIdle()
        f.viewModel.onEvent(EditorEvent.SpeedChanged(DrawingSpeed.FAST))
        f.viewModel.onEvent(EditorEvent.Process); dispatcher.scheduler.advanceUntilIdle()
        val old = f.viewModel.uiState.value
        assertTrue(f.repo.projects.value.isEmpty())
        f.viewModel.onEvent(EditorEvent.RetryPrerequisites); dispatcher.scheduler.advanceUntilIdle()
        assertEquals(old.phase, f.viewModel.uiState.value.phase)
        f.viewModel.onEvent(EditorEvent.Save("  My artwork  ")); dispatcher.scheduler.advanceUntilIdle()
        val project = f.repo.projects.value.single()
        assertEquals("My artwork", project.name); assertEquals(DrawingStyle.CARTOON, project.style)
        assertEquals(ProjectSource.Image("content://img"), project.source)
        assertEquals(EditorEffect.ProjectSaved(project.id), f.viewModel.effects.first())
        assertEquals(DrawingSpeed.FAST, f.viewModel.uiState.value.speed)
        assertEquals(null, old.projectId)
        assertTrue(f.tokens.reserveCalls.isEmpty())
    }
}
