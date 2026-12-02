package com.leafdoc.app.ui.results

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Matrix
import androidx.exifinterface.media.ExifInterface
import timber.log.Timber

/**
 * Measures the mean color of the photo inside the model's marked areas, so the Results screen can
 * show what each area actually looks like. Boxes use the model's convention:
 * [ymin, xmin, ymax, xmax], 0–1000, relative to the upright image.
 */
object RegionColorSampler {

    private const val MAX_SIDE = 800

    fun meanColors(path: String, boxes: List<List<Int>>): List<Int> {
        val bmp = decodeUpright(path) ?: return emptyList()
        return try {
            boxes.map { b -> meanColor(bmp, b) }
        } finally {
            bmp.recycle()
        }
    }

    private fun meanColor(bmp: Bitmap, box: List<Int>): Int {
        if (box.size != 4) return Color.GRAY
        val x0 = (box[1] / 1000f * bmp.width).toInt().coerceIn(0, bmp.width - 1)
        val y0 = (box[0] / 1000f * bmp.height).toInt().coerceIn(0, bmp.height - 1)
        val x1 = (box[3] / 1000f * bmp.width).toInt().coerceIn(x0 + 1, bmp.width)
        val y1 = (box[2] / 1000f * bmp.height).toInt().coerceIn(y0 + 1, bmp.height)
        val w = x1 - x0
        val h = y1 - y0
        val pixels = IntArray(w * h)
        bmp.getPixels(pixels, 0, w, x0, y0, w, h)
        var r = 0L; var g = 0L; var b = 0L
        for (p in pixels) { r += Color.red(p); g += Color.green(p); b += Color.blue(p) }
        val n = pixels.size.coerceAtLeast(1)
        return Color.rgb((r / n).toInt(), (g / n).toInt(), (b / n).toInt())
    }

    private fun decodeUpright(path: String): Bitmap? = try {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, bounds)
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= MAX_SIDE) sample *= 2
        val bmp = BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = sample })
        bmp?.let { rotateForExif(path, it) }
    } catch (e: Exception) {
        Timber.w(e, "Could not sample region colors")
        null
    }

    private fun rotateForExif(path: String, bmp: Bitmap): Bitmap {
        val degrees = try {
            when (ExifInterface(path).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                else -> 0f
            }
        } catch (e: Exception) { 0f }
        if (degrees == 0f) return bmp
        val rotated = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, Matrix().apply { postRotate(degrees) }, true)
        if (rotated != bmp) bmp.recycle()
        return rotated
    }
}
