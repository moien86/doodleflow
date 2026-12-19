package com.doodleflow.core.domain.pricing

import com.doodleflow.core.model.DrawingComplexity

/**
 * Single source of truth for token economics. UI, ViewModels and engines must call this, never hard-code
 * costs, and no model may carry a price of its own.
 *
 * The amount to reserve for a run is always `TokenPricing.costFor(project.complexity)`, read from the
 * [com.doodleflow.core.model.DrawingProject] that owns the run — not from the processed strokes, which
 * deliberately carry no complexity or cost.
 */
object TokenPricing {
    const val INITIAL_FREE_TOKENS: Int = 50

    /** Initial-balance ledger reference; reuse it so the grant is idempotent across launches. */
    const val INITIAL_GRANT_REFERENCE: String = "initial-grant"

    /**
     * How long a PENDING hold may strand tokens before [com.doodleflow.core.domain.repository.TokenRepository.expireStaleReservations]
     * releases it. Must comfortably exceed the longest plausible run ([DrawingSpeed.DETAILED]).
     */
    const val RESERVATION_TTL_MILLIS: Long = 30L * 60L * 1000L

    fun costFor(complexity: DrawingComplexity): Int = when (complexity) {
        DrawingComplexity.SIMPLE -> 3
        DrawingComplexity.MEDIUM -> 7
        DrawingComplexity.DETAILED -> 15
        DrawingComplexity.HIGH_DETAIL -> 25
    }
}
