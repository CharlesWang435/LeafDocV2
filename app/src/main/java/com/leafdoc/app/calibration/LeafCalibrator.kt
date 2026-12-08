package com.leafdoc.app.calibration

import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * LeafStudio transmittance calibration, a Kotlin port of `tools/leafcal/leafcal.py` (v0.1.0).
 * Keep the two in step: leafcal is the reference implementation, and the unit tests here mirror
 * its synthetic tests.
 *
 * The box lights the leaf from below through an opal diffuser, so the bare diffuser around the
 * leaf is a white reference in every photo. Dividing the linear image by a smooth surface fitted
 * to the diffuser (per channel) gives the leaf's transmittance and removes the phone's white
 * balance, the LED colour, vignetting and exposure. The 145 × 135 mm lit window gives the scale.
 */
object LeafCalibrator {

    /** Lit diffuser window of the LeafStudio Proto 1 box, in mm (long side, short side). */
    const val WINDOW_LONG_MM = 145.0
    const val WINDOW_SHORT_MM = 135.0

    const val ANALYSIS_LONG_SIDE = 800          // px, working resolution for detection and fitting
    const val LEAF_T_THRESHOLD = 0.85f          // luminance transmittance below this = leaf
    const val CLIP_FAIL_FRACTION = 0.02         // >2 % of diffuser clipped -> FAIL
    const val FIT_RMS_WARN = 0.03               // background residual after correction
    const val FIT_RMS_FAIL = 0.08
    const val UNDEREXPOSED_LEVEL = 0.12         // median linear diffuser level

    const val NOTE_OVEREXPOSED = "diffuser overexposed: lower exposure (about -1 EV) and retake"
    const val NOTE_UNDEREXPOSED = "diffuser underexposed: image will be noisy, raise exposure"
    const val NOTE_NO_SCALE = "lit window not fully in frame: no scale (mm/px) or leaf area"
    const val NOTE_ROUGH_FAIL = "background is not smooth (shadow, dirt, or phone HDR/tone mapping)"
    const val NOTE_ROUGH_WARN = "background fit is rough; a blank frame may help"
    const val NOTE_LITTLE_DIFFUSER = "leaf covers almost the whole window: little diffuser left to calibrate from"
    const val NOTE_NO_LEAF = "no leaf found"
    const val NOTE_JPEG = "JPEG input: values are approximate (phone tone curve); DNG is exact"

    internal class Window(
        val mask: BooleanArray,       // analysis-res lit window (leaf included)
        val inner: BooleanArray,      // eroded mask used for background fitting
        val bx: Int, val by: Int, val bw: Int, val bh: Int,
        val inFrame: Boolean,         // window edges all visible (scale is measurable)
        val longPx: Double,
        val shortPx: Double,
    )

    internal fun findWindow(lum: FloatArray, w: Int, h: Int): Window {
        val ref = ImageOps.percentile(lum, 99.5)
        if (ref <= 0.02f) throw CalibrationException("image is dark: no lit diffuser found (box closed? LEDs on?)")
        val thr = 0.3f * ref
        val bright = ImageOps.open(BooleanArray(lum.size) { lum[it] > thr }, w, h, 3)
        val comp = ImageOps.largestComponent(bright, w, h)
            ?: throw CalibrationException("no lit diffuser region found")
        val hull = ImageOps.convexHull(comp, w, h)
        if (hull.size < 3) throw CalibrationException("no lit diffuser region found")

        val mask = ImageOps.fillConvex(hull, w, h)
        val margin = max(3, (0.015 * max(h, w)).toInt())
        val inner = ImageOps.erode(mask, w, h, 2 * margin + 1)

        val xMin = hull.minOf { it.x }; val xMax = hull.maxOf { it.x }
        val yMin = hull.minOf { it.y }; val yMax = hull.maxOf { it.y }
        val inFrame = xMin > 2 && yMin > 2 && xMax < w - 3 && yMax < h - 3
        val (longPx, shortPx) = ImageOps.minAreaRectSides(hull)
        return Window(
            mask, inner,
            xMin.toInt(), yMin.toInt(), (xMax - xMin).toInt() + 1, (yMax - yMin).toInt() + 1,
            inFrame, longPx, shortPx
        )
    }

