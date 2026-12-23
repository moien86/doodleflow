package com.doodleflow.feature.editor

import androidx.lifecycle.SavedStateHandle
import com.doodleflow.core.common.DoodleFlowException
import com.doodleflow.core.common.navigation.DoodleFlowRoutes
import com.doodleflow.core.domain.engine.ImageProcessingEngine
import com.doodleflow.core.domain.engine.TraceStep
import com.doodleflow.core.domain.repository.UsageRepository
import com.doodleflow.core.model.UsageEvent
import com.doodleflow.core.domain.pricing.TokenPricing
import com.doodleflow.core.domain.access.PlanOffer
import com.doodleflow.core.domain.access.Premium
import com.doodleflow.core.domain.access.PremiumPlan
import com.doodleflow.core.domain.repository.PremiumRepository
import com.doodleflow.core.domain.repository.DrawingRepository
import com.doodleflow.core.domain.repository.SettingsRepository
import com.doodleflow.core.domain.repository.TemplateRepository
import com.doodleflow.core.domain.repository.TokenRepository
import com.doodleflow.core.domain.usecase.AppStartup
import com.doodleflow.core.domain.usecase.GenerateDrawingUseCase
import com.doodleflow.core.domain.usecase.GenerationState
import com.doodleflow.core.domain.usecase.RenderDrawingUseCase
import com.doodleflow.core.model.AppSettings
import com.doodleflow.core.model.DrawingCategory
import com.doodleflow.core.model.DrawingComplexity
import com.doodleflow.core.model.DrawingQuality
import com.doodleflow.core.model.DrawingPath
import com.doodleflow.core.model.DrawingPoint
import com.doodleflow.core.model.DrawingProject
import com.doodleflow.core.model.DrawingStyle
import com.doodleflow.core.model.DrawingTemplate
import com.doodleflow.core.model.ProcessedDrawing
import com.doodleflow.core.model.ProcessingConfiguration
import com.doodleflow.core.model.ReservationOutcome
import com.doodleflow.core.model.ReservationState
import com.doodleflow.core.model.TokenBalance
import com.doodleflow.core.model.TokenReservation
import com.doodleflow.core.model.TokenTransaction
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class EditorViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val engine = FakeImageEngine()
    private val drawings = FakeDrawings()
    private val tokens = FakeTokens()
    private val settings = FakeSettings()
    private val premium = FakePremium()

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private suspend fun TestScope.editor(vararg arguments: Pair<String, String>): EditorViewModel {
        val startup = AppStartup(tokens).apply { run() }
        val render = RenderDrawingUseCase(engine)
        val viewModel = EditorViewModel(
            SavedStateHandle(mapOf(*arguments)),
            FakeTemplates,
            render,
            GenerateDrawingUseCase(render, drawings, tokens, startup, premium, NoUsage),
            settings,
            premium,
        )
        advanceUntilIdle()
        return viewModel
    }

    private val photo = DoodleFlowRoutes.ARG_IMAGE_URI to "content://photo"
    private val template = DoodleFlowRoutes.ARG_TEMPLATE_ID to "heart"

    @Test
    fun templateOpensWithItsOwnDetailAndPrice() = runTest(dispatcher) {
        val state = editor(template).state.value
        assertEquals(DrawingComplexity.DETAILED, state.complexity)
        assertEquals(TokenPricing.costFor(DrawingComplexity.DETAILED), state.cost)
        assertEquals(DrawingComplexity.entries.dropLast(1), state.complexities)
        assertNotNull(state.preview)
        assertEquals(DrawingStyle.entries.toSet(), state.styleThumbnails.keys)
    }

    @Test
    fun missingTemplateIsReported() = runTest(dispatcher) {
        val state = editor(DoodleFlowRoutes.ARG_TEMPLATE_ID to "gone").state.value
        assertNotNull(state.error)
        assertEquals(false, state.canGenerate)
    }

    @Test
    fun changingOptionsRendersANewPreviewWithoutSpending() = runTest(dispatcher) {
        val viewModel = editor(photo)
        viewModel.selectStyle(DrawingStyle.PENCIL)
        viewModel.selectComplexity(DrawingComplexity.HIGH_DETAIL)
        viewModel.setInvert(true)
        advanceUntilIdle()
        assertEquals(
            ProcessingConfiguration(
                DrawingStyle.PENCIL, DrawingComplexity.HIGH_DETAIL, true, DrawingQuality.MAX,
                ProcessingConfiguration.PREVIEW_SIZE_PX,
            ),
            engine.last,
        )
        assertEquals(100, tokens.balance.value.available)
    }

    @Test
    fun premiumChoicesCanBeTriedButStayLockedUntilSubscribed() = runTest(dispatcher) {
        premium.premium.value = Premium(isSold = true)
        val viewModel = editor(photo)
        assertEquals(false, viewModel.state.value.isLocked)
        viewModel.selectQuality(DrawingQuality.ULTRA)
        advanceUntilIdle()
        assertEquals(true, viewModel.state.value.isLocked)
        assertNotNull(viewModel.state.value.preview)
        premium.premium.value = Premium(isSold = true, isActive = true)
        advanceUntilIdle()
        assertEquals(false, viewModel.state.value.isLocked)
    }

    @Test
    fun theChosenQualityIsWhatGetsGenerated() = runTest(dispatcher) {
        val viewModel = editor(photo)
        assertEquals(DrawingQuality.MAX, viewModel.state.value.quality)
        viewModel.selectQuality(DrawingQuality.ULTRA_MAX)
        advanceUntilIdle()
        viewModel.generate()
        advanceUntilIdle()
        assertEquals(DrawingQuality.ULTRA_MAX, engine.last?.quality)
        assertEquals(DrawingQuality.ULTRA_MAX.workingSizePx, engine.last?.workingSizePx)
        assertEquals(DrawingQuality.ULTRA_MAX, drawings.created.single().quality)
    }

    @Test
    fun aBrokenThumbnailDoesNotBreakTheEditor() = runTest(dispatcher) {
        engine.thumbnailFailure = IllegalStateException("codec crashed")
        val state = editor(photo).state.value
        assertEquals(emptyMap(), state.styleThumbnails)
        assertEquals(true, state.canGenerate)
    }

    @Test
    fun anUnreadablePhotoBlocksGenerating() = runTest(dispatcher) {
        engine.failure = DoodleFlowException.ImageProcessing("Cannot read this picture")
        val viewModel = editor(photo)
        assertEquals("Cannot read this picture", viewModel.state.value.error)
        viewModel.generate()
        advanceUntilIdle()
        assertNull(viewModel.state.value.generation)
    }

    @Test
    fun tappingGenerateTwiceCreatesOneDrawing() = runTest(dispatcher) {
        val viewModel = editor(photo)
        viewModel.generate()
        viewModel.generate()
        advanceUntilIdle()
        val done = assertIs<GenerationState.Done>(viewModel.state.value.generation)
        assertEquals(listOf(done.projectId), drawings.created.map { it.id })
        assertEquals(100 - viewModel.state.value.cost, tokens.balance.value.available)
    }

    @Test
    fun cancellingReturnsToTheEditorAndKeepsTheTokens() = runTest(dispatcher) {
        val viewModel = editor(photo)
        engine.hang = true
        viewModel.generate()
        advanceUntilIdle()
        assertIs<GenerationState.Working>(viewModel.state.value.generation)
        viewModel.dismissGeneration()
        advanceUntilIdle()
        assertNull(viewModel.state.value.generation)
        assertEquals(TokenBalance(100), tokens.balance.value)
    }

    @Test
    fun unexpectedFailuresBecomeAMessage() = runTest(dispatcher) {
        val viewModel = editor(photo)
        drawings.failure = IllegalStateException("disk full")
        viewModel.generate()
        advanceUntilIdle()
        assertIs<GenerationState.Failed>(viewModel.state.value.generation)
        assertEquals(TokenBalance(100), tokens.balance.value)
    }
}

