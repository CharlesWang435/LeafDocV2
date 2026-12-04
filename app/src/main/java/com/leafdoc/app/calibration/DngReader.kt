package com.leafdoc.app.calibration

import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.max
import kotlin.math.min

/**
 * Minimal DNG decoder for the files Android's `DngCreator` writes: one uncompressed 16-bit
 * Bayer (CFA) image in strips. Produces linear sRGB at half resolution by 2 × 2 binning (no
 * demosaicing needed), which is plenty for calibration and the display image.
 *
 * Pipeline (roughly what leafcal gets from rawpy with `gamma=(1,1), use_camera_wb=True`):
 * black/white-level normalisation → white balance from AsShotNeutral → camera RGB to XYZ (D50)
 * with the ForwardMatrix → linear sRGB (D65, Bradford). Lens-shading opcodes are ignored: the
 * diffuser division removes vignetting anyway.
 */
object DngReader {

    class Decoded(val image: LinearImage, /** EXIF/TIFF orientation code (1 = normal). */ val orientation: Int)

    private const val TAG_NEW_SUBFILE_TYPE = 254
    private const val TAG_WIDTH = 256
    private const val TAG_HEIGHT = 257
    private const val TAG_BITS = 258
    private const val TAG_COMPRESSION = 259
    private const val TAG_PHOTOMETRIC = 262
    private const val TAG_STRIP_OFFSETS = 273
    private const val TAG_ORIENTATION = 274
    private const val TAG_SAMPLES = 277
    private const val TAG_ROWS_PER_STRIP = 278
    private const val TAG_SUB_IFDS = 330
    private const val TAG_CFA_REPEAT_DIM = 33421
    private const val TAG_CFA_PATTERN = 33422
    private const val TAG_BLACK_REPEAT_DIM = 50713
    private const val TAG_BLACK_LEVEL = 50714
    private const val TAG_WHITE_LEVEL = 50717
    private const val TAG_COLOR_MATRIX_1 = 50721
    private const val TAG_AS_SHOT_NEUTRAL = 50728
    private const val TAG_CALIB_ILLUM_1 = 50778
    private const val TAG_CALIB_ILLUM_2 = 50779
    private const val TAG_FORWARD_MATRIX_1 = 50964
    private const val TAG_FORWARD_MATRIX_2 = 50965
    private const val PHOTOMETRIC_CFA = 32803

    /** LeafStudio LEDs are 4000 K: interpolate dual-illuminant matrices at that temperature. */
    private const val SCENE_CCT = 4000.0

    /** Bradford-adapted XYZ(D50) → linear sRGB(D65). */
    private val XYZ_D50_TO_SRGB = doubleArrayOf(
        3.1338561, -1.6168667, -0.4906146,
        -0.9787684, 1.9161415, 0.0334540,
        0.0719453, -0.2289914, 1.4052427,
    )

    private class Ifd(val entries: Map<Int, DoubleArray>) {
        fun int(tag: Int): Int? = entries[tag]?.firstOrNull()?.toInt()
        fun arr(tag: Int): DoubleArray? = entries[tag]
    }

    fun read(file: File): Decoded = RandomAccessFile(file, "r").use { raf -> read(raf) }

