package com.doodleflow.engine.image

import android.content.ContentResolver
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import androidx.annotation.RequiresApi
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.IOException
import javax.inject.Inject
import kotlin.math.roundToInt

/** Reads a photo, upright and scaled so its longest side is at most the requested size. */
internal class PhotoDecoder @Inject constructor(@ApplicationContext context: Context) {
    private val resolver: ContentResolver = context.contentResolver

    @Throws(IOException::class)
    fun decode(uri: Uri, maxSidePx: Int): PixelImage {
        val decoded = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) decodeModern(uri, maxSidePx) else decodeLegacy(uri, maxSidePx)
        val scale = maxSidePx.toFloat() / maxOf(decoded.width, decoded.height)
        val bitmap = Bitmap.createScaledBitmap(
            decoded,
            (decoded.width * scale).roundToInt().coerceAtLeast(MIN_SIDE_PX),
            (decoded.height * scale).roundToInt().coerceAtLeast(MIN_SIDE_PX),
            true,
        )
        val pixels = IntArray(bitmap.width * bitmap.height)
        bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        flattenOnWhite(pixels)
        return PixelImage(bitmap.width, bitmap.height, pixels)
    }

    @RequiresApi(Build.VERSION_CODES.P)
    private fun decodeModern(uri: Uri, maxSidePx: Int): Bitmap =
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(resolver, uri)) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            decoder.setTargetSampleSize(sampleSize(info.size.width, info.size.height, maxSidePx))
        }

    private fun decodeLegacy(uri: Uri, maxSidePx: Int): Bitmap {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        open(uri).use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) throw IOException("not an image")
        val options = BitmapFactory.Options().apply {
            inSampleSize = sampleSize(bounds.outWidth, bounds.outHeight, maxSidePx)
        }
        val bitmap = open(uri).use { BitmapFactory.decodeStream(it, null, options) } ?: throw IOException("cannot decode")
        val rotation = when (
            open(uri).use { ExifInterface(it) }.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
        ) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90f
            ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            ExifInterface.ORIENTATION_ROTATE_270 -> 270f
            else -> return bitmap
        }
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, Matrix().apply { postRotate(rotation) }, true)
    }

    private fun open(uri: Uri) = resolver.openInputStream(uri) ?: throw IOException("cannot open $uri")

    private fun sampleSize(width: Int, height: Int, maxSidePx: Int): Int {
        var sample = 1
        while (maxOf(width, height) / (sample * 2) >= maxSidePx) sample *= 2
        return sample
    }

    /** Transparent PNG areas would otherwise read as solid black. */
    private fun flattenOnWhite(pixels: IntArray) {
        for (i in pixels.indices) {
            val p = pixels[i]
            val alpha = p ushr 24
            if (alpha == 0xFF) continue
            fun over(channel: Int) = (channel * alpha + 0xFF * (0xFF - alpha)) / 0xFF
            pixels[i] = (0xFF shl 24) or (over(p shr 16 and 0xFF) shl 16) or (over(p shr 8 and 0xFF) shl 8) or over(p and 0xFF)
        }
    }

    private companion object {
        const val MIN_SIDE_PX = 8
    }
}
