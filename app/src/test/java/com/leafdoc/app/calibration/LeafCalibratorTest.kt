package com.leafdoc.app.calibration

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

/**
 * Synthetic end-to-end tests mirroring tools/leafcal/test_leafcal.py: photos of a known leaf on
 * an unevenly lit, colour-cast diffuser (as different phones would see it), checked against the
 * truth. The scene is the Python one at half size (2000 × 1500, 0.1 mm/px) to keep the test
 * heap small; photos go through 8-bit sRGB like a phone JPEG.
 */
class LeafCalibratorTest {

    private val w = 2000
    private val h = 1500
    private val mmPerPx = 0.1                         // window 145 × 135 mm -> 1450 × 1350 px
    private val leafT = doubleArrayOf(0.08, 0.35, 0.04)   // true leaf transmittance (R, G, B)
    private val veinT = doubleArrayOf(0.20, 0.55, 0.10)
    private val ellA = 500.0
    private val ellB = 325.0
    private val veinHalf = 6

    /** 8-bit sRGB photo: dark walls, lit window with vignetting and a colour cast, leaf in the middle. */
    private fun makeScene(
        gain: Double,
        cast: DoubleArray = doubleArrayOf(1.0, 0.93, 0.78),
        vignette: Double = 0.35,
        leaf: Boolean = true,
        seed: Long = 0,
    ): IntArray {
        val rng = java.util.Random(seed)
        val wx = (145 / mmPerPx).toInt(); val wy = (135 / mmPerPx).toInt()
        val x0 = (w - wx) / 2; val y0 = (h - wy) / 2
        val out = IntArray(w * h)
        val ch = DoubleArray(3)
        for (y in 0 until h) for (x in 0 until w) {
            val inWin = x >= x0 && x < x0 + wx && y >= y0 && y < y0 + wy
            if (inWin) {
                val u = (x - w / 2.0) / (w / 2.0); val v = (y - h / 2.0) / (h / 2.0)
                val light = gain * (1 - vignette * (u * u + v * v)) * (1 + 0.04 * sin(x / 200.0))
                var t = doubleArrayOf(1.0, 1.0, 1.0)
                if (leaf) {
                    val ex = (x - w / 2.0) / ellA; val ey = (y - h / 2.0) / ellB
                    if (ex * ex + ey * ey < 1) t = if (abs(y - h / 2) < veinHalf) veinT else leafT
                }
                for (c in 0 until 3) ch[c] = light * cast[c] * t[c]
            } else {
                ch.fill(0.008)
            }
            var p = 0xFF shl 24
            for (c in 0 until 3) {
                val lin = (ch[c] + rng.nextGaussian() * 0.002).coerceIn(0.0, 1.0)
                val code = (ColorMath.linearToSrgb(lin.toFloat()) * 255 + 0.5).toInt().coerceIn(0, 255)
                p = p or (code shl (16 - 8 * c))
            }
            out[y * w + x] = p
        }
        return out
    }

    private fun load(pixels: IntArray): LinearImage =
        SrgbDownsampler.downsample(w, h, maxOf(w, h)) { y, row -> System.arraycopy(pixels, y * w, row, 0, w) }

    private fun expectedMeanT(): DoubleArray {
        val ellArea = PI * ellA * ellB
        val veinFrac = (2 * veinHalf * 2 * ellA * 0.95) / ellArea   // approx vein share of the leaf
        return DoubleArray(3) { leafT[it] * (1 - veinFrac) + veinT[it] * veinFrac }
    }

    private fun leafTOf(qc: CalibrationQc) = doubleArrayOf(qc.leafTR!!, qc.leafTG!!, qc.leafTB!!)

    private fun assertClose(expected: DoubleArray, actual: DoubleArray, tol: Double, what: String) {
        for (c in 0 until 3) {
            assertTrue("$what channel $c: expected ${expected.toList()} got ${actual.toList()}", abs(expected[c] - actual[c]) < tol)
        }
    }

    @Test
    fun twoPhonesAgreeAndMatchTruth() {
        // "Phone A": warm cast, darker; "phone B": cool cast, brighter, stronger vignetting.
        val a = LeafCalibrator.calibrate(load(makeScene(0.70, doubleArrayOf(1.0, 0.93, 0.78), 0.30, seed = 1)), "phoneA").qc
        val b = LeafCalibrator.calibrate(load(makeScene(0.88, doubleArrayOf(0.82, 0.95, 1.0), 0.45, seed = 2)), "phoneB").qc
        val trueArea = PI * ellA * ellB * mmPerPx * mmPerPx
        for (qc in listOf(a, b)) {
            assertTrue("status $qc", qc.status == CalibrationStatus.PASS || qc.status == CalibrationStatus.WARN)
            assertTrue("mm/px ${qc.mmPerPx}", abs(qc.mmPerPx!! - mmPerPx) / mmPerPx < 0.02)
            assertClose(expectedMeanT(), leafTOf(qc), 0.02, "leaf T vs truth")
            assertTrue("area ${qc.leafAreaMm2} vs $trueArea", abs(qc.leafAreaMm2!! - trueArea) / trueArea < 0.03)
            // Ellipse 1000 × 650 px at 0.1 mm/px -> 100 × 65 mm.
            assertTrue("length ${qc.leafLengthMm}", abs(qc.leafLengthMm!! - 100) / 100 < 0.02)
            assertTrue("width ${qc.leafWidthMm}", abs(qc.leafWidthMm!! - 65) / 65 < 0.02)
        }
        assertClose(leafTOf(a), leafTOf(b), 0.01, "phone A vs B")
    }

