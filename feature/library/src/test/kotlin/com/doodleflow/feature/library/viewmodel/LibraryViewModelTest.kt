package com.doodleflow.feature.library.viewmodel

import com.doodleflow.core.domain.repository.DrawingRepository
import com.doodleflow.core.domain.usecase.templates.FilterTemplatesUseCase
import com.doodleflow.core.domain.usecase.templates.ObserveTemplatesUseCase
import com.doodleflow.core.model.DrawingCategory
import com.doodleflow.core.model.DrawingComplexity
import com.doodleflow.core.model.DrawingPoint
import com.doodleflow.core.model.DrawingPath
import com.doodleflow.core.model.DrawingProject
import com.doodleflow.core.model.DrawingTemplate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class LibraryViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    @BeforeTest fun setUp() = Dispatchers.setMain(dispatcher)
    @AfterTest fun tearDown() = Dispatchers.resetMain()

    /** Counts subscriptions so the test can prove a category change cancels the old collector. */
    private class Repo : DrawingRepository {
        val templates = MutableStateFlow<List<DrawingTemplate>>(emptyList())
        var subscriptions = 0
        var activeCollectors = 0
        var maxActiveCollectors = 0
        override fun observeTemplates(category: DrawingCategory?): Flow<List<DrawingTemplate>> =
            templates.map { l -> l.filter { category == null || it.category == category } }
                .onStart { subscriptions++; activeCollectors++; maxActiveCollectors = maxOf(maxActiveCollectors, activeCollectors) }
                .onCompletion { activeCollectors-- }
        override suspend fun getTemplate(templateId: String): DrawingTemplate? = null
        override suspend fun saveProject(project: DrawingProject) {}
        override fun observeProjects(): Flow<List<DrawingProject>> = MutableStateFlow(emptyList())
    }

    private fun template(id: String, name: String, category: DrawingCategory) =
        DrawingTemplate(id, name, category, DrawingComplexity.SIMPLE, listOf(DrawingPath(listOf(DrawingPoint(0f, 0f)))))

    @Test
    fun searchAndCategoryFilter() = runTest(dispatcher) {
        val repo = Repo()
        repo.templates.value = listOf(
            template("1", "Cat face", DrawingCategory.ANIMALS),
            template("2", "Dog face", DrawingCategory.ANIMALS),
            template("3", "Heart", DrawingCategory.COUPLES),
        )
        val vm = LibraryViewModel(ObserveTemplatesUseCase(repo), FilterTemplatesUseCase())
        dispatcher.scheduler.advanceUntilIdle()
        assertEquals(3, vm.uiState.value.templates.size)
        assertFalse(vm.uiState.value.isLoading)

        vm.onEvent(LibraryEvent.QueryChanged("cat"))
        assertEquals(listOf("1"), vm.uiState.value.templates.map { it.id })

        vm.onEvent(LibraryEvent.QueryChanged("zzz"))
        assertTrue(vm.uiState.value.isEmptySearch)

        vm.onEvent(LibraryEvent.QueryChanged(""))
        vm.onEvent(LibraryEvent.CategorySelected(DrawingCategory.COUPLES))
        dispatcher.scheduler.advanceUntilIdle()
        assertEquals(listOf("3"), vm.uiState.value.templates.map { it.id })
    }

    @Test
    fun categoryChangeReplacesTheSubscriptionInsteadOfAddingOne() = runTest(dispatcher) {
        val repo = Repo()
        repo.templates.value = listOf(template("1", "Cat", DrawingCategory.ANIMALS))
        val vm = LibraryViewModel(ObserveTemplatesUseCase(repo), FilterTemplatesUseCase())
        dispatcher.scheduler.advanceUntilIdle()
        vm.onEvent(LibraryEvent.CategorySelected(DrawingCategory.COUPLES))
        dispatcher.scheduler.advanceUntilIdle()
        vm.onEvent(LibraryEvent.CategorySelected(DrawingCategory.ANIMALS))
        dispatcher.scheduler.advanceUntilIdle()
        assertEquals(3, repo.subscriptions)
        assertEquals(1, repo.maxActiveCollectors)
        assertEquals(listOf("1"), vm.uiState.value.templates.map { it.id })
    }

    @Test
    fun emptyRepositoryIsReportedAsEmpty() = runTest(dispatcher) {
        val vm = LibraryViewModel(ObserveTemplatesUseCase(Repo()), FilterTemplatesUseCase())
        dispatcher.scheduler.advanceUntilIdle()
        assertTrue(vm.uiState.value.isEmpty)
    }
}
