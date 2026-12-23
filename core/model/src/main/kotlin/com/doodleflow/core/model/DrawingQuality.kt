package com.doodleflow.core.model

/**
 * How much work goes into tracing a photo. Each level is a different pipeline in `:engine:image`, not the same one
 * at another size. Templates are already strokes, so quality does not apply to them.
 */
enum class DrawingQuality(
    /** Longest side of the working image for the final drawing, in pixels. */
    val workingSizePx: Int,
) {
    /** Outlines and diagonal shading. Balanced time and detail. */
    MAX(768),

    /** Edges found at two scales on a locally equalised, edge-preserving smoothed image. */
    ULTRA(1152),

    /** Lines that follow the forms of the subject and shading that follows them too. Always pure black on white. */
    ULTRA_MAX(1600),
}