private val sample = ProcessedDrawing(listOf(DrawingPath(listOf(DrawingPoint(0f, 0f), DrawingPoint(1f, 1f)))), 1f)

private object FakeTemplates : TemplateRepository {
    private val heart = DrawingTemplate("heart", "Heart", DrawingCategory.LOVE, DrawingComplexity.DETAILED, sample)
    override suspend fun getTemplates() = listOf(heart)
    override suspend fun getTemplate(templateId: String) = heart.takeIf { it.id == templateId }
}

private class FakeImageEngine : ImageProcessingEngine {
    var failure: DoodleFlowException? = null
    var hang = false
    var thumbnailFailure: Exception? = null
    var last: ProcessingConfiguration? = null

    override suspend fun traceImage(
        imageUri: String,
        configuration: ProcessingConfiguration,
        onStep: (TraceStep) -> Unit,
    ): ProcessedDrawing {
        thumbnailFailure?.takeIf { configuration.workingSizePx < ProcessingConfiguration.PREVIEW_SIZE_PX }?.let { throw it }
        last = configuration
        failure?.let { throw it }
        if (hang) awaitCancellation()
        return sample
    }

    override suspend fun styleTemplate(template: ProcessedDrawing, configuration: ProcessingConfiguration, detail: Float) =
        template
}

