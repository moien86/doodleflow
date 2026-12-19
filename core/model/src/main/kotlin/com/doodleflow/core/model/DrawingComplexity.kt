package com.doodleflow.core.model

/**
 * Detail tier of a drawing. Carries NO pricing: token costs live in
 * `com.doodleflow.core.domain.pricing.TokenPricing`.
 */
enum class DrawingComplexity { SIMPLE, MEDIUM, DETAILED, HIGH_DETAIL }
