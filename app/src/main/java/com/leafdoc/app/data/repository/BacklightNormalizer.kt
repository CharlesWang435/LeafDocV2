package com.leafdoc.app.data.repository

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import kotlin.math.roundToInt

/**
 * White-reference correction for LeafDoc lightbox images, applied to the copy sent to the model
 * (the stored photo is never changed).
 *
 * Every lightbox photo keeps a strip of bare backlight panel at the bottom of the frame. As the
 * battery drains the LEDs dim; with exposure locked, the whole image gets darker and the model
 * would see a different leaf color for the same leaf. Scaling each channel so the bare strip
 * reaches a fixed level cancels that drift (and any color cast of the lamp), so the model sees
 * the leaf's transmittance on the same scale every time.
 *
 * The correction is skipped, with the reason recorded, when the strip can't be trusted: clipped
 * (overexposed), too dark, or not clearly brighter than the leaf in the center (covered by leaf).
 */
object BacklightNormalizer {

    /** Bare backlight strip, as fractions of the upright image: x0, y0, x1, y1. Same as analyze_pilot.py. */
    val STRIP = floatArrayOf(0.20f, 0.86f, 0.80f, 0.94f)
    /** Leaf area in the center of the frame, used only for the "strip is covered" check. */
    private val CENTER = floatArrayOf(0.30f, 0.30f, 0.70f, 0.70f)

    /** Level (0-255) the bare backlight is scaled to in each channel. */
    const val TARGET = 230.0
    private const val CLIP_LEVEL = 250
    private const val MAX_CLIPPED_FRACTION = 0.02
    private const val MIN_STRIP_LEVEL = 40.0
    private const val MIN_STRIP_OVER_CENTER = 1.15
    private const val MIN_GAIN = 0.5
    private const val MAX_GAIN = 3.0

    data class Result(
        val applied: Boolean,
        val reason: String,
        val stripMeanRgb: List<Double>,
        val centerMeanRgb: List<Double>,
        val clippedFraction: Double,
        val gainsRgb: List<Double>
    ) {
        fun summary(): String = if (applied) {
            "Backlight normalized: bare strip RGB ${fmt(stripMeanRgb)} scaled to ${TARGET.toInt()} " +
                "(gains ${gainsRgb.joinToString("/") { "%.2f".format(it) }})"
        } else "Backlight normalization not applied: $reason"

        private fun fmt(v: List<Double>) = v.joinToString("/") { it.roundToInt().toString() }
    }

    private class Stats(val mean: DoubleArray, val clipped: Double)

    private fun sample(bmp: Bitmap, box: FloatArray): Stats {
        val x0 = (box[0] * bmp.width).toInt().coerceIn(0, bmp.width - 1)
        val x1 = (box[2] * bmp.width).toInt().coerceIn(x0 + 1, bmp.width)
        val y0 = (box[1] * bmp.height).toInt().coerceIn(0, bmp.height - 1)
        val y1 = (box[3] * bmp.height).toInt().coerceIn(y0 + 1, bmp.height)
        val step = maxOf(1, minOf(x1 - x0, y1 - y0) / 60)
        var r = 0.0; var g = 0.0; var b = 0.0
        var n = 0; var clipped = 0
        val row = IntArray(x1 - x0)
        var y = y0
        while (y < y1) {
            bmp.getPixels(row, 0, row.size, x0, y, row.size, 1)
            var i = 0
            while (i < row.size) {
                val p = row[i]
                val pr = (p shr 16) and 0xFF; val pg = (p shr 8) and 0xFF; val pb = p and 0xFF
                r += pr; g += pg; b += pb; n++
                if (pr >= CLIP_LEVEL || pg >= CLIP_LEVEL || pb >= CLIP_LEVEL) clipped++
                i += step
            }
            y += step
        }
        if (n == 0) return Stats(doubleArrayOf(0.0, 0.0, 0.0), 0.0)
        return Stats(doubleArrayOf(r / n, g / n, b / n), clipped.toDouble() / n)
    }

    private fun luma(c: DoubleArray) = 0.299 * c[0] + 0.587 * c[1] + 0.114 * c[2]

    /** Measures the strip and, if it is usable, returns a corrected copy. [source] is not recycled. */
    fun normalize(source: Bitmap): Pair<Bitmap?, Result> {
        val strip = sample(source, STRIP)
        val center = sample(source, CENTER)
        val stripList = strip.mean.toList()
        val centerList = center.mean.toList()

        fun skip(reason: String) =
            null to Result(false, reason, stripList, centerList, strip.clipped, listOf(1.0, 1.0, 1.0))

        if (strip.clipped > MAX_CLIPPED_FRACTION) {
            return skip("backlight strip is overexposed (%.0f%% clipped); lower ISO or shutter".format(strip.clipped * 100))
        }
        if (strip.mean.any { it < MIN_STRIP_LEVEL }) return skip("backlight strip is too dark")
        if (luma(strip.mean) < MIN_STRIP_OVER_CENTER * luma(center.mean)) {
            return skip("bottom strip is not clearly brighter than the leaf (covered by leaf or box wall?)")
        }

        val gains = strip.mean.map { (TARGET / it).coerceIn(MIN_GAIN, MAX_GAIN) }
        val out = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
        val paint = Paint(Paint.FILTER_BITMAP_FLAG).apply {
            colorFilter = ColorMatrixColorFilter(ColorMatrix().apply {
                setScale(gains[0].toFloat(), gains[1].toFloat(), gains[2].toFloat(), 1f)
            })
        }
        Canvas(out).drawBitmap(source, 0f, 0f, paint)
        return out to Result(true, "ok", stripList, centerList, strip.clipped, gains)
    }
}
