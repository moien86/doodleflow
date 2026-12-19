package com.doodleflow.core.model

/** The order in which strokes of a [ProcessedDrawing] are replayed. */
enum class StrokeOrder {
    /** Exactly the stored order — preserves how the artwork was drawn. */
    TEMPLATE,

    /** Fewest points first; front-loads visible progress. */
    SHORTEST_FIRST,

    /** Groups strokes by colour, minimising palette taps. */
    COLOR_GROUPED,
}