    @Test
    fun overexposedDiffuserFails() {
        val qc = LeafCalibrator.calibrate(load(makeScene(1.6)), "hot").qc
        assertEquals(qc.toString(), CalibrationStatus.FAIL, qc.status)
        assertTrue(qc.notes.toString(), qc.notes.any { "overexposed" in it })
        assertTrue(qc.isOverexposed)
    }

    @Test
    fun blankFramePath() {
        val blank = load(makeScene(0.75, leaf = false, seed = 3))
        val qc = LeafCalibrator.calibrate(load(makeScene(0.75, seed = 4)), "leaf1", blank).qc
        assertTrue(qc.usedBlank)
        assertEquals(1, qc.fitDegree)
        assertClose(expectedMeanT(), leafTOf(qc), 0.02, "leaf T with blank")
    }

    @Test
    fun darkFrameIsAnErrorNotACrash() {
        val dark = IntArray(w * h) { 0xFF020202.toInt() }
        val outcome = LeafCalibrator.calibrateOrError(load(dark), "dark")
        assertNull(outcome.result)
        assertEquals(CalibrationStatus.ERROR, outcome.qc.status)
    }

    @Test
    fun emptyBoxWarnsNoLeafAndHasWhiteDisplay() {
        val res = LeafCalibrator.calibrate(load(makeScene(0.75, leaf = false, seed = 5)), "empty")
        assertTrue(res.qc.notes.toString(), LeafCalibrator.NOTE_NO_LEAF in res.qc.notes)
        assertNull(res.qc.leafTG)
        // Bare diffuser calibrates to ~1.0 everywhere.
        val mid = (res.height / 2) * res.width + res.width / 2
        assertEquals(1.0, res.g[mid].toDouble(), 0.03)
        val px = LeafCalibrator.displayPixels(res)
        assertEquals(0xFFFFFFFF.toInt(), px[mid])
    }

    @Test
    fun windowOutOfFrameWarnsNoScale() {
        // Crop the scene so the lit window runs off the left edge.
        val full = makeScene(0.75, seed = 6)
        val cw = 1500
        val cropped = IntArray(cw * h) { full[(it / cw) * w + (it % cw) + 500] }
        val img = SrgbDownsampler.downsample(cw, h, maxOf(cw, h)) { y, row -> System.arraycopy(cropped, y * cw, row, 0, cw) }
        val qc = LeafCalibrator.calibrate(img, "offset").qc
        assertTrue(qc.notes.toString(), LeafCalibrator.NOTE_NO_SCALE in qc.notes)
        assertNull(qc.mmPerPx)
        assertNull(qc.leafAreaMm2)
        assertNull(qc.leafLengthMm)
        assertNull(qc.leafWidthMm)
    }

    // ------------------------------------------------------------------ DNG reader

    @Test
    fun dngReaderNormalisesAndWhiteBalances() {
        val black = 64; val white = 1023
        val dw = 8; val dh = 6
        // RGGB mosaic of a flat patch: R 0.25, G 0.5, B 0.3 (normalised); one clipped 2x2 block.
        val raw = IntArray(dw * dh) { i ->
            val x = i % dw; val y = i / dw
            val norm = when ((y % 2) * 2 + (x % 2)) { 0 -> 0.25; 3 -> 0.3; else -> 0.5 }
            val v = black + (norm * (white - black)).toInt()
            if (x < 2 && y < 2) white else v
        }
        val file = File.createTempFile("leafcal_test", ".dng")
        try {
            file.writeBytes(buildDng(dw, dh, raw, black, white, neutral = doubleArrayOf(0.5, 1.0, 0.6)))
            val d = DngReader.read(file)
            assertEquals(dw / 2, d.image.width)
            assertEquals(dh / 2, d.image.height)
            assertEquals(InputKind.DNG, d.image.kind)
            // Gains 1/neutral normalised to min 1: (2, 1, 1.667). No ForwardMatrix -> camera RGB.
            val i = 1 * d.image.width + 2
            assertEquals(0.5, d.image.r[i].toDouble(), 0.01)
            assertEquals(0.5, d.image.g[i].toDouble(), 0.01)
            assertEquals(0.5, d.image.b[i].toDouble(), 0.01)
            assertTrue(d.image.clipped[0])
            assertTrue(!d.image.clipped[i])
        } finally {
            file.delete()
        }
    }

