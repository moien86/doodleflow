package com.doodleflow.core.database

import androidx.room.TypeConverter
import com.doodleflow.core.model.ScreenPoint

/**
 * Room type converters for the calibration table's custom column types.
 *
 * [ScreenPoint] lists are serialised as a compact, locale-independent `x,y` string (points separated by
 * `;`). Coordinates are written with [Float.toString] so they round-trip exactly through [Float.valueOf];
 * this preserves on-screen order, which is the colour contract in
 * [com.doodleflow.core.model.ColorPaletteConfiguration]. An empty or malformed value decodes to an empty
 * list; the model layer rejects an empty palette, so a corrupt row surfaces at load rather than silently
 * mis-mapping colours.
 */
class DatabaseConverters {

    @TypeConverter
    fun screenPointsToString(points: List<ScreenPoint>?): String =
        points?.joinToString(separator = ";") { "${it.xPx},${it.yPx}" } ?: ""

    @TypeConverter
    fun stringToScreenPoints(raw: String?): List<ScreenPoint> {
        if (raw.isNullOrEmpty()) return emptyList()
        return raw.split(";").mapNotNull { token ->
            val parts = token.split(",")
            if (parts.size != 2) return@mapNotNull null
            val x = parts[0].toFloatOrNull() ?: return@mapNotNull null
            val y = parts[1].toFloatOrNull() ?: return@mapNotNull null
            ScreenPoint(x, y)
        }
    }
}
