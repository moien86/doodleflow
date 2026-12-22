package com.doodleflow.core.model

/**
 * The ink colours a drawing can use. The ordinal is [DrawingPath.colorIndex], and is also the order in which
 * the user calibrates the target app's swatches.
 */
enum class InkColor(val argb: Int) {
    BLACK(0xFF2B2730.toInt()),
    PINK(0xFFE5266E.toInt()),
    PURPLE(0xFF6B4BD8.toInt()),
    ORANGE(0xFFF08A24.toInt()),
    GREEN(0xFF2F9E5B.toInt()),
    BLUE(0xFF2F7DE1.toInt()),
    ;

    companion object {
        fun of(colorIndex: Int): InkColor = entries.getOrElse(colorIndex) { BLACK }
    }
}