    /**
     * Calibrates one photo. Throws [CalibrationException] when the photo can't be calibrated at
     * all (dark frame, no diffuser); use [calibrateOrError] to get an ERROR QC record instead.
     */
    fun calibrate(img: LinearImage, name: String = "", blank: LinearImage? = null): CalibrationResult {
        val qc = CalibrationQc(file = name, inputKind = img.kind.label, width = img.width, height = img.height)
        val W = img.width; val H = img.height
        val s = ANALYSIS_LONG_SIDE.toDouble() / max(H, W)
        val sw = max(1, (W * s).roundToInt()); val sh = max(1, (H * s).roundToInt())
        val n = sw * sh
        val small = listOf(img.r, img.g, img.b).map { ImageOps.resizeArea(it, W, H, sw, sh) }
        val clipSmall = ImageOps.resizeNearest(img.clipped, W, H, sw, sh)
        val lumS = ColorMath.luminance(small[0], small[1], small[2])

        val win = findWindow(lumS, sw, sh)
        qc.windowInFrame = win.inFrame
        if (win.inFrame && win.longPx > 0 && win.shortPx > 0) {
            qc.mmPerPx = round(((WINDOW_LONG_MM / win.longPx) + (WINDOW_SHORT_MM / win.shortPx)) / 2 * s, 5)
        } else {
            qc.flag(CalibrationStatus.WARN, NOTE_NO_SCALE)
        }

        if (blank != null && (blank.width != W || blank.height != H) &&
            kotlin.math.abs(blank.width.toDouble() / blank.height - W.toDouble() / H) > 0.01
        ) {
            throw CalibrationException("blank frame has a different aspect ratio (different camera or orientation)")
        }
        val blankBlur: List<FloatArray>? = blank?.let { bl ->
            listOf(bl.r, bl.g, bl.b).map { ImageOps.gaussianBlur(it, bl.width, bl.height, 2.0) }
        }
        val blankSmall: List<FloatArray>? = if (blank != null && blankBlur != null) {
            blankBlur.map { ImageOps.resizeArea(it, blank.width, blank.height, sw, sh) }
        } else null
        qc.usedBlank = blankSmall != null

        // Iterate: fit the diffuser surface on background pixels, re-segment the leaf.
        val innerCount = ImageOps.count(win.inner)
        if (innerCount < 50) throw CalibrationException("lit window too small to calibrate")
        val p95 = ImageOps.percentile(ImageOps.select(lumS, win.inner), 95.0)
        var bg = BooleanArray(n) { win.inner[it] && !clipSmall[it] && lumS[it] > 0.75f * p95 }
        var surf: List<FloatArray> = small
        var grow = BooleanArray(n)
        var degree = 1
        repeat(3) {
            val frac = ImageOps.count(bg).toDouble() / max(1, innerCount)
            degree = if (frac > 0.25) 4 else if (frac > 0.08) 2 else 1
            surf = if (blankSmall != null) {
                val ratio = small.indices.map { c -> FloatArray(n) { small[c][it] / max(blankSmall[c][it], 1e-4f) } }
                val fitted = SurfaceFit.fit(ratio, bg, sw, sh, 1)
                small.indices.map { c -> FloatArray(n) { blankSmall[c][it] * fitted[c][it] } }
            } else {
                SurfaceFit.fit(small, bg, sw, sh, degree)
            }
            val candidate = BooleanArray(n) {
                val t = ColorMath.luminance(
                    small[0][it] / max(surf[0][it], 1e-4f),
                    small[1][it] / max(surf[1][it], 1e-4f),
                    small[2][it] / max(surf[2][it], 1e-4f),
                )
                win.mask[it] && t < LEAF_T_THRESHOLD
            }
            val leaf = ImageOps.cleanMask(candidate, sw, sh, 3)
            grow = ImageOps.dilate(leaf, sw, sh, 7)
            bg = BooleanArray(n) { win.inner[it] && !grow[it] && !clipSmall[it] }
        }
        qc.fitDegree = if (blankSmall != null) 1 else degree

        // Quality checks on the bare diffuser.
        val bgAll = BooleanArray(n) { win.inner[it] && !grow[it] }
        val bgAllCount = ImageOps.count(bgAll)
        var clippedBg = 0
        for (i in 0 until n) if (clipSmall[i] && bgAll[i]) clippedBg++
        qc.diffuserClippedPct = round(100.0 * clippedBg / max(1, bgAllCount), 2)
        if (qc.diffuserClippedPct > 100 * CLIP_FAIL_FRACTION) qc.flag(CalibrationStatus.FAIL, NOTE_OVEREXPOSED)

        val bgCount = ImageOps.count(bg)
        val level = if (bgCount > 0) ImageOps.median(ImageOps.select(lumS, bg)).toDouble() else 0.0
        qc.diffuserLevel = round(level, 4)
        if (level < UNDEREXPOSED_LEVEL) qc.flag(CalibrationStatus.WARN, NOTE_UNDEREXPOSED)
        if (bgCount > 0) {
            var ss = 0.0
            for (i in 0 until n) if (bg[i]) {
                val ls = ColorMath.luminance(surf[0][i], surf[1][i], surf[2][i])
                val r = lumS[i] / max(ls, 1e-4f) - 1.0
                ss += r * r
            }
            qc.backgroundFitRmsPct = round(100 * sqrt(ss / bgCount), 2)
            if (qc.backgroundFitRmsPct > 100 * FIT_RMS_FAIL) qc.flag(CalibrationStatus.FAIL, NOTE_ROUGH_FAIL)
            else if (qc.backgroundFitRmsPct > 100 * FIT_RMS_WARN) qc.flag(CalibrationStatus.WARN, NOTE_ROUGH_WARN)
        }
        if (bgCount.toDouble() / max(1, innerCount) < 0.08) qc.flag(CalibrationStatus.WARN, NOTE_LITTLE_DIFFUSER)
        if (img.kind == InputKind.SRGB) qc.notes.add(NOTE_JPEG)

        // Working resolution: divide by the upscaled surface, crop to the window.
        val x0 = (win.bx / s).toInt(); val y0 = (win.by / s).toInt()
        val x1 = min(W, ceil((win.bx + win.bw) / s).toInt()); val y1 = min(H, ceil((win.by + win.bh) / s).toInt())
        val cw = x1 - x0; val ch = y1 - y0
        val up = ImageOps.BilinearUpsampler(sw, sh, W, H)
        val blankUp = blank?.let { if (it.width != W || it.height != H) ImageOps.BilinearUpsampler(it.width, it.height, W, H) else null }
        val src = listOf(img.r, img.g, img.b)
        val t = List(3) { FloatArray(cw * ch) }
        for (y in y0 until y1) for (x in x0 until x1) {
            val o = (y - y0) * cw + (x - x0)
            for (c in 0 until 3) {
                var sf = up.sample(surf[c], x, y)
                if (blankBlur != null && blankSmall != null) {
                    // Keep the blank's fine structure (strip pattern) at full resolution.
                    val bl = if (blankUp != null) blankUp.sample(blankBlur[c], x, y) else blankBlur[c][y * W + x]
                    sf *= bl / max(up.sample(blankSmall[c], x, y), 1e-4f)
                }
                t[c][o] = src[c][y * W + x] / max(sf, 1e-4f)
            }
        }

        val wmask = BooleanArray(cw * ch)
        for (y in 0 until ch) {
            val sy = min(sh - 1, ((y + y0).toLong() * sh / H).toInt())
            for (x in 0 until cw) {
                val sx = min(sw - 1, ((x + x0).toLong() * sw / W).toInt())
                wmask[y * cw + x] = win.mask[sy * sw + sx]
            }
        }
        val k = max(3, (1 / s).roundToInt() or 1)
        val leafCandidate = BooleanArray(cw * ch) {
            wmask[it] && ColorMath.luminance(t[0][it], t[1][it], t[2][it]) < LEAF_T_THRESHOLD
        }
        val leafFull = ImageOps.cleanMask(leafCandidate, cw, ch, k)
        for (i in 0 until cw * ch) if (!wmask[i]) { t[0][i] = 1f; t[1][i] = 1f; t[2][i] = 1f }

        val nLeaf = ImageOps.count(leafFull)
        val wCount = ImageOps.count(wmask)
        qc.leafCoveragePct = round(100.0 * nLeaf / max(1, wCount), 2)
        if (nLeaf < 0.005 * wCount) {
            qc.flag(CalibrationStatus.WARN, NOTE_NO_LEAF)
        } else {
            val sum = DoubleArray(3)
            for (i in 0 until cw * ch) if (leafFull[i]) for (c in 0 until 3) sum[c] += t[c][i]
            qc.leafTR = round(sum[0] / nLeaf, 4)
            qc.leafTG = round(sum[1] / nLeaf, 4)
            qc.leafTB = round(sum[2] / nLeaf, 4)
            qc.mmPerPx?.let { mm ->
                qc.leafAreaMm2 = round(nLeaf * mm * mm, 1)
                // Length and width: sides of the smallest rotated rectangle around the leaf.
                val (longPx, shortPx) = ImageOps.minAreaRectSides(ImageOps.convexHull(leafFull, cw, ch))
                qc.leafLengthMm = round(longPx * mm, 1)
                qc.leafWidthMm = round(shortPx * mm, 1)
            }
        }
        return CalibrationResult(cw, ch, x0, y0, t[0], t[1], t[2], leafFull, wmask, qc)
    }

