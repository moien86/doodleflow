package com.doodleflow.feature.creations

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.net.Uri
import com.doodleflow.core.common.file.ExchangeFiles
import com.doodleflow.core.designsystem.component.DrawingStroke
import com.doodleflow.core.model.ProcessedDrawing
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.IOException
import java.io.OutputStream
import javax.inject.Inject
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Writes drawings as PNG files on white. Black-and-white drawings contain these two colours and nothing in between. */
class DrawingExporter @Inject constructor(@ApplicationContext private val context: Context) {

    suspend fun saveTo(drawing: ProcessedDrawing, target: Uri) = withContext(Dispatchers.IO) {
        val stream = context.contentResolver.openOutputStream(target, "wt") ?: throw IOException("Cannot open $target")
        stream.use { writePng(drawing, it) }
    }

    /** Returns a content uri other apps can be granted access to. */
    suspend fun shareable(drawing: ProcessedDrawing, name: String): Uri = withContext(Dispatchers.IO) {
        val file = ExchangeFiles.create(context, "share", fileName(name))
        file.outputStream().use { writePng(drawing, it) }
        ExchangeFiles.uriFor(context, file)
    }

    private fun writePng(drawing: ProcessedDrawing, out: OutputStream) {
        val bitmap = render(drawing)
        try {
            if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)) throw IOException("PNG encoding failed")
        } finally {
            bitmap.recycle()
        }
    }

    internal fun render(drawing: ProcessedDrawing): Bitmap {
        val ratio = drawing.aspectRatio
        val width = if (ratio >= 1) SIDE_PX.toFloat() else SIDE_PX * ratio
        val height = width / ratio
        val bitmap = Bitmap.createBitmap(
            (width + 2 * MARGIN_PX).roundToInt(),
            (height + 2 * MARGIN_PX).roundToInt(),
            Bitmap.Config.ARGB_8888,
        )
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.WHITE)
        canvas.translate(MARGIN_PX, MARGIN_PX)
        val paint = Paint().apply {
            isAntiAlias = !drawing.isBlackAndWhite
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        for (stroke in drawing.paths) {
            paint.color = DrawingStroke.color(drawing, stroke)
            paint.strokeWidth = DrawingStroke.width(drawing, stroke, SIDE_PX.toFloat())
            // Same midpoint smoothing as the on-screen preview.
            val path = Path()
            val points = stroke.points.map { it.x * width to it.y * height }
            path.moveTo(points[0].first, points[0].second)
            for (i in 1 until points.lastIndex) {
                val (x, y) = points[i]
                val (nextX, nextY) = points[i + 1]
                path.quadTo(x, y, (x + nextX) / 2, (y + nextY) / 2)
            }
            path.lineTo(points.last().first, points.last().second)
            canvas.drawPath(path, paint)
        }
        return bitmap
    }

    companion object {
        private const val SIDE_PX = 2048
        private const val MARGIN_PX = 96f

        /** [name] without characters that file systems reject. */
        fun fileName(name: String): String =
            name.replace(Regex("[^\\p{L}\\p{N} _-]"), "").trim().ifEmpty { "drawing" } + ".png"
    }
}
