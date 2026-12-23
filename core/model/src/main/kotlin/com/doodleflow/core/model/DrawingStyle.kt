package com.doodleflow.core.model

/** How strokes are rendered from a source. Selects the stroke pipeline in `:engine:image`. */
enum class DrawingStyle {
    /** Loose, re-traced outlines with light diagonal shading. */
    SKETCH,

    /** Clean single outlines, no shading. */
    LINE_ART,

    /** Thin outlines with layered tonal hatching. */
    PENCIL,

    /** Bold strokes that pick the closest ink colour from the source. */
    ARTISTIC,
}
