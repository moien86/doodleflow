package com.doodleflow.core.database.mapper

import com.doodleflow.core.database.entity.CalibrationEntity
import com.doodleflow.core.model.BrushConfiguration
import com.doodleflow.core.model.BrushTrack
import com.doodleflow.core.model.CanvasBounds
import com.doodleflow.core.model.ColorPaletteConfiguration
import com.doodleflow.core.model.OverlayCalibration
import com.doodleflow.core.model.ScreenMetrics
import com.doodleflow.core.model.ScreenPoint

fun CalibrationEntity.toDomain(): OverlayCalibration = OverlayCalibration(
    screen = ScreenMetrics(screenWidthPx, screenHeightPx, screenDensityDpi),
    canvas = CanvasBounds(canvasLeft, canvasTop, canvasRight, canvasBottom),
    palette = ColorPaletteConfiguration(palettePoints),
    brush = brushTrack()?.let { BrushConfiguration(it) },
    calibratedAtMillis = calibratedAtMillis,
)

private fun CalibrationEntity.brushTrack(): BrushTrack? {
    return BrushTrack(
        ScreenPoint(brushStartX ?: return null, brushStartY ?: return null),
        ScreenPoint(brushEndX ?: return null, brushEndY ?: return null),
    )
}

fun OverlayCalibration.toEntity(): CalibrationEntity = CalibrationEntity(
    screenWidthPx = screen.widthPx,
    screenHeightPx = screen.heightPx,
    screenDensityDpi = screen.densityDpi,
    canvasLeft = canvas.left,
    canvasTop = canvas.top,
    canvasRight = canvas.right,
    canvasBottom = canvas.bottom,
    palettePoints = palette.colorLocations,
    brushStartX = brush?.track?.start?.xPx,
    brushStartY = brush?.track?.start?.yPx,
    brushEndX = brush?.track?.end?.xPx,
    brushEndY = brush?.track?.end?.yPx,
    calibratedAtMillis = calibratedAtMillis,
)
