package com.doodleflow.core.domain.pricing

import com.doodleflow.core.model.DrawingComplexity

/** The only place token amounts are defined. */
object TokenPricing {
    const val INITIAL_FREE_TOKENS: Int = 250
    const val INITIAL_GRANT_REFERENCE: String = "initial-grant"

    /** How long an unfinished generation may hold tokens before they are returned automatically. */
    const val RESERVATION_TTL_MILLIS: Long = 30L * 60L * 1000L

    fun costFor(complexity: DrawingComplexity): Int = when (complexity) {
        DrawingComplexity.SIMPLE -> 30
        DrawingComplexity.MEDIUM -> 40
        DrawingComplexity.DETAILED -> 50
        DrawingComplexity.HIGH_DETAIL -> 60
    }
}
