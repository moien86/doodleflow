package com.doodleflow.core.model

enum class GenerationOutcome { COMPLETED, FAILED, CANCELLED, NOT_ENOUGH_TOKENS }

/**
 * Something the user did that the usage statistics count. Contains no names, pictures, strokes or anything else the
 * user made.
 */
sealed interface UsageEvent {
    data object AppOpened : UsageEvent

    data class Generation(
        /** Null when a photo was drawn. */
        val templateId: String?,
        val style: DrawingStyle,
        val complexity: DrawingComplexity,
        /** Null for templates. */
        val quality: DrawingQuality?,
        val outcome: GenerationOutcome,
        val tokens: Int,
        val strokes: Int,
        val durationMillis: Long,
    ) : UsageEvent

    /** A drawing was completed on another app's canvas. */
    data class CanvasRun(val strokes: Int) : UsageEvent
}
