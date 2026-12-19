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
import com.doodleflow.core.model.TokenBalance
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
        override fun observeProjects(): Flow<List<DrawingProject>> = projects
    }

    private class Tokens : TokenRepository {
        val balance = MutableStateFlow(TokenBalance(50))
        override fun observeBalance(): Flow<TokenBalance> = balance
        override suspend fun consumeTokens(amount: Int, referenceId: String): Boolean = true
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
        repo.projects.value = listOf(DrawingProject("p1", "P1", 1))
        repo.templates.value = (1..6).map {
            DrawingTemplate("t$it", "T$it", DrawingCategory.ANIMALS, DrawingComplexity.SIMPLE, listOf(DrawingPath(listOf(DrawingPoint(0f, 0f)))))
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
}
