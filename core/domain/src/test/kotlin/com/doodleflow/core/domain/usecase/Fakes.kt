package com.doodleflow.core.domain.usecase

import com.doodleflow.core.domain.engine.DrawingExecutionEngine
import com.doodleflow.core.domain.engine.ImageProcessingEngine
import com.doodleflow.core.domain.engine.OverlayCalibrationManager
import com.doodleflow.core.domain.repository.CalibrationRepository
import com.doodleflow.core.domain.repository.DrawingRepository
import com.doodleflow.core.domain.repository.TokenRepository
import com.doodleflow.core.model.BrushConfiguration
import com.doodleflow.core.model.CanvasBounds
import com.doodleflow.core.model.CanvasConfiguration
import com.doodleflow.core.model.ColorPaletteConfiguration
import com.doodleflow.core.model.DrawingCategory
import com.doodleflow.core.model.DrawingConfiguration
import com.doodleflow.core.model.DrawingPoint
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
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

class FakeDrawingRepository : DrawingRepository {
    val templates = MutableStateFlow<List<DrawingTemplate>>(emptyList())
    val projects = MutableStateFlow<List<DrawingProject>>(emptyList())
    override fun observeTemplates(category: DrawingCategory?): Flow<List<DrawingTemplate>> =
        templates.map { list -> list.filter { category == null || it.category == category } }.distinctUntilChanged()
    override suspend fun getTemplate(templateId: String): DrawingTemplate? = templates.value.find { it.id == templateId }
    override suspend fun saveProject(project: DrawingProject) {
        projects.value = projects.value.filterNot { it.id == project.id } + project
    }
    override fun observeProjects(): Flow<List<DrawingProject>> = projects.asStateFlow()
}

class FakeTokenRepository(initial: Int = 50) : TokenRepository {
    val balance = MutableStateFlow(TokenBalance(initial))
    val charges = mutableListOf<Pair<Int, String>>()
    private val charged = mutableMapOf<String, Int>()
    override fun observeBalance(): Flow<TokenBalance> = balance.asStateFlow()
    override suspend fun consumeTokens(amount: Int, referenceId: String): Boolean {
        charged[referenceId]?.let { return true } // idempotent per reference
        if (balance.value.available < amount) return false
        charged[referenceId] = amount
        charges += amount to referenceId
        balance.value = TokenBalance(balance.value.available - amount)
        return true
    }
}

class FakeImageProcessingEngine : ImageProcessingEngine {
    var result: () -> ProcessedDrawing = { error("no result") }
    val calls = mutableListOf<Pair<ImageInput, ProcessingConfiguration>>()
    override suspend fun processImage(input: ImageInput, configuration: ProcessingConfiguration): ProcessedDrawing {
        calls += input to configuration
        return result()
    }
}

class FakeExecutionEngine : DrawingExecutionEngine {
    var onStart: () -> Unit = {}
    val progress = MutableStateFlow(DrawingProgress(0, 0, DrawingProgress.State.IDLE))
    val started = mutableListOf<ProcessedDrawing>()
    override suspend fun startDrawing(drawing: ProcessedDrawing, configuration: DrawingConfiguration) {
        onStart()
        started += drawing
    }
    override suspend fun pauseDrawing() {}
    override suspend fun resumeDrawing() {}
    override suspend fun stopDrawing() {}
    override fun observeProgress(): Flow<DrawingProgress> = progress.asStateFlow()
}

class FakeCalibrationStore(private var stored: OverlayCalibration? = null) : CalibrationRepository, OverlayCalibrationManager {
    override suspend fun saveCalibration(calibration: OverlayCalibration) { stored = calibration }
    override suspend fun getCalibration(): OverlayCalibration? = stored
    override suspend fun validateCalibration(): Boolean = stored != null
}

fun sampleCalibration() = OverlayCalibration(
    screen = ScreenMetrics(1080, 1920, 420),
    canvas = CanvasConfiguration(CanvasBounds(0, 100, 1080, 1500)),
    palette = ColorPaletteConfiguration(listOf(ScreenPoint(10f, 10f))),
    brush = BrushConfiguration(ScreenPoint(20f, 20f)),
    calibratedAtMillis = 1L,
)

fun sampleDrawing(paths: Int = 1) = ProcessedDrawing(
    paths = List(paths) { com.doodleflow.core.model.DrawingPath(listOf(DrawingPoint(0.1f, 0.1f), DrawingPoint(0.9f, 0.9f))) },
    aspectRatio = 1f,
    complexity = com.doodleflow.core.model.DrawingComplexity.MEDIUM,
)

fun sampleTemplate(id: String = "t1", category: DrawingCategory = DrawingCategory.ANIMALS) = DrawingTemplate(
    id = id,
    name = "Template $id",
    category = category,
    complexity = com.doodleflow.core.model.DrawingComplexity.SIMPLE,
    paths = sampleDrawing().paths,
)
