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
import com.doodleflow.core.domain.usecase.projects.*
import com.doodleflow.core.domain.usecase.calibration.*
import com.doodleflow.core.domain.usecase.templates.*
import com.doodleflow.core.model.*
import kotlin.test.assertFalse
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
        brush = BrushConfiguration(BrushTrack(ScreenPoint(2f, 2f), ScreenPoint(3f, 2f)), 0, 3),
    )

    @Test
    fun invalidImageInputsAreRejected() {
        val validate = ValidateImageInputUseCase()
        assertFailsWith<IllegalArgumentException> { ImageInput("", 10, 10) }
        assertEquals(ImageValidationResult.Invalid.Reason.DIMENSIONS_TOO_LARGE,
            (validate(ImageInput("content://large", 9000, 10)) as ImageValidationResult.Invalid).reason)
        assertEquals(
            ImageValidationResult.Invalid.Reason.UNSUPPORTED_SCHEME,
            (validate(ImageInput("http://x/y.png", 10, 10)) as ImageValidationResult.Invalid).reason,
        )
        assertFailsWith<IllegalArgumentException> { ImageInput("file:///a.png", 0, 10) }
        assertEquals(ImageValidationResult.Valid, validate(validImage))
    }

    @Test
    fun processImageValidatesBeforeCallingEngine() = runTest {
        val engine = FakeImageProcessingEngine()
        val useCase = ProcessImageUseCase(engine)
        assertFailsWith<DoodleFlowException.ImageProcessing> {
            useCase(ImageInput("https://invalid", 10, 10), ProcessingConfiguration())
        }
        assertTrue(engine.calls.isEmpty())
    }

    @Test
    fun processImageReturnsEngineResult() = runTest {
        val engine = FakeImageProcessingEngine().apply { result = { sampleDrawing(paths = 2) } }
        val drawing = ProcessImageUseCase(engine)(validImage, ProcessingConfiguration(complexity = DrawingComplexity.DETAILED))
        assertEquals(2, drawing.paths.size)
        assertEquals(DrawingComplexity.DETAILED, engine.calls.single().second.complexity)
    }

    @Test
    fun processImagePropagatesUnexpectedAndExpectedErrorsUnchanged() = runTest {
        val engine = FakeImageProcessingEngine()
        val unexpected = IllegalStateException("cv failed")
        engine.result = { throw unexpected }
        assertTrue(assertFailsWith<IllegalStateException> {
            ProcessImageUseCase(engine)(validImage, ProcessingConfiguration())
        } === unexpected)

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
        val paths = sampleDrawing().paths.toMutableList()
        val emptyResult = ProcessedDrawing(paths, 1f)
        paths.clear() // Model normally rejects empties; exercise an engine handing out a mutated list.
        val engine = FakeImageProcessingEngine().apply { result = { emptyResult } }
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
        assertEquals(EditorValidation.Valid, validate(EditorSource.Image(validImage), DrawingComplexity.MEDIUM, null))
        assertEquals(
            EditorValidationError.INVALID_IMAGE,
            (validate(EditorSource.Image(ImageInput("https://invalid", 1, 1)), DrawingComplexity.MEDIUM, configuration) as EditorValidation.Invalid).error,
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
        repo.templateDrawings["t1"] = sampleDrawing().copy(aspectRatio = 2.5f)
        val engine = FakeImageProcessingEngine()
        val prepare = PrepareEditorPreviewUseCase(repo, ProcessImageUseCase(engine))
        val preview = prepare(EditorSource.Template("t1"), DrawingComplexity.HIGH_DETAIL, configuration = configuration)
        assertEquals(25, preview.estimatedCost)
        assertEquals(1, preview.drawing.paths.size)
        assertEquals(2.5f, preview.drawing.aspectRatio)
        assertEquals(DrawingStyle.SKETCH, preview.style)
        assertEquals(ProjectSource.Template("t1"), preview.source)
        assertTrue(engine.calls.isEmpty())
    }

    @Test
    fun recentProjectsAreNewestFirstAndLimited() = runTest {
        val repo = FakeDrawingRepository()
        repo.projects.value = (1..15).map { DrawingProject("p$it", "P$it", ProjectSource.Image("file:///$it"), DrawingStyle.LINE_ART, DrawingComplexity.SIMPLE, 1, it.toLong()) }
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
        assertEquals(listOf("dog"), filter(templates, "  DoG  ", DrawingCategory.COUPLES).map { it.id })
        assertTrue(filter(templates, "cat", DrawingCategory.COUPLES).isEmpty())
    }

    @Test fun directProjectNotFoundAndMetadataStrokeRoundtrip() = runTest {
        val repo = FakeDrawingRepository()
        assertNull(GetProjectUseCase(repo)("missing"))
        assertNull(LoadProjectUseCase(repo)("missing"))
        val drawing = sampleDrawing().copy(aspectRatio = 1.7f)
        val create = CreateProjectUseCase(repo, { "p1" }, { 10 })
        val created = create("  Artwork  ", ProjectSource.Image(validImage.uri), DrawingStyle.CARTOON, DrawingComplexity.DETAILED, drawing)
        assertEquals("Artwork", created.name)
        val loaded = LoadProjectUseCase(repo)("p1")!!
        assertEquals(created, loaded.project); assertEquals(drawing, loaded.drawing)
        val updated = SaveDrawingResultUseCase(repo) { 20 }("p1", "Renamed", drawing)
        assertEquals(10L, updated.createdAtMillis); assertEquals(20L, updated.updatedAtMillis)
        repo.saveProject(updated.copy(name = "Metadata edit"))
        assertEquals(drawing, repo.loadDrawing("p1"))
        assertEquals(ProjectSource.Image(validImage.uri), repo.getProject("p1")!!.source)
    }

    @Test fun projectInputValidationAndRecencyLimits() = runTest {
        val repo = FakeDrawingRepository(); val create = CreateProjectUseCase(repo, { "p1" }, { 10 })
        assertFailsWith<IllegalArgumentException> { create(" ", ProjectSource.Template("t1"), DrawingStyle.SKETCH, DrawingComplexity.SIMPLE) }
        assertFailsWith<IllegalArgumentException> { create("P", templateId = null) }
        assertFailsWith<IllegalArgumentException> { GetProjectUseCase(repo)(" ") }
        assertFailsWith<IllegalArgumentException> { ObserveRecentProjectsUseCase(repo)(0) }
    }

    @Test fun templateMissingDrawingIsExplicitAndPreviewNeedsNoCalibration() = runTest {
        val repo = FakeDrawingRepository(); val engine = FakeImageProcessingEngine()
        repo.templates.value = listOf(sampleTemplate())
        val validate = ValidateEditorInputUseCase(repo)
        assertEquals(EditorValidationError.TEMPLATE_EMPTY,
            (validate(EditorSource.Template("t1"), DrawingComplexity.SIMPLE) as EditorValidation.Invalid).error)
        assertFailsWith<IllegalArgumentException> {
            PrepareEditorPreviewUseCase(repo, ProcessImageUseCase(engine))(EditorSource.Template("t1"), DrawingComplexity.SIMPLE)
        }
        repo.templateDrawings["t1"] = sampleDrawing()
        PrepareEditorPreviewUseCase(repo, ProcessImageUseCase(engine))(EditorSource.Template("t1"), DrawingComplexity.SIMPLE)
        assertTrue(engine.calls.isEmpty())
    }

    @Test fun observeTemplatesUsesSameAndRuleAndCalibrationIsLive() = runTest {
        val repo = FakeDrawingRepository()
        repo.templates.value = listOf(sampleTemplate("cat"), sampleTemplate("cat2", DrawingCategory.COUPLES))
        assertEquals(listOf("cat2"), ObserveTemplatesUseCase(repo)(DrawingCategory.COUPLES, "  CAT ").first().map { it.id })
        assertNull(GetTemplateUseCase(repo)("missing"))
        val store = FakeCalibrationStore(); val get = GetCalibrationUseCase(store)
        assertNull(get()); SaveCalibrationUseCase(store)(sampleCalibration())
        assertEquals(sampleCalibration(), get.observe().first())
        store.valid = false
        assertFalse(ValidateCalibrationUseCase(store, store)())
    }
}
