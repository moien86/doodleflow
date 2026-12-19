package com.doodleflow.core.domain.usecase

import com.doodleflow.core.domain.engine.DrawingExecutionEngine
import com.doodleflow.core.domain.engine.ImageProcessingEngine
import com.doodleflow.core.domain.engine.OverlayCalibrationManager
import com.doodleflow.core.domain.repository.CalibrationRepository
import com.doodleflow.core.domain.repository.DrawingRepository
import com.doodleflow.core.domain.repository.TokenRepository
import com.doodleflow.core.model.*
import com.doodleflow.core.domain.access.*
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
    val drawings = mutableMapOf<String, ProcessedDrawing>()
    val templateDrawings = mutableMapOf<String, ProcessedDrawing>()
    override suspend fun getProject(projectId: String) = projects.value.find { it.id == projectId }
    override suspend fun loadDrawing(projectId: String) = drawings[projectId]
    override suspend fun saveDrawing(projectId: String, drawing: ProcessedDrawing) { drawings[projectId] = drawing }
    override suspend fun loadTemplateDrawing(templateId: String) = templateDrawings[templateId]
    override suspend fun deleteProject(projectId: String) {
        projects.value = projects.value.filterNot { it.id == projectId }; drawings.remove(projectId)
    }
}

class FakeTokenRepository(initial: Int = 50) : TokenRepository {
    val balance = MutableStateFlow(TokenBalance(initial))
    val reserveCalls = mutableListOf<Pair<Int, String>>()
    private val reservations = mutableMapOf<String, TokenReservation>()
    var beforeReserve: suspend () -> Unit = {}
    var broadSweeps = 0
    var staleSweeps = 0
    override fun observeBalance(): Flow<TokenBalance> = balance.asStateFlow()
    override suspend fun getBalance() = balance.value
    override suspend fun reserveTokens(amount: Int, referenceId: String, ttlMillis: Long): ReservationOutcome {
        beforeReserve()
        reserveCalls += amount to referenceId
        reservations[referenceId]?.let {
            return if (it.amount == amount) ReservationOutcome.Replayed(it) else ReservationOutcome.Conflict(it, amount)
        }
        if (balance.value.available < amount) return ReservationOutcome.Insufficient(amount, balance.value.available)
        val reservation = TokenReservation("r${reservations.size}", referenceId, amount, ReservationState.PENDING, 0, ttlMillis)
        reservations[referenceId] = reservation
        balance.value = TokenBalance(balance.value.available - amount, balance.value.reserved + amount)
        return ReservationOutcome.Reserved(reservation)
    }
    override suspend fun commitReservation(reservationId: String): Boolean {
        val entry = reservations.entries.find { it.value.id == reservationId } ?: return false
        if (entry.value.state == ReservationState.COMMITTED) return true
        if (entry.value.state != ReservationState.PENDING) return false
        balance.value = balance.value.copy(reserved = balance.value.reserved - entry.value.amount)
        entry.setValue(entry.value.copy(state = ReservationState.COMMITTED))
        return true
    }
    override suspend fun releaseReservation(reservationId: String): Boolean {
        val entry = reservations.entries.find { it.value.id == reservationId } ?: return false
        if (entry.value.state == ReservationState.COMMITTED) return false
        if (entry.value.state == ReservationState.PENDING) {
            balance.value = TokenBalance(balance.value.available + entry.value.amount, balance.value.reserved - entry.value.amount)
            entry.setValue(entry.value.copy(state = ReservationState.RELEASED))
        }
        return true
    }
    override suspend fun findReservationByReference(referenceId: String) = reservations[referenceId]
    override suspend fun getReservation(reservationId: String) = reservations.values.find { it.id == reservationId }
    override suspend fun getPendingReservations() = reservations.values.filter { it.state == ReservationState.PENDING }
    override suspend fun releasePendingReservations(): Int {
        broadSweeps++
        val pending = getPendingReservations(); pending.forEach { releaseReservation(it.id) }; return pending.size
    }
    override suspend fun expireStaleReservations(nowMillis: Long): Int {
        staleSweeps++
        val stale = reservations.values.filter { it.isStale(nowMillis) }
        stale.forEach { releaseReservation(it.id); reservations[it.referenceId] = it.copy(state = ReservationState.EXPIRED) }
        return stale.size
    }
    override suspend fun grantInitialBalance() = false
    override fun observeTransactions(limit: Int): Flow<List<TokenTransaction>> = MutableStateFlow(emptyList())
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
    override suspend fun startDrawing(drawing: ProcessedDrawing, configuration: DrawingConfiguration, execution: DrawingExecutionConfiguration) {
        onStart()
        started += drawing
    }
    var pauses = 0; var resumes = 0; var stops = 0; var cancels = 0
    override suspend fun pauseDrawing() { pauses++ }
    override suspend fun resumeDrawing() { resumes++ }
    override suspend fun stopDrawing() { stops++ }
    override suspend fun cancelDrawing() { cancels++ }
    override fun observeProgress(): Flow<DrawingProgress> = progress.asStateFlow()
}

class FakeCalibrationStore(stored: OverlayCalibration? = null) : CalibrationRepository, OverlayCalibrationManager {
    val calibration = MutableStateFlow(stored)
    var valid = true
    override suspend fun saveCalibration(calibration: OverlayCalibration) { this.calibration.value = calibration }
    override suspend fun getCalibration(): OverlayCalibration? = calibration.value
    override suspend fun clearCalibration() { calibration.value = null }
    override fun observeCalibration(): Flow<OverlayCalibration?> = calibration
    override suspend fun validateCalibration(): Boolean = valid && calibration.value?.liesWithinScreen() == true
    override suspend fun getValidCalibration() = if (validateCalibration()) calibration.value else null
}

class FakeGestureDispatcher(var status: AccessibilityStatus = AccessibilityStatus.CONNECTED) : GestureDispatcher {
    override fun currentStatus() = status
    override fun isReady() = status == AccessibilityStatus.CONNECTED
    override fun observeStatus(): Flow<AccessibilityStatus> = MutableStateFlow(status)
    override suspend fun dispatch(stroke: GestureStroke) = DispatchOutcome.Completed
    override fun cancelActiveStroke() {}
}

fun sampleCalibration() = OverlayCalibration(
    screen = ScreenMetrics(1080, 1920, 420),
    canvas = CanvasConfiguration(CanvasBounds(0, 100, 1080, 1500)),
    palette = ColorPaletteConfiguration(listOf(ScreenPoint(10f, 10f))),
    brush = BrushConfiguration(BrushTrack(ScreenPoint(20f, 20f), ScreenPoint(30f, 20f)), 0, 3),
    calibratedAtMillis = 1L,
)

fun sampleDrawing(paths: Int = 1) = ProcessedDrawing(
    paths = List(paths) { com.doodleflow.core.model.DrawingPath(listOf(DrawingPoint(0.1f, 0.1f), DrawingPoint(0.9f, 0.9f))) },
    aspectRatio = 1f,
)

fun sampleTemplate(id: String = "t1", category: DrawingCategory = DrawingCategory.CUTE_DOODLES) = DrawingTemplate(
    id = id,
    name = "Template $id",
    category = category,
    complexity = com.doodleflow.core.model.DrawingComplexity.SIMPLE,
    style = DrawingStyle.SKETCH,
    thumbnailUri = "file:///thumb/$id",
)
