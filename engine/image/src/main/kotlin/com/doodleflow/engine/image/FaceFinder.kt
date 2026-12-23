package com.doodleflow.engine.image

import android.graphics.Bitmap
import android.graphics.PointF
import android.media.FaceDetector
import javax.inject.Inject

/** Finds faces with the detector built into Android, on the phone and without a model to download. */
internal class FaceFinder @Inject constructor() {

    /** Areas around faces that look at the camera, in pixels of [image]. Empty when there are none. */
    fun find(image: PixelImage): List<FocusArea> {
        val scale = minOf(1f, SEARCH_SIDE_PX.toFloat() / maxOf(image.width, image.height))
        // The detector only accepts an even width and this pixel format.
        val width = (image.width * scale).toInt() / 2 * 2
        val height = (image.height * scale).toInt()
        if (width < MIN_SIDE_PX || height < MIN_SIDE_PX) return emptyList()
        val pixels = IntArray(width * height) { i ->
            image.argb[(i / width / scale).toInt().coerceAtMost(image.height - 1) * image.width +
                (i % width / scale).toInt().coerceAtMost(image.width - 1)]
        }
        val bitmap = Bitmap.createBitmap(pixels, width, height, Bitmap.Config.RGB_565)
        val faces = arrayOfNulls<FaceDetector.Face>(MAX_FACES)
        val count = FaceDetector(width, height, MAX_FACES).findFaces(bitmap, faces)
        bitmap.recycle()
        return faces.take(count).filterNotNull().filter { it.confidence() >= FaceDetector.Face.CONFIDENCE_THRESHOLD }.map { face ->
            val eyes = PointF().also(face::getMidPoint)
            val gap = face.eyesDistance() / scale
            // From the hairline to the chin; the detector reports the point between the eyes.
            FocusArea(eyes.x / scale, eyes.y / scale + 0.45f * gap, 1.7f * gap)
        }
    }

    private companion object {
        const val SEARCH_SIDE_PX = 480
        const val MIN_SIDE_PX = 64
        const val MAX_FACES = 8
    }
}
