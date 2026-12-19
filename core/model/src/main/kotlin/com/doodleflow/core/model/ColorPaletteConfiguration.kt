package com.doodleflow.core.model

/** Screen-pixel locations of the target app's palette swatches, indexed by [DrawingPath.colorIndex]. */
data class ColorPaletteConfiguration(val colorLocations: List<ScreenPoint>)