private class FakeSettings : SettingsRepository {
    override val settings = MutableStateFlow(AppSettings())
    override fun update(transform: (AppSettings) -> AppSettings) { settings.value = transform(settings.value) }
}

private class FakeDrawings : DrawingRepository {
    val created = mutableListOf<DrawingProject>()
    var failure: Exception? = null
    override fun observeProjects(): Flow<List<DrawingProject>> = flowOf(created)
    override fun observeProject(projectId: String): Flow<DrawingProject?> = flowOf(null)
    override suspend fun loadDrawing(projectId: String): ProcessedDrawing? = null
    override suspend fun createProject(project: DrawingProject, drawing: ProcessedDrawing) {
        failure?.let { throw it }
        created += project
    }
    override suspend fun renameProject(projectId: String, name: String) = Unit
    override suspend fun setFavorite(projectId: String, isFavorite: Boolean) = Unit
    override suspend fun deleteProject(projectId: String) = Unit
    override suspend fun deleteAllProjects() = Unit
    override suspend fun storageUsedBytes() = 0L
}

private class FakeTokens : TokenRepository {
    val balance = MutableStateFlow(TokenBalance(100))
    override fun observeBalance(): Flow<TokenBalance> = balance
    override fun observeTransactions(limit: Int): Flow<List<TokenTransaction>> = flowOf(emptyList())
    override suspend fun reserveTokens(amount: Int, referenceId: String, ttlMillis: Long): ReservationOutcome {
        balance.value = TokenBalance(balance.value.available - amount, amount)
        return ReservationOutcome.Reserved(
            TokenReservation(referenceId, referenceId, amount, ReservationState.PENDING, 0, ttlMillis),
        )
    }
    override suspend fun commitReservation(reservationId: String): Boolean {
        balance.value = TokenBalance(balance.value.available)
        return true
    }
    override suspend fun releaseReservation(reservationId: String): Boolean {
        balance.value = TokenBalance(balance.value.gross)
        return true
    }
    override suspend fun releasePendingReservations() = 0
    override suspend fun expireStaleReservations(nowMillis: Long) = 0
    override suspend fun grantInitialBalance() = false
}

private class FakePremium : PremiumRepository {
    override val premium = MutableStateFlow(Premium())
    override suspend fun refresh() = Unit
    override suspend fun offers(): List<PlanOffer> = emptyList()
    override suspend fun buy(plan: PremiumPlan) = false
}

private object NoUsage : UsageRepository {
    override val isAvailable = false
    override suspend fun record(event: UsageEvent) = Unit
    override suspend fun sync() = Unit
}
