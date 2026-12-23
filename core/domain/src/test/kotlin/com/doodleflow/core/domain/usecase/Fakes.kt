package com.doodleflow.core.domain.usecase

import com.doodleflow.core.common.DoodleFlowException
import com.doodleflow.core.domain.access.PlanOffer
import com.doodleflow.core.domain.access.Premium
import com.doodleflow.core.domain.access.PremiumPlan
import com.doodleflow.core.domain.repository.PremiumRepository
import com.doodleflow.core.domain.engine.ImageProcessingEngine
import com.doodleflow.core.domain.engine.TraceStage
import com.doodleflow.core.domain.engine.TraceStep
import com.doodleflow.core.domain.repository.UsageRepository
import com.doodleflow.core.model.UsageEvent
import com.doodleflow.core.domain.repository.DrawingRepository
import com.doodleflow.core.domain.repository.TokenRepository
import com.doodleflow.core.model.DrawingCategory
import com.doodleflow.core.model.DrawingComplexity
import com.doodleflow.core.model.DrawingPath
import com.doodleflow.core.model.DrawingPoint
import com.doodleflow.core.model.DrawingProject
import com.doodleflow.core.model.DrawingTemplate
import com.doodleflow.core.model.ProcessedDrawing
import com.doodleflow.core.model.ProcessingConfiguration
import com.doodleflow.core.model.ReservationOutcome
import com.doodleflow.core.model.ReservationState
import com.doodleflow.core.model.TokenBalance
import com.doodleflow.core.model.TokenReservation
import com.doodleflow.core.model.TokenTransaction
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map

val sampleDrawing = ProcessedDrawing(
    paths = List(10) { DrawingPath(listOf(DrawingPoint(0f, it / 10f), DrawingPoint(1f, it / 10f))) },
    aspectRatio = 1f,
)

fun sampleTemplate(complexity: DrawingComplexity = DrawingComplexity.DETAILED) =
    DrawingTemplate("heart", "Heart", DrawingCategory.LOVE, complexity, sampleDrawing)

class FakeTokenRepository(private val welcome: Int = 100) : TokenRepository {
    val balance = MutableStateFlow(TokenBalance(0))
    val holds = mutableMapOf<String, TokenReservation>()

    override fun observeBalance(): Flow<TokenBalance> = balance
    override fun observeTransactions(limit: Int): Flow<List<TokenTransaction>> = flowOf(emptyList())

    override suspend fun reserveTokens(amount: Int, referenceId: String, ttlMillis: Long): ReservationOutcome {
        holds[referenceId]?.let { return ReservationOutcome.Replayed(it) }
        val available = balance.value.available
        if (available < amount) return ReservationOutcome.Insufficient(amount, available)
        val hold = TokenReservation(referenceId, referenceId, amount, ReservationState.PENDING, 0, ttlMillis)
        holds[referenceId] = hold
        balance.value = TokenBalance(available - amount, balance.value.reserved + amount)
        return ReservationOutcome.Reserved(hold)
    }

    override suspend fun commitReservation(reservationId: String): Boolean =
        settle(reservationId, ReservationState.COMMITTED, credit = false)

    override suspend fun releaseReservation(reservationId: String): Boolean =
        settle(reservationId, ReservationState.RELEASED, credit = true)

    private fun settle(id: String, state: ReservationState, credit: Boolean): Boolean {
        val hold = holds[id] ?: return false
        if (hold.state != ReservationState.PENDING) return hold.state == state
        holds[id] = hold.copy(state = state)
        balance.value = TokenBalance(
            available = balance.value.available + if (credit) hold.amount else 0,
            reserved = balance.value.reserved - hold.amount,
        )
        return true
    }

    override suspend fun releasePendingReservations(): Int =
        holds.values.filter { it.state == ReservationState.PENDING }.onEach { releaseReservation(it.id) }.size

    override suspend fun expireStaleReservations(nowMillis: Long): Int = 0

    override suspend fun grantInitialBalance(): Boolean {
        balance.value = balance.value.copy(available = balance.value.available + welcome)
        return true
    }
}

class FakeDrawingRepository(private val failOnSave: Boolean = false) : DrawingRepository {
    val saved = MutableStateFlow<Map<String, Pair<DrawingProject, ProcessedDrawing>>>(emptyMap())

    override fun observeProjects() = saved.map { all -> all.values.map { it.first } }
    override fun observeProject(projectId: String) = saved.map { it[projectId]?.first }
    override suspend fun loadDrawing(projectId: String) = saved.value[projectId]?.second
    override suspend fun createProject(project: DrawingProject, drawing: ProcessedDrawing) {
        if (failOnSave) throw IllegalStateException("disk full")
        saved.value += project.id to (project to drawing)
    }
    override suspend fun renameProject(projectId: String, name: String) = Unit
    override suspend fun setFavorite(projectId: String, isFavorite: Boolean) = Unit
    override suspend fun deleteProject(projectId: String) { saved.value -= projectId }
    override suspend fun deleteAllProjects() { saved.value = emptyMap() }
    override suspend fun storageUsedBytes() = 0L
}

class FakeImageEngine : ImageProcessingEngine {
    var failure: DoodleFlowException? = null
    var hang = false
    var lastDetail: Float? = null

    override suspend fun traceImage(
        imageUri: String,
        configuration: ProcessingConfiguration,
        onStep: (TraceStep) -> Unit,
    ): ProcessedDrawing {
        failure?.let { throw it }
        if (hang) awaitCancellation()
        for (stage in TraceStage.entries) onStep(TraceStep(stage))
        return sampleDrawing
    }

    override suspend fun styleTemplate(
        template: ProcessedDrawing,
        configuration: ProcessingConfiguration,
        detail: Float,
    ): ProcessedDrawing {
        lastDetail = detail
        return template
    }
}

class FakePremium(access: Premium = Premium()) : PremiumRepository {
    override val premium = MutableStateFlow(access)
    override suspend fun refresh() = Unit
    override suspend fun offers(): List<PlanOffer> = emptyList()
    override suspend fun buy(plan: PremiumPlan) = false
}

internal class FakeUsage : UsageRepository {
    val events = mutableListOf<UsageEvent>()
    override val isAvailable = true
    override suspend fun record(event: UsageEvent) { events += event }
    override suspend fun sync() = Unit
}