    private fun read(raf: RandomAccessFile): Decoded {
        val head = ByteArray(8)
        raf.seek(0); raf.readFully(head)
        val order = when {
            head[0] == 'I'.code.toByte() && head[1] == 'I'.code.toByte() -> ByteOrder.LITTLE_ENDIAN
            head[0] == 'M'.code.toByte() && head[1] == 'M'.code.toByte() -> ByteOrder.BIG_ENDIAN
            else -> throw CalibrationException("not a DNG/TIFF file")
        }
        val hb = ByteBuffer.wrap(head).order(order)
        if (hb.getShort(2).toInt() != 42) throw CalibrationException("not a DNG/TIFF file")
        val ifd0Offset = hb.getInt(4).toLong() and 0xFFFFFFFFL

        val ifd0 = readIfd(raf, order, ifd0Offset)
        // Raw CFA image: IFD0 for DngCreator files, else the full-resolution SubIFD.
        val candidates = mutableListOf(ifd0)
        ifd0.arr(TAG_SUB_IFDS)?.forEach { candidates.add(readIfd(raf, order, it.toLong())) }
        val raw = candidates.firstOrNull {
            it.int(TAG_PHOTOMETRIC) == PHOTOMETRIC_CFA && (it.int(TAG_NEW_SUBFILE_TYPE) ?: 0) == 0
        } ?: throw CalibrationException("DNG has no raw CFA image")

        val width = raw.int(TAG_WIDTH) ?: throw CalibrationException("DNG: missing width")
        val height = raw.int(TAG_HEIGHT) ?: throw CalibrationException("DNG: missing height")
        if ((raw.int(TAG_BITS) ?: 16) != 16) throw CalibrationException("DNG: only 16-bit raw is supported")
        if ((raw.int(TAG_COMPRESSION) ?: 1) != 1) throw CalibrationException("DNG: compressed raw is not supported")
        if ((raw.int(TAG_SAMPLES) ?: 1) != 1) throw CalibrationException("DNG: expected one sample per pixel")
        val strips = raw.arr(TAG_STRIP_OFFSETS) ?: throw CalibrationException("DNG: tiled raw is not supported")
        val rowsPerStrip = raw.int(TAG_ROWS_PER_STRIP) ?: height

        val dim = raw.arr(TAG_CFA_REPEAT_DIM) ?: doubleArrayOf(2.0, 2.0)
        if (dim[0].toInt() != 2 || dim[1].toInt() != 2) throw CalibrationException("DNG: only 2×2 CFA patterns are supported")
        val pattern = (raw.arr(TAG_CFA_PATTERN) ?: throw CalibrationException("DNG: missing CFA pattern")).map { it.toInt() }

        // Colour tags live in IFD0 (they can also be repeated in the raw IFD).
        fun tag(t: Int) = raw.arr(t) ?: ifd0.arr(t)
        val white = (tag(TAG_WHITE_LEVEL)?.firstOrNull() ?: 65535.0)
        val blackDim = tag(TAG_BLACK_REPEAT_DIM)?.map { it.toInt() } ?: listOf(1, 1)
        val blackRaw = tag(TAG_BLACK_LEVEL) ?: doubleArrayOf(0.0)
        val black = DoubleArray(4) { i ->
            val cy = i / 2; val cx = i % 2
            val by = cy % max(1, blackDim[0]); val bx = cx % max(1, blackDim[1])
            blackRaw.getOrElse(by * max(1, blackDim[1]) + bx) { blackRaw[0] }
        }
        val neutral = tag(TAG_AS_SHOT_NEUTRAL) ?: doubleArrayOf(1.0, 1.0, 1.0)
        val gains = DoubleArray(3) { 1.0 / max(neutral.getOrElse(it) { 1.0 }, 1e-6) }
        val minGain = gains.min()
        for (i in 0 until 3) gains[i] /= minGain

        val camToSrgb = forwardMatrix(::tag)?.let { mul3(XYZ_D50_TO_SRGB, it) }
        val kind = InputKind.DNG

        val ow = width / 2; val oh = height / 2
        val n = ow * oh
        val r = FloatArray(n); val g = FloatArray(n); val b = FloatArray(n)
        val clipped = BooleanArray(n)
        val rowBytes = width * 2
        val rows = Array(2) { ByteArray(rowBytes) }
        val rowBufs = rows.map { ByteBuffer.wrap(it).order(order) }
        val acc = DoubleArray(3); val cnt = IntArray(3)
        for (oy in 0 until oh) {
            for (k in 0 until 2) {
                val y = oy * 2 + k
                val strip = y / rowsPerStrip
                raf.seek(strips[strip].toLong() + (y % rowsPerStrip).toLong() * rowBytes)
                raf.readFully(rows[k])
            }
            for (ox in 0 until ow) {
                acc.fill(0.0); cnt.fill(0)
                var clip = false
                for (cell in 0 until 4) {
                    val cy = cell / 2; val cx = cell % 2
                    val v = (rowBufs[cy].getShort((ox * 2 + cx) * 2).toInt() and 0xFFFF).toDouble()
                    val bl = black[cell]
                    if (v >= bl + 0.99 * (white - bl)) clip = true
                    val c = pattern[cell].coerceIn(0, 2)
                    acc[c] += (v - bl) / (white - bl)
                    cnt[c]++
                }
                val cam = DoubleArray(3) { if (cnt[it] > 0) acc[it] / cnt[it] * gains[it] else 0.0 }
                val o = oy * ow + ox
                if (camToSrgb != null) {
                    r[o] = max(0.0, camToSrgb[0] * cam[0] + camToSrgb[1] * cam[1] + camToSrgb[2] * cam[2]).toFloat()
                    g[o] = max(0.0, camToSrgb[3] * cam[0] + camToSrgb[4] * cam[1] + camToSrgb[5] * cam[2]).toFloat()
                    b[o] = max(0.0, camToSrgb[6] * cam[0] + camToSrgb[7] * cam[1] + camToSrgb[8] * cam[2]).toFloat()
                } else {
                    r[o] = max(0.0, cam[0]).toFloat(); g[o] = max(0.0, cam[1]).toFloat(); b[o] = max(0.0, cam[2]).toFloat()
                }
                clipped[o] = clip
            }
        }
        val orientation = ifd0.int(TAG_ORIENTATION) ?: raw.int(TAG_ORIENTATION) ?: 1
        return Decoded(LinearImage(ow, oh, r, g, b, clipped, kind), orientation)
    }

