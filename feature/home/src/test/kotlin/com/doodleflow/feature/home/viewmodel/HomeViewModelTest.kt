package com.doodleflow.feature.home.viewmodel

import com.doodleflow.core.domain.repository.DrawingRepository
import com.doodleflow.core.domain.repository.TokenRepository
import com.doodleflow.core.domain.usecase.projects.ObserveRecentProjectsUseCase
import com.doodleflow.core.domain.usecase.templates.ObserveTemplatesUseCase
import com.doodleflow.core.domain.usecase.tokens.EstimateTokenCostUseCase
import com.doodleflow.core.domain.usecase.tokens.ObserveTokenBalanceUseCase
import com.doodleflow.core.model.DrawingCategory
import com.doodleflow.core.model.DrawingComplexity
import com.doodleflow.core.model.DrawingPoint
import com.doodleflow.core.model.DrawingPath
import com.doodleflow.core.model.DrawingProject
import com.doodleflow.core.model.DrawingTemplate
import com.doodleflow.core.model.*
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class HomeViewModelTest {
    private val dispatcher = StandardTestDispatcher()

    @BeforeTest fun setUp() = Dispatchers.setMain(dispatcher)
    @AfterTest fun tearDown() = Dispatchers.resetMain()

    private class Repo : DrawingRepository {
        val projects = MutableStateFlow<List<DrawingProject>>(emptyList())
        val templates = MutableStateFlow<List<DrawingTemplate>>(emptyList())
        override fun observeTemplates(category: DrawingCategory?): Flow<List<DrawingTemplate>> = templates.map { l -> l.filter { category == null || it.category == category } }
        override suspend fun getTemplate(templateId: String): DrawingTemplate? = null
        override suspend fun saveProject(project: DrawingProject) {}
        var active = 0; var maximum = 0
        override fun observeProjects(): Flow<List<DrawingProject>> = projects
            .onStart { active++; maximum = maxOf(maximum, active) }.onCompletion { active-- }
        override suspend fun getProject(projectId: String) = projects.value.find { it.id == projectId }
        override suspend fun deleteProject(projectId: String) {}
        override suspend fun loadDrawing(projectId: String): ProcessedDrawing? = null
        override suspend fun saveDrawing(projectId: String, drawing: ProcessedDrawing) {}
        override suspend fun loadTemplateDrawing(templateId: String): ProcessedDrawing? = null
    }

    private class Tokens : TokenRepository {
        val balance = MutableStateFlow(TokenBalance(50))
        override fun observeBalance(): Flow<TokenBalance> = balance
        override suspend fun getBalance() = balance.value
        override suspend fun reserveTokens(amount: Int, referenceId: String, ttlMillis: Long): ReservationOutcome = error("No token movement")
        override suspend fun commitReservation(reservationId: String): Boolean = error("No token movement")
        override suspend fun releaseReservation(reservationId: String): Boolean = error("No token movement")
        override suspend fun releasePendingReservations(): Int = error("No startup sweep")
        override suspend fun expireStaleReservations(nowMillis: Long): Int = error("No sweep")
        override suspend fun findReservationByReference(referenceId: String): TokenReservation? = null
        override suspend fun getReservation(reservationId: String): TokenReservation? = null
        override suspend fun getPendingReservations(): List<TokenReservation> = emptyList()
        override suspend fun grantInitialBalance(): Boolean = error("No grant in VM")
        override fun observeTransactions(limit: Int): Flow<List<TokenTransaction>> = MutableStateFlow(emptyList())
    }

    private fun viewModel(repo: Repo, tokens: Tokens) = HomeViewModel(
        ObserveRecentProjectsUseCase(repo),
        ObserveTemplatesUseCase(repo),
        ObserveTokenBalanceUseCase(tokens),
        EstimateTokenCostUseCase(),
    )

    @Test
    fun startsLoadingAndEmitsContent() = runTest(dispatcher) {
        val repo = Repo()
        val tokens = Tokens()
        val vm = viewModel(repo, tokens)
        assertEquals(HomeUiState.Loading, vm.uiState.value)
        repo.projects.value = listOf(DrawingProject("p1", "P1", ProjectSource.Image("file:///1"), DrawingStyle.LINE_ART, DrawingComplexity.SIMPLE, 1))
        repo.templates.value = (1..6).map {
            DrawingTemplate("t$it", "T$it", DrawingCategory.CUTE_DOODLES, DrawingStyle.SKETCH, DrawingComplexity.SIMPLE, "file:///thumb/$it")
        }
        dispatcher.scheduler.advanceUntilIdle()
        val state = vm.uiState.value
        assertIs<HomeUiState.Content>(state)
        assertEquals(1, state.recentProjects.size)
        assertEquals(HomeViewModel.FEATURED_TEMPLATE_COUNT, state.featuredTemplates.size)
        assertEquals(50, state.balance.balance?.available)
        assertEquals(7, state.balance.referenceCost)
        assertTrue(state.balance.isSufficientForReference)
    }

    @Test
    fun emitsOpenEditorEffectOnNewDrawing() = runTest(dispatcher) {
        val vm = viewModel(Repo(), Tokens())
        dispatcher.scheduler.advanceUntilIdle()
        vm.onNewDrawingClicked()
        assertEquals(HomeEffect.OpenEditor(), vm.effects.first())
    }

    @Test fun retryKeepsOneCollectorAndQueuedSelectionEffect() = runTest(dispatcher) {
        val repo = Repo(); val tokens = Tokens(); val vm = viewModel(repo, tokens)
        dispatcher.scheduler.advanceUntilIdle()
        val old = vm.uiState.value
        vm.onEvent(HomeEvent.ProjectSelected("p1"))
        repeat(3) { vm.onEvent(HomeEvent.Retry); dispatcher.scheduler.advanceUntilIdle() }
        assertEquals(1, repo.active); assertEquals(1, repo.maximum)
        assertEquals(HomeEffect.OpenEditor(projectId = "p1"), vm.effects.first())
        tokens.balance.value = TokenBalance(2)
        dispatcher.scheduler.advanceUntilIdle()
        assertEquals(50, (old as HomeUiState.Content).balance.balance?.available)
        assertEquals(2, (vm.uiState.value as HomeUiState.Content).balance.balance?.available)
    }
}
