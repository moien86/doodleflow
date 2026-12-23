package com.doodleflow.feature.overlay.session

import com.doodleflow.core.model.BrushConfiguration
import com.doodleflow.core.model.BrushTrack
import com.doodleflow.core.model.ColorPaletteConfiguration
import com.doodleflow.core.model.DrawingPlacement
import com.doodleflow.core.model.InkColor
import com.doodleflow.core.model.ProcessedDrawing
import com.doodleflow.core.model.ScreenPoint

/** What the overlay shows on top of the target app. */
sealed interface OverlayStage {
    /** Nothing on screen. */
    data object Closed : OverlayStage

    /** Only the small bubble; the user is opening the canvas or picking a pen in the other app. */
    data object Waiting : OverlayStage

    /** The bubble's actions, fanned out around it. */
    data object Menu : OverlayStage

    /** The user positions the drawing over the canvas. */
    data class Placing(
        val drawing: ProcessedDrawing,
        /** Where to begin, or null for the default place. */
        val placement: DrawingPlacement? = null,
        val palette: ColorPaletteConfiguration = ColorPaletteConfiguration(),
        val brush: BrushConfiguration? = null,
        val message: String? = null,
    ) : OverlayStage {
        val tools: List<ToolTarget> get() = ToolTarget.neededBy(drawing)
        val hasTools: Boolean get() = palette.size > 0 || brush != null
    }

    /** The user points at the other app's tools, one after another. */
    data class Capturing(
        val placing: Placing,
        val remaining: List<ToolTarget>,
        val captured: Map<ToolTarget, ScreenPoint> = emptyMap(),
    ) : OverlayStage

    /** The controls next to a run. [controls] is the top left corner of the control bar. */
    data class Drawing(val controls: ScreenPoint, val isStarted: Boolean) : OverlayStage
}

/** A control of the other app that DoodleFlow has to tap while drawing. */
sealed interface ToolTarget {
    data class Swatch(val color: InkColor) : ToolTarget
    data object ThinBrush : ToolTarget
    data object ThickBrush : ToolTarget

    companion object {
        /** Nothing to switch means nothing to ask for. */
        fun neededBy(drawing: ProcessedDrawing): List<ToolTarget> {
            val colors = drawing.paths.map { InkColor.of(it.colorIndex) }.distinct().sorted()
            val brushes = drawing.paths.distinctBy { it.brushSizeIndex }.size
            return buildList {
                if (colors.size > 1) addAll(colors.map(::Swatch))
                if (brushes > 1) {
                    add(ThinBrush)
                    add(ThickBrush)
                }
            }
        }

        /** Swatches in ink order. Colours the user skipped use the first captured one. */
        fun palette(captured: Map<ToolTarget, ScreenPoint>): ColorPaletteConfiguration {
            val swatches = captured.entries.mapNotNull { (target, point) -> (target as? Swatch)?.let { it.color to point } }.toMap()
            val last = swatches.keys.maxOrNull() ?: return ColorPaletteConfiguration()
            val fallback = swatches.getValue(swatches.keys.min())
            return ColorPaletteConfiguration(InkColor.entries.filter { it <= last }.map { swatches[it] ?: fallback })
        }

        fun brush(captured: Map<ToolTarget, ScreenPoint>): BrushConfiguration? {
            val thin = captured[ThinBrush] ?: return null
            val thick = captured[ThickBrush] ?: return null
            return if (thin == thick) null else BrushConfiguration(BrushTrack(thin, thick))
        }
    }
}
