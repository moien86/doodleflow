package com.doodleflow.core.domain.pricing

import com.doodleflow.core.model.DrawingComplexity

/** Single source of truth for token economics. UI and engines must call this, never hard-code costs. */
object TokenPricing {
    const val INITIAL_FREE_TOKENS: Int = 50

    fun costFor(complexity: DrawingComplexity): Int = when (complexity) {
        DrawingComplexity.SIMPLE -> 3
        DrawingComplexity.MEDIUM -> 7
        DrawingComplexity.DETAILED -> 15
        DrawingComplexity.HIGH_DETAIL -> 25
    }
}
