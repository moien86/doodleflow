package com.doodleflow.core.database.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey
import com.doodleflow.core.model.ScreenPoint

/**
 * The single stored [com.doodleflow.core.model.OverlayCalibration]. Whether it still fits the display is derived
 * from the screen columns, never stored. The brush columns are all null when no brush slider was captured.
 */
@Entity(tableName = "calibration")
data class CalibrationEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: Int = CALIBRATION_ID,

    @ColumnInfo(name = "screen_width_px")
    val screenWidthPx: Int,

    @ColumnInfo(name = "screen_height_px")
    val screenHeightPx: Int,

    @ColumnInfo(name = "screen_density_dpi")
    val screenDensityDpi: Int,

    @ColumnInfo(name = "canvas_left")
    val canvasLeft: Int,

    @ColumnInfo(name = "canvas_top")
    val canvasTop: Int,

    @ColumnInfo(name = "canvas_right")
    val canvasRight: Int,

    @ColumnInfo(name = "canvas_bottom")
    val canvasBottom: Int,

    /** Swatch tap targets in on-screen order; index position is the colour contract. */
    @ColumnInfo(name = "palette_points")
    val palettePoints: List<ScreenPoint>,

    @ColumnInfo(name = "brush_start_x")
    val brushStartX: Float?,

    @ColumnInfo(name = "brush_start_y")
    val brushStartY: Float?,

    @ColumnInfo(name = "brush_end_x")
    val brushEndX: Float?,

    @ColumnInfo(name = "brush_end_y")
    val brushEndY: Float?,



    @ColumnInfo(name = "calibrated_at_millis")
    val calibratedAtMillis: Long,
) {
    companion object {
        const val CALIBRATION_ID: Int = 0
    }
}
