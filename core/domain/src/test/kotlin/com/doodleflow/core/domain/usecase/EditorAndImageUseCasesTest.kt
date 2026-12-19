package com.doodleflow.core.domain.usecase

import com.doodleflow.core.common.DoodleFlowException
import com.doodleflow.core.domain.usecase.editor.EditorSource
import com.doodleflow.core.domain.usecase.editor.EditorValidation
import com.doodleflow.core.domain.usecase.editor.EditorValidationError
import com.doodleflow.core.domain.usecase.editor.PrepareEditorPreviewUseCase
import com.doodleflow.core.domain.usecase.editor.ValidateEditorInputUseCase
import com.doodleflow.core.domain.usecase.image.ImageValidationResult
import com.doodleflow.core.domain.usecase.image.ProcessImageUseCase
import com.doodleflow.core.domain.usecase.image.ValidateImageInputUseCase
import com.doodleflow.core.domain.usecase.projects.ObserveRecentProjectsUseCase
import com.doodleflow.core.domain.usecase.templates.FilterTemplatesUseCase
import com.doodleflow.core.model.BrushConfiguration
import com.doodleflow.core.model.CanvasBounds
import com.doodleflow.core.model.CanvasConfiguration
import com.doodleflow.core.model.ColorPaletteConfiguration
import com.doodleflow.core.model.DrawingCategory
import com.doodleflow.core.model.DrawingComplexity
import com.doodleflow.core.model.DrawingConfiguration
import com.doodleflow.core.model.DrawingProject
import com.doodleflow.core.model.ImageInput
import com.doodleflow.core.model.ProcessingConfiguration
import com.doodleflow.core.model.ScreenPoint
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlin.coroutines.cancellation.CancellationException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class EditorAndImageUseCasesTest {
    private val validImage = ImageInput("content://media/1", 100, 100)
    private val configuration = DrawingConfiguration(
        canvas = CanvasConfiguration(CanvasBounds(0, 0, 100, 100)),
        palette = ColorPaletteConfiguration(listOf(ScreenPoint(1f, 1f))),
        brush = BrushConfiguration(ScreenPoint(2f, 2f)),
    )

    @Test
    fun invalidImageInputsAreRejected() {
        val validate = ValidateImageInputUseCase()
        assertEquals(
            ImageValidationResult.Invalid.Reason.EMPTY_URI,
            (validate(ImageInput("", 10, 10)) as ImageValidationResult.Invalid).reason,
        )
        assertEquals(
            ImageValidationResult.Invalid.Reason.UNSUPPORTED_SCHEME,
            (validate(ImageInput("http://x/y.png", 10, 10)) as ImageValidationResult.Invalid).reason,
        )
        assertEquals(
            ImageValidationResult.Invalid.Reason.NON_POSITIVE_DIMENSIONS,
            (validate(ImageInput("file:///a.png", 0, 10)) as ImageValidationResult.Invalid).reason,
        )
        assertEquals(ImageValidationResult.Valid, validate(validImage))
    }

    @Test
    fun processImageValidatesBeforeCallingEngine() = runTest {
        val engine = FakeImageProcessingEngine()
        val useCase = ProcessImageUseCase(engine)
        assertFailsWith<DoodleFlowException.ImageProcessing> {
            useCase(ImageInput("", 10, 10), ProcessingConfiguration())
        }
        assertTrue(engine.calls.isEmpty())
    }

    @Test
    fun processImageReturnsEngineResult() = runTest {
        val engine = FakeImageProcessingEngine().apply { result = { sampleDrawing(paths = 2) } }
        val drawing = ProcessImageUseCase(engine)(validImage, ProcessingConfiguration(DrawingComplexity.DETAILED))
        assertEquals(2, drawing.paths.size)
        assertEquals(DrawingComplexity.DETAILED, engine.calls.single().second.complexity)
    }

    @Test
    fun processImageWrapsUnexpectedErrorsAndKeepsExpectedOnes() = runTest {
        val engine = FakeImageProcessingEngine()
        engine.result = { throw IllegalStateException("cv failed") }
        val wrapped = assertFailsWith<DoodleFlowException.ImageProcessing> {
            ProcessImageUseCase(engine)(validImage, ProcessingConfiguration())
        }
        assertTrue(wrapped.cause is IllegalStateException)

        engine.result = { throw DoodleFlowException.ImageProcessing("bad pixels") }
        assertEquals(
            "bad pixels",
            assertFailsWith<DoodleFlowException.ImageProcessing> {
                ProcessImageUseCase(engine)(validImage, ProcessingConfiguration())
            }.message,
        )
    }

    @Test
    fun processImageRejectsEmptyResult() = runTest {
        val engine = FakeImageProcessingEngine().apply { result = { sampleDrawing(paths = 0) } }
        assertFailsWith<DoodleFlowException.ImageProcessing> {
            ProcessImageUseCase(engine)(validImage, ProcessingConfiguration())
        }
    }

    @Test
    fun cancellationIsNeverSwallowed() = runTest {
        val engine = FakeImageProcessingEngine().apply { result = { throw CancellationException("cancelled") } }
        assertFailsWith<CancellationException> {
            ProcessImageUseCase(engine)(validImage, ProcessingConfiguration())
        }
    }

    @Test
    fun editorValidationCoversInvalidInputs() = runTest {
        val repo = FakeDrawingRepository()
        val validate = ValidateEditorInputUseCase(repo)
        assertEquals(
            EditorValidationError.NO_SOURCE,
            (validate(null, DrawingComplexity.MEDIUM, configuration) as EditorValidation.Invalid).error,
        )
        assertEquals(
            EditorValidationError.INVALID_CONFIGURATION,
            (validate(EditorSource.Image(validImage), DrawingComplexity.MEDIUM, null) as EditorValidation.Invalid).error,
        )
        assertEquals(
            EditorValidationError.INVALID_IMAGE,
            (validate(EditorSource.Image(ImageInput("", 1, 1)), DrawingComplexity.MEDIUM, configuration) as EditorValidation.Invalid).error,
        )
        assertEquals(
            EditorValidationError.SOURCE_NOT_FOUND,
            (validate(EditorSource.Template("missing"), DrawingComplexity.MEDIUM, configuration) as EditorValidation.Invalid).error,
        )
        assertEquals(EditorValidation.Valid, validate(EditorSource.Image(validImage), DrawingComplexity.MEDIUM, configuration))
    }

    @Test
    fun previewUsesTokenPricingForCostAndTemplatePathsDirectly() = runTest {
        val repo = FakeDrawingRepository()
        repo.templates.value = listOf(sampleTemplate("t1"))
        val engine = FakeImageProcessingEngine()
        val prepare = PrepareEditorPreviewUseCase(repo, ProcessImageUseCase(engine))
        val preview = prepare(EditorSource.Template("t1"), DrawingComplexity.HIGH_DETAIL, configuration = configuration)
        assertEquals(25, preview.estimatedCost)
        assertEquals(1, preview.drawing.paths.size)
        assertTrue(engine.calls.isEmpty())
    }

    @Test
    fun recentProjectsAreNewestFirstAndLimited() = runTest {
        val repo = FakeDrawingRepository()
        repo.projects.value = (1..15).map { DrawingProject("p$it", "P$it", it.toLong()) }
        val recent = ObserveRecentProjectsUseCase(repo)(limit = 5).first()
        assertEquals(listOf("p15", "p14", "p13", "p12", "p11"), recent.map { it.id })
    }

    @Test
    fun templateFilterSearchesNameAndCategory() {
        val filter = FilterTemplatesUseCase()
        val templates = listOf(sampleTemplate("cat"), sampleTemplate("dog", DrawingCategory.COUPLES))
        assertEquals(listOf("cat"), filter(templates, query = "ca").map { it.id })
        assertEquals(listOf("dog"), filter(templates, category = DrawingCategory.COUPLES).map { it.id })
        assertNull(filter(templates, query = "zzz").firstOrNull())
    }
}
