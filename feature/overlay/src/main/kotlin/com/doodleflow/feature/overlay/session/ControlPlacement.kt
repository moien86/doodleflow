package com.doodleflow.feature.overlay.session

import com.doodleflow.core.model.CanvasBounds
import com.doodleflow.core.model.OverlayCalibration
import com.doodleflow.core.model.ScreenPoint

/**
 * Finds room for the run controls. Injected touches land on whatever window is on top, so the controls must
 * never cover the canvas or a tool: DoodleFlow would press its own buttons.
 */
internal object ControlPlacement {
    const val WIDTH_DP = 232
    const val HEIGHT_DP = 60
    private const val SIDE_MARGIN_DP = 8

    /** Clear of status and navigation bars. */
    private const val EDGE_MARGIN_DP = 52

    /** Top left corner for the controls, or null when nothing is free. */
    fun find(calibration: OverlayCalibration): ScreenPoint? {
        val screen = calibration.screen
        val density = screen.densityDpi / 160f
        val width = WIDTH_DP * density
        val height = HEIGHT_DP * density
        val side = SIDE_MARGIN_DP * density
        val edge = EDGE_MARGIN_DP * density
        val right = screen.widthPx - width - side
        val bottom = screen.heightPx - height - edge
        if (right < 0 || bottom < edge) return null
        // Every point a run may tap, so also the sizes between the two ends of the brush slider.
        val tools = calibration.palette.colorLocations + calibration.brush?.let { brush ->
            (brush.minSizeIndex..brush.maxSizeIndex).map(brush::pointFor)
        }.orEmpty()
        // The screen edges first; right next to the canvas when a toolbar occupies them.
        return listOf(edge, bottom, calibration.canvas.top - height - side, calibration.canvas.bottom + side)
            .filter { it in edge..bottom }
            .flatMap { y -> listOf(right / 2, side, right).map { x -> ScreenPoint(x.coerceAtLeast(0f), y) } }
            .firstOrNull { corner ->
                !overlaps(corner, width, height, calibration.canvas) && tools.none { tool ->
                    tool.xPx in (corner.xPx - side)..(corner.xPx + width + side) &&
                        tool.yPx in (corner.yPx - side)..(corner.yPx + height + side)
                }
            }
    }

    private fun overlaps(corner: ScreenPoint, width: Float, height: Float, canvas: CanvasBounds): Boolean =
        corner.xPx < canvas.right && corner.xPx + width > canvas.left &&
            corner.yPx < canvas.bottom && corner.yPx + height > canvas.top
}
