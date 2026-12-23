package com.doodleflow.core.domain.usecase

import com.doodleflow.core.common.DoodleFlowException
import com.doodleflow.core.domain.engine.TraceStage
import com.doodleflow.core.domain.pricing.TokenPricing
import com.doodleflow.core.domain.repository.DrawingRepository
import com.doodleflow.core.domain.repository.PremiumRepository
import com.doodleflow.core.domain.repository.TokenRepository
import com.doodleflow.core.domain.repository.UsageRepository
import com.doodleflow.core.model.DrawingProject
import com.doodleflow.core.model.GenerationOutcome
import com.doodleflow.core.model.ProcessedDrawing
import com.doodleflow.core.model.ProcessingConfiguration
import com.doodleflow.core.model.ProjectSource
import com.doodleflow.core.model.ReservationOutcome
import com.doodleflow.core.model.UsageEvent
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext

/** Real phases of a generation, in order. A template skips the ones that only apply to photos. */
enum class GenerationStage { READING_PHOTO, FINDING_CONTOURS, DRAWING_LINES, SHADING, FINALIZING }

sealed interface GenerationState {
    /** [sketch] holds the strokes found so far, null while there are none. */
    data class Working(val stage: GenerationStage, val sketch: ProcessedDrawing? = null) : GenerationState
    data class Done(val projectId: String, val drawing: ProcessedDrawing) : GenerationState
    /** The template or quality level is only for people with Premium. */
    data object NeedsPremium : GenerationState
    data class NotEnoughTokens(val required: Int, val available: Int) : GenerationState
    data class Failed(val message: String) : GenerationState
}

/**
 * The paid action: renders the final drawing and saves it to My Creations.
 *
 * Tokens are held first and only spent once the drawing is saved. If rendering fails, or the collector goes
 * away, the hold is returned. If the process dies between saving and spending, [AppStartup] returns the hold on
 * the next launch: the user keeps both the drawing and the tokens, never the other way round.
 * With Premium nothing touches the ledger.
 */
class GenerateDrawingUseCase(
    private val render: RenderDrawingUseCase,
    private val drawings: DrawingRepository,
    private val tokens: TokenRepository,
    private val startup: AppStartup,
    private val premium: PremiumRepository,
    private val usage: UsageRepository,
    private val newId: () -> String,
    private val now: () -> Long,
) {
    @Inject
    constructor(
        render: RenderDrawingUseCase,
        drawings: DrawingRepository,
        tokens: TokenRepository,
        startup: AppStartup,
        premium: PremiumRepository,
        usage: UsageRepository,
    ) : this(render, drawings, tokens, startup, premium, usage, { UUID.randomUUID().toString() }, System::currentTimeMillis)

    operator fun invoke(
        source: DrawingSource,
        configuration: ProcessingConfiguration,
        name: String,
    ): Flow<GenerationState> = channelFlow {
        send(GenerationState.Working(source.firstStage))
        startup.awaitReady()
        val access = premium.premium.value
        if (!access.opens(source, configuration.quality)) {
            send(GenerationState.NeedsPremium)
            return@channelFlow
        }
        val startedAt = now()
        suspend fun report(outcome: GenerationOutcome, tokens: Int = 0, strokes: Int = 0) = usage.record(
            UsageEvent.Generation(
                templateId = (source as? DrawingSource.Template)?.template?.id,
                style = configuration.style,
                complexity = configuration.complexity,
                quality = configuration.quality.takeIf { source is DrawingSource.Image },
                outcome = outcome,
                tokens = tokens,
                strokes = strokes,
                durationMillis = now() - startedAt,
            ),
        )
        tokens.expireStaleReservations(now())

        val projectId = newId()
        val cost = TokenPricing.costFor(configuration.complexity)
        val reservation = if (access.isActive) null else when (
            val outcome = tokens.reserveTokens(cost, "generate:$projectId")
        ) {
            is ReservationOutcome.Reserved -> outcome.reservation
            is ReservationOutcome.Insufficient -> {
                send(GenerationState.NotEnoughTokens(outcome.requested, outcome.available))
                report(GenerationOutcome.NOT_ENOUGH_TOKENS)
                return@channelFlow
            }
            is ReservationOutcome.Replayed, is ReservationOutcome.Conflict ->
                error("generation id $projectId was already used")
        }

        var saved = false
        try {
            // Never blocks: there are fewer steps than the channel has room for.
            val drawing = render(source, configuration) { trySend(GenerationState.Working(it.stage.toGeneration(), it.sketch)) }
            send(GenerationState.Working(GenerationStage.FINALIZING, drawing))
            val project = DrawingProject(
                id = projectId,
                name = name,
                source = when (source) {
                    is DrawingSource.Image -> ProjectSource.Image(source.uri)
                    is DrawingSource.Template -> ProjectSource.Template(source.template.id)
                },
                style = configuration.style,
                complexity = configuration.complexity,
                quality = configuration.quality.takeIf { source is DrawingSource.Image },
                createdAtMillis = now(),
            )
            // Saving and spending belong together; do not let a cancellation land between them.
            withContext(NonCancellable) {
                drawings.createProject(project, drawing)
                saved = true
                reservation?.let { tokens.commitReservation(it.id) }
            }
            send(GenerationState.Done(projectId, drawing))
            report(GenerationOutcome.COMPLETED, reservation?.amount ?: 0, drawing.pathCount)
        } catch (error: DoodleFlowException) {
            send(GenerationState.Failed(error.message))
        } finally {
            if (!saved) withContext(NonCancellable) {
                reservation?.let { tokens.releaseReservation(it.id) }
                report(if (this@channelFlow.isActive) GenerationOutcome.FAILED else GenerationOutcome.CANCELLED)
            }
        }
    }
}

private val DrawingSource.firstStage: GenerationStage
    get() = when (this) {
        is DrawingSource.Image -> GenerationStage.READING_PHOTO
        is DrawingSource.Template -> GenerationStage.DRAWING_LINES
    }

private fun TraceStage.toGeneration(): GenerationStage = when (this) {
    TraceStage.FINDING_CONTOURS -> GenerationStage.FINDING_CONTOURS
    TraceStage.DRAWING_LINES -> GenerationStage.DRAWING_LINES
    TraceStage.SHADING -> GenerationStage.SHADING
}
