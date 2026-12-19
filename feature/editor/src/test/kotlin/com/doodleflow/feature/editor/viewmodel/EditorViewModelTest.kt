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
import com.doodleflow.core.domain.usecase.tokens.ConsumeTokensUseCase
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
        override suspend fun getTemplate(templateId: String): DrawingTemplate? = templates.value.find { it.id == templateId }
        override suspend fun saveProject(project: DrawingProject) {
            projects.value = projects.value.filterNot { it.id == project.id } + project
        }
        override fun observeProjects(): Flow<List<DrawingProject>> = projects
    }

    private class Tokens(initial: Int) : TokenRepository {
        val balance = MutableStateFlow(TokenBalance(initial))
        val charges = mutableListOf<Pair<Int, String>>()
        private val charged = mutableSetOf<String>()
        override fun observeBalance(): Flow<TokenBalance> = balance
        override suspend fun consumeTokens(amount: Int, referenceId: String): Boolean {
            if (!charged.add(referenceId)) return true
            if (balance.value.available < amount) { charged.remove(referenceId); return false }
            charges += amount to referenceId
            balance.value = TokenBalance(balance.value.available - amount)
            return true
        }
    }

    private class Calibration(val valid: Boolean = true) : CalibrationRepository, OverlayCalibrationManager {
        val value = OverlayCalibration(
            screen = ScreenMetrics(1080, 1920, 420),
            canvas = CanvasConfiguration(CanvasBounds(0, 0, 1080, 1080)),
            palette = ColorPaletteConfiguration(listOf(ScreenPoint(1f, 1f))),
            brush = BrushConfiguration(ScreenPoint(2f, 2f)),
            calibratedAtMillis = 1L,
        )
        override suspend fun saveCalibration(calibration: OverlayCalibration) {}
        override suspend fun getCalibration(): OverlayCalibration? = value
        override suspend fun validateCalibration(): Boolean = valid
    }

    private class ImageEngine : ImageProcessingEngine {
        var fail: Exception? = null
        var calls = 0
        override suspend fun processImage(input: ImageInput, configuration: ProcessingConfiguration): ProcessedDrawing {
            calls++
            fail?.let { throw it }
            return ProcessedDrawing(
                paths = listOf(DrawingPath(listOf(DrawingPoint(0.1f, 0.1f), DrawingPoint(0.9f, 0.9f)))),
                aspectRatio = 1f,
                complexity = configuration.complexity,
            )
        }
    }

    private class ExecutionEngine : DrawingExecutionEngine {
        val progress = MutableStateFlow(DrawingProgress(0, 0, DrawingProgress.State.IDLE))
        var starts = 0
        override suspend fun startDrawing(drawing: ProcessedDrawing, configuration: DrawingConfiguration) { starts++ }
        override suspend fun pauseDrawing() {}
        override suspend fun resumeDrawing() {}
        override suspend fun stopDrawing() {}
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
                ConsumeTokensUseCase(tokens),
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
        assertEquals(DrawingComplexity.DETAILED, (state.phase as ExecutionPhase.PreviewReady).drawing.complexity)
        assertEquals(null, state.validationIssue)
        assertEquals(false, state.requiresPermissions)
        assertTrue(state.canConfirm)
        // Processing alone never charges.
        assertTrue(f.tokens.charges.isEmpty())
    }

    @Test
    fun confirmChargesExactlyOnceForTheSameOperation() = runTest(dispatcher) {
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
        assertEquals(listOf(3 to f.tokens.charges.single().second), f.tokens.charges)
        assertEquals(47, f.tokens.balance.value.available)
        assertEquals(1, f.executionEngine.starts)
        assertEquals(1, f.repo.projects.value.size)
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
        assertTrue(f.tokens.charges.isEmpty())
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
        assertTrue(f.tokens.charges.isEmpty())
    }

    @Test
    fun invalidCalibrationBlocksProcessing() = runTest(dispatcher) {
        val f = Fixture(validCalibration = false)
        dispatcher.scheduler.advanceUntilIdle()
        f.viewModel.onEvent(EditorEvent.SelectImage("content://img/1", 100, 100))
        dispatcher.scheduler.advanceUntilIdle()
        f.viewModel.onEvent(EditorEvent.Process)
        dispatcher.scheduler.advanceUntilIdle()
        val state = f.viewModel.uiState.value
        // The stored calibration exists but does not match the current display.
        assertEquals(EditorValidationIssue.CALIBRATION_INVALID, state.validationIssue)
        assertEquals(0, f.imageEngine.calls)
        assertTrue(f.tokens.charges.isEmpty())
    }

    @Test
    fun templateSelectionUsesTemplatePathsAndRunsThroughProgressToCompleted() = runTest(dispatcher) {
        val f = Fixture()
        f.repo.templates.value = listOf(
            DrawingTemplate(
                "t1", "Cat", DrawingCategory.ANIMALS, DrawingComplexity.SIMPLE,
                listOf(DrawingPath(listOf(DrawingPoint(0f, 0f), DrawingPoint(1f, 1f)))),
            ),
        )
        dispatcher.scheduler.advanceUntilIdle()
        f.viewModel.onEvent(EditorEvent.SelectTemplate("t1"))
        f.viewModel.onEvent(EditorEvent.ComplexityChanged(DrawingComplexity.HIGH_DETAIL))
        dispatcher.scheduler.advanceUntilIdle()
        f.viewModel.onEvent(EditorEvent.Process)
        dispatcher.scheduler.advanceUntilIdle()
        assertEquals(25, f.viewModel.uiState.value.estimatedCost)
        f.viewModel.onEvent(EditorEvent.ConfirmExecution)
        dispatcher.scheduler.advanceUntilIdle()
        assertIs<ExecutionPhase.Running>(f.viewModel.uiState.value.phase)

        f.executionEngine.progress.value = DrawingProgress(1, 1, DrawingProgress.State.COMPLETED)
        dispatcher.scheduler.advanceUntilIdle()
        assertIs<ExecutionPhase.Completed>(f.viewModel.uiState.value.phase)
        assertEquals(25, f.tokens.balance.value.available)
        assertNotNull(f.repo.projects.value.single().drawing)
    }

    @Test
    fun cancelStopsExecutionAndKeepsTheChargeSingle() = runTest(dispatcher) {
        val f = Fixture()
        dispatcher.scheduler.advanceUntilIdle()
        f.viewModel.onEvent(EditorEvent.SelectImage("content://img/1", 100, 100))
        dispatcher.scheduler.advanceUntilIdle()
        f.viewModel.onEvent(EditorEvent.Process)
        dispatcher.scheduler.advanceUntilIdle()
        f.viewModel.onEvent(EditorEvent.ConfirmExecution)
        dispatcher.scheduler.advanceUntilIdle()
        assertTrue(f.viewModel.uiState.value.canCancel)
        f.viewModel.onEvent(EditorEvent.Cancel)
        dispatcher.scheduler.advanceUntilIdle()
        assertIs<ExecutionPhase.Cancelled>(f.viewModel.uiState.value.phase)
        assertEquals(1, f.tokens.charges.size)
    }

    @Test
    fun engineFailureSurfacesAsFailedState() = runTest(dispatcher) {
        val f = Fixture()
        dispatcher.scheduler.advanceUntilIdle()
        f.viewModel.onEvent(EditorEvent.SelectImage("content://img/1", 100, 100))
        dispatcher.scheduler.advanceUntilIdle()
        f.viewModel.onEvent(EditorEvent.Process)
        dispatcher.scheduler.advanceUntilIdle()
        f.viewModel.onEvent(EditorEvent.ConfirmExecution)
        dispatcher.scheduler.advanceUntilIdle()
        f.executionEngine.progress.value = DrawingProgress(0, 1, DrawingProgress.State.FAILED, "gesture rejected")
        dispatcher.scheduler.advanceUntilIdle()
        val phase = f.viewModel.uiState.value.phase
        assertIs<ExecutionPhase.Failed>(phase)
        assertEquals("gesture rejected", phase.reason)
    }
}
