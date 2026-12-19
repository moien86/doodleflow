package com.doodleflow.core.database.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey
import com.doodleflow.core.model.ScreenPoint

/**
 * Room row for the single active overlay calibration ([com.doodleflow.core.model.OverlayCalibration]).
 *
 * One row only ([CALIBRATION_ID] is always `0`); saving a new calibration replaces it. Every coordinate is
 * a screen pixel tied to the persisted screen metrics ([screenWidthPx]/[screenHeightPx]/[screenDensityDpi]),
 * which is exactly what `OverlayCalibration.isValidFor(currentScreen)` compares against: when the display
 * configuration changes the stored row no longer matches and the calibration is treated as invalid.
 * Validity is therefore *derived*, never stored, so a saved calibration can never claim to be valid by
 * itself. The palette is a screen-ordered list of points kept intact by [com.doodleflow.core.database.DatabaseConverters].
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
    val brushStartX: Float,

    @ColumnInfo(name = "brush_start_y")
    val brushStartY: Float,

    @ColumnInfo(name = "brush_end_x")
    val brushEndX: Float,

    @ColumnInfo(name = "brush_end_y")
    val brushEndY: Float,

    @ColumnInfo(name = "brush_min_size_index")
    val brushMinSizeIndex: Int,

    @ColumnInfo(name = "brush_max_size_index")
    val brushMaxSizeIndex: Int,

    @ColumnInfo(name = "calibrated_at_millis")
    val calibratedAtMillis: Long,
) {
    companion object {
        const val CALIBRATION_ID: Int = 0
    }
}
