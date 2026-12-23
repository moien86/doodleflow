package com.doodleflow.core.designsystem.component

import com.doodleflow.core.model.DrawingCategory
import com.doodleflow.core.model.DrawingComplexity
import com.doodleflow.core.model.DrawingQuality
import com.doodleflow.core.model.DrawingSpeed
import com.doodleflow.core.model.DrawingStyle
import com.doodleflow.core.model.InkColor

/** User-facing names of the domain vocabularies. Exhaustive, so a new value cannot ship without a label. */
val DrawingCategory.label: String
    get() = when (this) {
        DrawingCategory.LOVE -> "Love"
        DrawingCategory.WORDS -> "Love Notes"
        DrawingCategory.ANIMALS -> "Animals"
        DrawingCategory.CHARACTERS -> "Characters"
        DrawingCategory.FLOWERS -> "Flowers"
        DrawingCategory.NATURE -> "Nature"
    }

val DrawingStyle.label: String
    get() = when (this) {
        DrawingStyle.SKETCH -> "Sketch"
        DrawingStyle.LINE_ART -> "Line Art"
        DrawingStyle.PENCIL -> "Pencil"
        DrawingStyle.ARTISTIC -> "Artistic"
    }

val DrawingComplexity.label: String
    get() = when (this) {
        DrawingComplexity.SIMPLE -> "Simple"
        DrawingComplexity.MEDIUM -> "Medium"
        DrawingComplexity.DETAILED -> "Detailed"
        DrawingComplexity.HIGH_DETAIL -> "High detail"
    }

val DrawingQuality.label: String
    get() = when (this) {
        DrawingQuality.MAX -> "Max"
        DrawingQuality.ULTRA -> "Ultra"
        DrawingQuality.ULTRA_MAX -> "Ultra Max"
    }

val DrawingSpeed.label: String
    get() = when (this) {
        DrawingSpeed.FAST -> "Fast"
        DrawingSpeed.NATURAL -> "Natural"
        DrawingSpeed.DETAILED -> "Careful"
    }

val InkColor.label: String
    get() = name.lowercase()