    /** Like [calibrate] but never throws for a bad photo: returns an ERROR QC record instead. */
    fun calibrateOrError(img: LinearImage, name: String = "", blank: LinearImage? = null): CalibrationOutcome = try {
        val res = calibrate(img, name, blank)
        CalibrationOutcome(res, res.qc)
    } catch (e: CalibrationException) {
        CalibrationOutcome(null, CalibrationQc.error(name, e.message ?: "calibration failed"))
    }

    /**
     * sRGB display pixels (ARGB_8888) of a calibrated image, white background like leafcal's
     * `_display.jpg`: everything further than a few pixels from the leaf is set to diffuser white.
     */
    fun displayPixels(res: CalibrationResult, whiteBackground: Boolean = true): IntArray {
        val n = res.width * res.height
        val near = if (whiteBackground) ImageOps.dilate(res.leafMask, res.width, res.height, 9) else null
        return IntArray(n) {
            if (near != null && !near[it]) {
                0xFFFFFFFF.toInt()
            } else {
                val r = ColorMath.linearToSrgb8(res.r[it])
                val g = ColorMath.linearToSrgb8(res.g[it])
                val b = ColorMath.linearToSrgb8(res.b[it])
                (0xFF shl 24) or (r shl 16) or (g shl 8) or b
            }
        }
    }