    /** Little-endian DNG with one uncompressed 16-bit RGGB strip, like DngCreator writes. */
    private fun buildDng(w: Int, h: Int, raw: IntArray, black: Int, white: Int, neutral: DoubleArray): ByteArray {
        data class E(val tag: Int, val type: Int, val count: Int, val data: ByteArray)
        fun shorts(vararg v: Int) = ByteBuffer.allocate(2 * v.size).order(ByteOrder.LITTLE_ENDIAN).apply { v.forEach { putShort(it.toShort()) } }.array()
        fun longs(vararg v: Int) = ByteBuffer.allocate(4 * v.size).order(ByteOrder.LITTLE_ENDIAN).apply { v.forEach { putInt(it) } }.array()
        fun rationals(vararg v: Double) = ByteBuffer.allocate(8 * v.size).order(ByteOrder.LITTLE_ENDIAN)
            .apply { v.forEach { putInt((it * 10000).toInt()); putInt(10000) } }.array()

        val pixels = ByteBuffer.allocate(w * h * 2).order(ByteOrder.LITTLE_ENDIAN).apply { raw.forEach { putShort(it.toShort()) } }.array()
        val entries = listOf(
            E(254, 4, 1, longs(0)),
            E(256, 4, 1, longs(w)),
            E(257, 4, 1, longs(h)),
            E(258, 3, 1, shorts(16)),
            E(259, 3, 1, shorts(1)),
            E(262, 3, 1, shorts(32803)),
            E(273, 4, 1, longs(0)),             // patched below
            E(274, 3, 1, shorts(1)),
            E(277, 3, 1, shorts(1)),
            E(278, 4, 1, longs(h)),
            E(279, 4, 1, longs(pixels.size)),
            E(33421, 3, 2, shorts(2, 2)),
            E(33422, 1, 4, byteArrayOf(0, 1, 1, 2)),
            E(50714, 4, 1, longs(black)),
            E(50717, 4, 1, longs(white)),
            E(50728, 5, 3, rationals(*neutral)),
        )
        val ifdOffset = 8
        val ifdSize = 2 + entries.size * 12 + 4
        val extra = ifdOffset + ifdSize
        val extraData = ByteArrayOutputStream()
        val extraOffsets = entries.map { e ->
            if (e.data.size > 4) { val o = extra + extraData.size(); extraData.write(e.data); o } else -1
        }
        val pixelOffset = extra + extraData.size()
        val ifd = ByteBuffer.allocate(ifdSize).order(ByteOrder.LITTLE_ENDIAN)
        ifd.putShort(entries.size.toShort())
        entries.forEachIndexed { k, e ->
            ifd.putShort(e.tag.toShort()); ifd.putShort(e.type.toShort()); ifd.putInt(e.count)
            when {
                e.tag == 273 -> ifd.putInt(pixelOffset)
                extraOffsets[k] >= 0 -> ifd.putInt(extraOffsets[k])
                else -> { val v = e.data.copyOf(4); ifd.put(v) }
            }
        }
        ifd.putInt(0)
        val out = ByteArrayOutputStream()
        out.write(byteArrayOf('I'.code.toByte(), 'I'.code.toByte(), 42, 0))
        out.write(longs(ifdOffset))
        out.write(ifd.array())
        out.write(extraData.toByteArray())
        out.write(pixels)
        return out.toByteArray()
    }

    // ------------------------------------------------------------------ geometry helpers

    @Test
    fun minAreaRectOfRotatedSquare() {
        val pts = listOf(ImageOps.Pt(0.0, 5.0), ImageOps.Pt(5.0, 0.0), ImageOps.Pt(10.0, 5.0), ImageOps.Pt(5.0, 10.0))
        val (l, s) = ImageOps.minAreaRectSides(ImageOps.convexHull(pts))
        assertEquals(kotlin.math.sqrt(50.0), l, 1e-9)
        assertEquals(kotlin.math.sqrt(50.0), s, 1e-9)
    }

    @Test
    fun surfaceFitRecoversQuadratic() {
        val fw = 60; val fh = 40
        val plane = FloatArray(fw * fh) { i ->
            val u = (i % fw).toDouble() / fw * 2 - 1; val v = (i / fw).toDouble() / fh * 2 - 1
            (0.7 - 0.2 * u * u + 0.1 * v + 0.05 * u * v).toFloat()
        }
        // A few outliers that sigma clipping must reject.
        val noisy = plane.copyOf().also { for (k in 0 until 40) it[k * 37 % it.size] = 0.1f }
        val fit = SurfaceFit.fit(listOf(noisy), BooleanArray(fw * fh) { true }, fw, fh, 2)[0]
        var maxErr = 0.0
        for (i in plane.indices) maxErr = maxOf(maxErr, abs(fit[i] - plane[i]).toDouble())
        assertTrue("max error $maxErr", maxErr < 1e-3)
        assertNotNull(fit)
    }
}
