package com.doodleflow.core.model

/**
 * Screen-pixel tap targets of the target app's colour swatches, in ink order:
 * [DrawingPath.colorIndex] selects `colorLocations[colorIndex]`.
 * An empty palette means "never switch colour": the run uses whatever colour the user selected by hand.
 */
data class ColorPaletteConfiguration(val colorLocations: List<ScreenPoint> = emptyList()) {
    val size: Int get() = colorLocations.size

    /** Swatch for [colorIndex]; colours that were not calibrated fall back to the first swatch. */
    fun locationFor(colorIndex: Int): ScreenPoint? =
        colorLocations.getOrNull(colorIndex) ?: colorLocations.firstOrNull()

    fun allInside(screen: ScreenMetrics): Boolean = colorLocations.all { it.inside(screen) }
}