    /**
     * ForwardMatrix (white-balanced camera RGB → XYZ D50). With two calibration illuminants the
     * matrices are interpolated in mired at [SCENE_CCT], as the DNG spec does for the scene CCT.
     */
    private fun forwardMatrix(tag: (Int) -> DoubleArray?): DoubleArray? {
        val fm1 = tag(TAG_FORWARD_MATRIX_1)?.takeIf { it.size == 9 } ?: return null
        val fm2 = tag(TAG_FORWARD_MATRIX_2)?.takeIf { it.size == 9 } ?: return fm1
        val t1 = illuminantCct(tag(TAG_CALIB_ILLUM_1)?.firstOrNull()?.toInt())
        val t2 = illuminantCct(tag(TAG_CALIB_ILLUM_2)?.firstOrNull()?.toInt())
        if (t1 == null || t2 == null || t1 == t2) return fm1
        val m1 = 1 / t1; val m2 = 1 / t2; val m = 1 / SCENE_CCT
        val w = ((m - m2) / (m1 - m2)).coerceIn(0.0, 1.0)
        return DoubleArray(9) { fm1[it] * w + fm2[it] * (1 - w) }
    }

    /** CCT of the common EXIF LightSource codes used as DNG calibration illuminants. */
    private fun illuminantCct(code: Int?): Double? = when (code) {
        17, 3 -> 2856.0          // Standard light A / tungsten
        18 -> 4874.0             // B
        19 -> 6774.0             // C
        20 -> 5503.0             // D55
        21, 1 -> 6504.0          // D65 / daylight
        22 -> 7504.0             // D75
        23 -> 5003.0             // D50
        24 -> 3200.0             // ISO studio tungsten
        2, 14 -> 4230.0          // fluorescent / cool white fluorescent
        12 -> 6430.0             // daylight fluorescent
        13 -> 5000.0             // day white fluorescent
        15 -> 3450.0             // white fluorescent
        else -> null
    }

    private fun mul3(a: DoubleArray, b: DoubleArray) = DoubleArray(9) { i ->
        val r = i / 3; val c = i % 3
        a[r * 3] * b[c] + a[r * 3 + 1] * b[3 + c] + a[r * 3 + 2] * b[6 + c]
    }

    private fun readIfd(raf: RandomAccessFile, order: ByteOrder, offset: Long): Ifd {
        raf.seek(offset)
        val cntBytes = ByteArray(2); raf.readFully(cntBytes)
        val count = ByteBuffer.wrap(cntBytes).order(order).short.toInt() and 0xFFFF
        val buf = ByteArray(count * 12); raf.readFully(buf)
        val bb = ByteBuffer.wrap(buf).order(order)
        val entries = HashMap<Int, DoubleArray>()
        for (i in 0 until count) {
            val p = i * 12
            val tag = bb.getShort(p).toInt() and 0xFFFF
            val type = bb.getShort(p + 2).toInt() and 0xFFFF
            val n = bb.getInt(p + 4)
            val size = typeSize(type) ?: continue
            if (n <= 0 || n > 1_000_000) continue
            val total = size.toLong() * n
            val data: ByteBuffer = if (total <= 4) {
                ByteBuffer.wrap(buf, p + 8, 4).slice().order(order)
            } else {
                val off = bb.getInt(p + 8).toLong() and 0xFFFFFFFFL
                val bytes = ByteArray(total.toInt())
                val save = raf.filePointer
                raf.seek(off); raf.readFully(bytes); raf.seek(save)
                ByteBuffer.wrap(bytes).order(order)
            }
            entries[tag] = DoubleArray(n) { k -> readValue(data, type, k) }
        }
        return Ifd(entries)
    }

    private fun typeSize(type: Int): Int? = when (type) {
        1, 2, 6, 7 -> 1
        3, 8 -> 2
        4, 9, 11 -> 4
        5, 10, 12 -> 8
        else -> null
    }

    private fun readValue(d: ByteBuffer, type: Int, k: Int): Double = when (type) {
        1, 2, 7 -> (d.get(k).toInt() and 0xFF).toDouble()
        6 -> d.get(k).toDouble()
        3 -> (d.getShort(k * 2).toInt() and 0xFFFF).toDouble()
        8 -> d.getShort(k * 2).toDouble()
        4 -> (d.getInt(k * 4).toLong() and 0xFFFFFFFFL).toDouble()
        9 -> d.getInt(k * 4).toDouble()
        11 -> d.getFloat(k * 4).toDouble()
        5 -> {
            val num = d.getInt(k * 8).toLong() and 0xFFFFFFFFL
            val den = d.getInt(k * 8 + 4).toLong() and 0xFFFFFFFFL
            if (den == 0L) 0.0 else num.toDouble() / den
        }
        10 -> {
            val num = d.getInt(k * 8); val den = d.getInt(k * 8 + 4)
            if (den == 0) 0.0 else num.toDouble() / den
        }
        12 -> d.getDouble(k * 8)
        else -> 0.0
    }

}