    private fun round(v: Double, digits: Int): Double {
        var f = 1.0
        repeat(digits) { f *= 10 }
        return Math.round(v * f) / f
    }
}

enum class CalibrationStatus { PASS, WARN, FAIL, ERROR }

/** Per-photo QC record; field names follow leafcal's qc_report.csv columns. */
data class CalibrationQc(
    val file: String = "",
    var status: CalibrationStatus = CalibrationStatus.PASS,
    val notes: MutableList<String> = mutableListOf(),
    val inputKind: String = "",
    val width: Int = 0,
    val height: Int = 0,
    var windowInFrame: Boolean = false,
    var mmPerPx: Double? = null,
    var diffuserLevel: Double = 0.0,
    var diffuserClippedPct: Double = 0.0,
    var backgroundFitRmsPct: Double = 0.0,
    var fitDegree: Int = 0,
    var usedBlank: Boolean = false,
    var leafCoveragePct: Double = 0.0,
    var leafAreaMm2: Double? = null,
    var leafLengthMm: Double? = null,
    var leafWidthMm: Double? = null,
    var leafTR: Double? = null,
    var leafTG: Double? = null,
    var leafTB: Double? = null,
) {
    fun flag(level: CalibrationStatus, note: String) {
        notes.add(note)
        if (level == CalibrationStatus.FAIL || (level == CalibrationStatus.WARN && status == CalibrationStatus.PASS)) {
            status = level
        }
    }

    /** The diffuser is blown out: the photo should be retaken at lower exposure. */
    val isOverexposed: Boolean get() = notes.any { it == LeafCalibrator.NOTE_OVEREXPOSED }

    companion object {
        fun error(file: String, message: String) =
            CalibrationQc(file = file, status = CalibrationStatus.ERROR, notes = mutableListOf(message))
    }
}

/** Calibrated image cropped to the lit window, at the input's resolution. */
class CalibrationResult(
    val width: Int,
    val height: Int,
    /** Top-left of the crop in the input image. */
    val cropX: Int,
    val cropY: Int,
    /** Linear transmittance per channel (diffuser = 1.0; outside the window = 1.0). */
    val r: FloatArray,
    val g: FloatArray,
    val b: FloatArray,
    val leafMask: BooleanArray,
    val windowMask: BooleanArray,
    val qc: CalibrationQc,
)

/** [result] is null when the photo couldn't be calibrated (qc.status == ERROR). */
class CalibrationOutcome(val result: CalibrationResult?, val qc: CalibrationQc)
