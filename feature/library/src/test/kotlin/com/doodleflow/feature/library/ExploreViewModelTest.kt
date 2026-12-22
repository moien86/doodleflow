package com.doodleflow.feature.library

import androidx.lifecycle.SavedStateHandle
import com.doodleflow.core.common.navigation.DoodleFlowRoutes
import com.doodleflow.core.domain.repository.TemplateRepository
import com.doodleflow.core.model.DrawingCategory
import com.doodleflow.core.model.DrawingComplexity
import com.doodleflow.core.model.DrawingPath
import com.doodleflow.core.model.DrawingPoint
import com.doodleflow.core.model.DrawingTemplate
import com.doodleflow.core.model.ProcessedDrawing
import kotlin.test.assertEquals
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ExploreViewModelTest {
    @Before
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun startsAtTheLinkedCategoryAndFiltersFurther() = runTest(UnconfinedTestDispatcher()) {
        val viewModel = ExploreViewModel(
            FakeTemplates,
            SavedStateHandle(mapOf(DoodleFlowRoutes.ARG_CATEGORY to DrawingCategory.ANIMALS.name)),
        )
        backgroundScope.launch { viewModel.state.collect {} }
        fun names() = viewModel.state.value.templates?.map { it.name }

        assertEquals(listOf("Cat", "Lion"), names())
        viewModel.search("li")
        assertEquals(listOf("Lion"), names())
        viewModel.select(null)
        assertEquals(listOf("Lion", "Lily"), names())
    }
}

private object FakeTemplates : TemplateRepository {
    private val drawing = ProcessedDrawing(listOf(DrawingPath(listOf(DrawingPoint(0f, 0f), DrawingPoint(1f, 1f)))), 1f)
    private val all = listOf(
        "Cat" to DrawingCategory.ANIMALS,
        "Lion" to DrawingCategory.ANIMALS,
        "Lily" to DrawingCategory.FLOWERS,
    ).map { (name, category) -> DrawingTemplate(name, name, category, DrawingComplexity.SIMPLE, drawing) }

    override suspend fun getTemplates() = all
    override suspend fun getTemplate(templateId: String) = all.firstOrNull { it.id == templateId }
}
