package com.leafdoc.app.calibration

import kotlin.math.pow

/**
 * Planar linear-RGB image, values nominally 0..1 (diffuser-relative after calibration).
 * Pure JVM type: no Android dependencies so the calibration core runs in unit tests.
 */
class LinearImage(
    val width: Int,
    val height: Int,
    val r: FloatArray,
    val g: FloatArray,
    val b: FloatArray,
    /** A channel was at the sensor/encoding maximum at this pixel. */
    val clipped: BooleanArray,
    val kind: InputKind,
) {
    init {
        val n = width * height
        require(r.size == n && g.size == n && b.size == n && clipped.size == n) { "plane size mismatch" }
    }

    val size: Int get() = width * height

    fun luminance(): FloatArray = ColorMath.luminance(r, g, b)

    /**
     * Area-downsampled copy whose long side is at most [maxLongSide] (this image if already
     * small enough). A pixel is clipped when at least half of its source pixels were.
     */
    fun downsampled(maxLongSide: Int): LinearImage {
        val long = maxOf(width, height)
        if (long <= maxLongSide) return this
        val s = maxLongSide.toDouble() / long
        val nw = maxOf(1, Math.round(width * s).toInt())
        val nh = maxOf(1, Math.round(height * s).toInt())
        val clipF = FloatArray(size) { if (clipped[it]) 1f else 0f }
        val clipSmall = ImageOps.resizeArea(clipF, width, height, nw, nh)
        return LinearImage(
            nw, nh,
            ImageOps.resizeArea(r, width, height, nw, nh),
            ImageOps.resizeArea(g, width, height, nw, nh),
            ImageOps.resizeArea(b, width, height, nw, nh),
            BooleanArray(nw * nh) { clipSmall[it] >= 0.5f },
            kind,
        )
    }

    companion object {
        fun blank(width: Int, height: Int, kind: InputKind) = LinearImage(
            width, height, FloatArray(width * height), FloatArray(width * height),
            FloatArray(width * height), BooleanArray(width * height), kind
        )
    }
}

enum class InputKind(val label: String) {
    DNG("DNG (linear)"),
    SRGB("JPEG/PNG/TIFF (approx. linear)"),
}

object ColorMath {
    fun srgbToLinear(x: Float): Float =
        if (x <= 0.04045f) x / 12.92f else ((x + 0.055f) / 1.055f).toDouble().pow(2.4).toFloat()

    fun linearToSrgb(v: Float): Float {
        val x = v.coerceIn(0f, 1f)
        return if (x <= 0.0031308f) 12.92f * x else (1.055 * x.toDouble().pow(1 / 2.4) - 0.055).toFloat()
    }

    /** 8-bit sRGB code value → linear, as a lookup table. */
    val SRGB8_TO_LINEAR: FloatArray = FloatArray(256) { srgbToLinear(it / 255f) }

    /** Linear 0..1 → 8-bit sRGB code, through a 4096-entry table (plenty for display output). */
    private val LINEAR_TO_SRGB8: IntArray = IntArray(4097) {
        (linearToSrgb(it / 4096f) * 255f + 0.5f).toInt().coerceIn(0, 255)
    }

    fun linearToSrgb8(v: Float): Int {
        val i = (v.coerceIn(0f, 1f) * 4096f + 0.5f).toInt()
        return LINEAR_TO_SRGB8[i]
    }

    fun luminance(r: Float, g: Float, b: Float): Float = 0.2126f * r + 0.7152f * g + 0.0722f * b

    fun luminance(r: FloatArray, g: FloatArray, b: FloatArray): FloatArray =
        FloatArray(r.size) { luminance(r[it], g[it], b[it]) }

    /** leafcal marks 8-bit pixels at or above 253 in any channel as clipped (maxval - 2). */
    const val SRGB8_CLIP_CODE = 253
}

/**
 * Builds a downsampled [LinearImage] from 8-bit sRGB pixels (e.g. a decoded JPEG), one row at a
 * time, so a 12–50 MP capture never needs a full-size float copy. Averaging is done in linear
 * light (box filter); a target pixel is marked clipped when at least half of its source pixels
 * were clipped, which matches leafcal's nearest-neighbour resize of the clip mask on average.
 */
object SrgbDownsampler {
    fun interface RowReader {
        /** Fills [out] (length = source width) with ARGB pixels of source row [y]. */
        fun read(y: Int, out: IntArray)
    }

    fun downsample(srcW: Int, srcH: Int, maxLongSide: Int, reader: RowReader): LinearImage {
        val scale = minOf(1.0, maxLongSide.toDouble() / maxOf(srcW, srcH))
        val dw = maxOf(1, Math.round(srcW * scale).toInt())
        val dh = maxOf(1, Math.round(srcH * scale).toInt())
        val n = dw * dh
        val r = FloatArray(n); val g = FloatArray(n); val b = FloatArray(n)
        val clipCount = FloatArray(n); val weight = FloatArray(n)
        // Integer source→target column map (box filter with nearest assignment of each source
        // pixel). Good enough at the downscale factors used (≥ 1).
        val colMap = IntArray(srcW) { minOf(dw - 1, (it * dw.toLong() / srcW).toInt()) }
        val row = IntArray(srcW)
        val lut = ColorMath.SRGB8_TO_LINEAR
        val clipCode = ColorMath.SRGB8_CLIP_CODE
        for (y in 0 until srcH) {
            reader.read(y, row)
            val ty = minOf(dh - 1, (y * dh.toLong() / srcH).toInt())
            val base = ty * dw
            for (x in 0 until srcW) {
                val p = row[x]
                val ri = (p shr 16) and 0xFF; val gi = (p shr 8) and 0xFF; val bi = p and 0xFF
                val i = base + colMap[x]
                r[i] += lut[ri]; g[i] += lut[gi]; b[i] += lut[bi]
                if (ri >= clipCode || gi >= clipCode || bi >= clipCode) clipCount[i] += 1f
                weight[i] += 1f
            }
        }
        val clipped = BooleanArray(n)
        for (i in 0 until n) {
            val w = weight[i]
            if (w > 0f) { r[i] /= w; g[i] /= w; b[i] /= w; clipped[i] = clipCount[i] * 2f >= w }
        }
        return LinearImage(dw, dh, r, g, b, clipped, InputKind.SRGB)
    }
}
