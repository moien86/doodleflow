package com.doodleflow.core.model

/**
 * Screen-pixel tap targets of the palette, listed in the order they appear on screen.
 * The list position IS the contract: [DrawingPath.colorIndex] selects `colorLocations[colorIndex]`,
 * so re-ordering a calibration silently re-maps every colour. Capture order must follow the target
 * app's own swatch order, and the count must cover the largest colorIndex the drawing can produce.
 */
data class ColorPaletteConfiguration(val colorLocations: List<ScreenPoint>) {
    init {
        require(colorLocations.isNotEmpty()) { "a calibrated palette needs at least one swatch" }
    }

    val size: Int get() = colorLocations.size

    fun locationFor(colorIndex: Int): ScreenPoint {
        require(colorIndex in colorLocations.indices) {
            "colorIndex $colorIndex is outside the calibrated palette 0..${colorLocations.lastIndex}"
        }
        return colorLocations[colorIndex]
    }

    fun allInside(screen: ScreenMetrics): Boolean = colorLocations.all { it.inside(screen) }
}
