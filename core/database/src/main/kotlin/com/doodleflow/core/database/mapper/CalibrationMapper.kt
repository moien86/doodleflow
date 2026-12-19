package com.doodleflow.core.database.mapper

import com.doodleflow.core.database.entity.CalibrationEntity
import com.doodleflow.core.model.BrushConfiguration
import com.doodleflow.core.model.BrushTrack
import com.doodleflow.core.model.CanvasBounds
import com.doodleflow.core.model.CanvasConfiguration
import com.doodleflow.core.model.ColorPaletteConfiguration
import com.doodleflow.core.model.OverlayCalibration
import com.doodleflow.core.model.ScreenMetrics
import com.doodleflow.core.model.ScreenPoint

/**
 * Calibration row <-> [OverlayCalibration]. The row stores screen pixels and geometry; validity is never
 * persisted and is recomputed by the domain (`isValidFor` / `liesWithinScreen`), so a stored calibration can
 * only ever be judged against the live screen configuration and is implicitly invalidated when that changes.
 */
fun CalibrationEntity.toDomain(): OverlayCalibration = OverlayCalibration(
    screen = ScreenMetrics(screenWidthPx, screenHeightPx, screenDensityDpi),
    canvas = CanvasConfiguration(CanvasBounds(canvasLeft, canvasTop, canvasRight, canvasBottom)),
    palette = ColorPaletteConfiguration(palettePoints),
    brush = BrushConfiguration(
        track = BrushTrack(ScreenPoint(brushStartX, brushStartY), ScreenPoint(brushEndX, brushEndY)),
        minSizeIndex = brushMinSizeIndex,
        maxSizeIndex = brushMaxSizeIndex,
    ),
    calibratedAtMillis = calibratedAtMillis,
)

fun OverlayCalibration.toEntity(): CalibrationEntity = CalibrationEntity(
    screenWidthPx = screen.widthPx,
    screenHeightPx = screen.heightPx,
    screenDensityDpi = screen.densityDpi,
    canvasLeft = canvas.bounds.left,
    canvasTop = canvas.bounds.top,
    canvasRight = canvas.bounds.right,
    canvasBottom = canvas.bounds.bottom,
    palettePoints = palette.colorLocations,
    brushStartX = brush.track.start.xPx,
    brushStartY = brush.track.start.yPx,
    brushEndX = brush.track.end.xPx,
    brushEndY = brush.track.end.yPx,
    brushMinSizeIndex = brush.minSizeIndex,
    brushMaxSizeIndex = brush.maxSizeIndex,
    calibratedAtMillis = calibratedAtMillis,
)
