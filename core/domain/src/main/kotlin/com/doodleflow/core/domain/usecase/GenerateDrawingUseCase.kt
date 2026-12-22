package com.doodleflow.core.domain.usecase

import com.doodleflow.core.common.DoodleFlowException
import com.doodleflow.core.domain.pricing.TokenPolicy
import com.doodleflow.core.domain.pricing.TokenPricing
import com.doodleflow.core.domain.repository.DrawingRepository
import com.doodleflow.core.domain.repository.TokenRepository
import com.doodleflow.core.model.DrawingProject
import com.doodleflow.core.model.ProcessingConfiguration
import com.doodleflow.core.model.ProjectSource
import com.doodleflow.core.model.ReservationOutcome
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.withContext

enum class GenerationStage { PROCESSING_IMAGE, GENERATING_DRAWING, FINALIZING }

sealed interface GenerationState {
    data class Working(val stage: GenerationStage) : GenerationState
    data class Done(val projectId: String) : GenerationState
    data class NotEnoughTokens(val required: Int, val available: Int) : GenerationState
    data class Failed(val message: String) : GenerationState
}

/**
 * The paid action: renders the final drawing and saves it to My Creations.
 *
 * Tokens are held first and only spent once the drawing is saved. If rendering fails, or the collector goes
 * away, the hold is returned. If the process dies between saving and spending, [AppStartup] returns the hold on
 * the next launch: the user keeps both the drawing and the tokens, never the other way round.
 * An unlimited [TokenPolicy] never touches the ledger.
 */
class GenerateDrawingUseCase(
    private val render: RenderDrawingUseCase,
    private val drawings: DrawingRepository,
    private val tokens: TokenRepository,
    private val startup: AppStartup,
    private val policy: TokenPolicy,
    private val newId: () -> String,
    private val now: () -> Long,
) {
    @Inject
    constructor(
        render: RenderDrawingUseCase,
        drawings: DrawingRepository,
        tokens: TokenRepository,
        startup: AppStartup,
        policy: TokenPolicy,
    ) : this(render, drawings, tokens, startup, policy, { UUID.randomUUID().toString() }, System::currentTimeMillis)

    operator fun invoke(
        source: DrawingSource,
        configuration: ProcessingConfiguration,
        name: String,
    ): Flow<GenerationState> = channelFlow {
        send(GenerationState.Working(GenerationStage.PROCESSING_IMAGE))
        startup.awaitReady()
        tokens.expireStaleReservations(now())

        val projectId = newId()
        val cost = TokenPricing.costFor(configuration.complexity)
        val reservation = if (policy.isUnlimited) null else when (
            val outcome = tokens.reserveTokens(cost, "generate:$projectId")
        ) {
            is ReservationOutcome.Reserved -> outcome.reservation
            is ReservationOutcome.Insufficient -> {
                send(GenerationState.NotEnoughTokens(outcome.requested, outcome.available))
                return@channelFlow
            }
            is ReservationOutcome.Replayed, is ReservationOutcome.Conflict ->
                error("generation id $projectId was already used")
        }

        var saved = false
        try {
            val drawing = render(source, configuration) {
                send(GenerationState.Working(GenerationStage.GENERATING_DRAWING))
            }
            send(GenerationState.Working(GenerationStage.FINALIZING))
            val project = DrawingProject(
                id = projectId,
                name = name,
                source = when (source) {
                    is DrawingSource.Image -> ProjectSource.Image(source.uri)
                    is DrawingSource.Template -> ProjectSource.Template(source.template.id)
                },
                style = configuration.style,
                complexity = configuration.complexity,
                createdAtMillis = now(),
            )
            // Saving and spending belong together; do not let a cancellation land between them.
            withContext(NonCancellable) {
                drawings.createProject(project, drawing)
                saved = true
                reservation?.let { tokens.commitReservation(it.id) }
            }
            send(GenerationState.Done(projectId))
        } catch (error: DoodleFlowException) {
            send(GenerationState.Failed(error.message))
        } finally {
            if (!saved && reservation != null) withContext(NonCancellable) { tokens.releaseReservation(reservation.id) }
        }
    }
}
