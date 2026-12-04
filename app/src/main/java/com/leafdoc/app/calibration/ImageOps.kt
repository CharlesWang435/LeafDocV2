package com.leafdoc.app.calibration

import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * The handful of OpenCV operations leafcal uses, in plain Kotlin on row-major planes. They run
 * on the ~800 px analysis image (and a few on the working-resolution output), so simple
 * separable/linear-time implementations are fast enough on a phone and keep the APK small.
 */
internal object ImageOps {

    // ------------------------------------------------------------------ resizing

    /** Area-averaging resize of one plane (cv2.INTER_AREA for downscaling). */
    fun resizeArea(src: FloatArray, w: Int, h: Int, nw: Int, nh: Int): FloatArray {
        if (w == nw && h == nh) return src.copyOf()
        val xw = areaWeights(w, nw)
        val yw = areaWeights(h, nh)
        val tmp = FloatArray(nw * h)
        for (y in 0 until h) {
            val row = y * w
            for (ox in 0 until nw) {
                val (start, wts) = xw[ox]
                var acc = 0.0
                for (k in wts.indices) acc += src[row + start + k] * wts[k]
                tmp[y * nw + ox] = acc.toFloat()
            }
        }
        val out = FloatArray(nw * nh)
        for (oy in 0 until nh) {
            val (start, wts) = yw[oy]
            for (x in 0 until nw) {
                var acc = 0.0
                for (k in wts.indices) acc += tmp[(start + k) * nw + x] * wts[k]
                out[oy * nw + x] = acc.toFloat()
            }
        }
        return out
    }

    private fun areaWeights(n: Int, nn: Int): Array<Pair<Int, DoubleArray>> {
        val sc = n.toDouble() / nn
        return Array(nn) { o ->
            val a = o * sc
            val b = min(n.toDouble(), (o + 1) * sc)
            val i0 = floor(a).toInt().coerceIn(0, n - 1)
            val i1 = max(i0, ceil(b).toInt() - 1).coerceIn(0, n - 1)
            val wts = DoubleArray(i1 - i0 + 1) { k ->
                val lo = max(a, (i0 + k).toDouble())
                val hi = min(b, (i0 + k + 1).toDouble())
                max(0.0, hi - lo)
            }
            val sum = wts.sum()
            if (sum > 0) for (k in wts.indices) wts[k] /= sum else wts[0] = 1.0
            i0 to wts
        }
    }

    /** cv2.INTER_NEAREST resize of a mask: src = floor(dst * srcN / dstN). */
    fun resizeNearest(src: BooleanArray, w: Int, h: Int, nw: Int, nh: Int): BooleanArray {
        val out = BooleanArray(nw * nh)
        for (y in 0 until nh) {
            val sy = min(h - 1, (y.toLong() * h / nh).toInt())
            for (x in 0 until nw) {
                val sx = min(w - 1, (x.toLong() * w / nw).toInt())
                out[y * nw + x] = src[sy * w + sx]
            }
        }
        return out
    }

    /**
     * Bilinear sampler matching cv2.resize(INTER_LINEAR) from a (w × h) plane up to (W × H):
     * the value at destination pixel (X, Y) uses source coordinate (X + 0.5) * w / W - 0.5.
     */
    class BilinearUpsampler(private val w: Int, private val h: Int, bigW: Int, bigH: Int) {
        private val x0 = IntArray(bigW); private val x1 = IntArray(bigW); private val fx = FloatArray(bigW)
        private val y0 = IntArray(bigH); private val y1 = IntArray(bigH); private val fy = FloatArray(bigH)

        init {
            fill(bigW, w, x0, x1, fx)
            fill(bigH, h, y0, y1, fy)
        }

        private fun fill(big: Int, small: Int, i0: IntArray, i1: IntArray, f: FloatArray) {
            val sc = small.toDouble() / big
            for (i in 0 until big) {
                val s = ((i + 0.5) * sc - 0.5).coerceAtLeast(0.0)
                val a = min(small - 1, floor(s).toInt())
                i0[i] = a
                i1[i] = min(small - 1, a + 1)
                f[i] = (s - a).toFloat().coerceIn(0f, 1f)
            }
        }

        fun sample(plane: FloatArray, bx: Int, by: Int): Float {
            val a = y0[by] * w; val c = y1[by] * w
            val xa = x0[bx]; val xb = x1[bx]; val tx = fx[bx]; val ty = fy[by]
            val top = plane[a + xa] + (plane[a + xb] - plane[a + xa]) * tx
            val bot = plane[c + xa] + (plane[c + xb] - plane[c + xa]) * tx
            return top + (bot - top) * ty
        }
    }

    // ------------------------------------------------------------------ statistics

    /** numpy.percentile with linear interpolation. */
    fun percentile(values: FloatArray, p: Double): Float {
        require(values.isNotEmpty()) { "percentile of empty array" }
        val s = values.copyOf().also { it.sort() }
        return sortedPercentile(s, p)
    }

    fun sortedPercentile(sorted: FloatArray, p: Double): Float {
        val pos = p / 100.0 * (sorted.size - 1)
        val lo = floor(pos).toInt()
        val hi = min(sorted.size - 1, lo + 1)
        val f = pos - lo
        return (sorted[lo] + (sorted[hi] - sorted[lo]) * f).toFloat()
    }

    fun median(values: DoubleArray, n: Int = values.size): Double {
        require(n > 0)
        val s = values.copyOf(n).also { it.sort() }
        return if (n % 2 == 1) s[n / 2] else (s[n / 2 - 1] + s[n / 2]) / 2
    }

    fun median(values: FloatArray): Float {
        require(values.isNotEmpty())
        val s = values.copyOf().also { it.sort() }
        val n = s.size
        return if (n % 2 == 1) s[n / 2] else (s[n / 2 - 1] + s[n / 2]) / 2f
    }

    fun select(values: FloatArray, mask: BooleanArray): FloatArray {
        var n = 0
        for (m in mask) if (m) n++
        val out = FloatArray(n)
        var j = 0
        for (i in mask.indices) if (mask[i]) out[j++] = values[i]
        return out
    }

    fun count(mask: BooleanArray): Int {
        var n = 0
        for (m in mask) if (m) n++
        return n
    }

    // ------------------------------------------------------------------ morphology (square kernels)

    /** Erosion with a k × k square (k odd); out-of-image neighbours are ignored, as in OpenCV. */
    fun erode(m: BooleanArray, w: Int, h: Int, k: Int): BooleanArray = morph(m, w, h, k, erode = true)

    fun dilate(m: BooleanArray, w: Int, h: Int, k: Int): BooleanArray = morph(m, w, h, k, erode = false)

    fun open(m: BooleanArray, w: Int, h: Int, k: Int) = dilate(erode(m, w, h, k), w, h, k)

    fun close(m: BooleanArray, w: Int, h: Int, k: Int) = erode(dilate(m, w, h, k), w, h, k)

    /** leafcal `_clean_mask`: open then close with a k × k square. */
    fun cleanMask(m: BooleanArray, w: Int, h: Int, k: Int) = close(open(m, w, h, k), w, h, k)

    private fun morph(m: BooleanArray, w: Int, h: Int, k: Int, erode: Boolean): BooleanArray {
        require(k % 2 == 1 && k >= 1) { "kernel must be odd" }
        if (k == 1) return m.copyOf()
        val r = k / 2
        val tmp = BooleanArray(w * h)
        val pre = IntArray(max(w, h) + 1)
        // Horizontal pass.
        for (y in 0 until h) {
            val row = y * w
            pre[0] = 0
            for (x in 0 until w) pre[x + 1] = pre[x] + if (m[row + x]) 1 else 0
            for (x in 0 until w) {
                val a = max(0, x - r); val b = min(w - 1, x + r)
                val ones = pre[b + 1] - pre[a]
                tmp[row + x] = if (erode) ones == b - a + 1 else ones > 0
            }
        }
        // Vertical pass.
        val out = BooleanArray(w * h)
        for (x in 0 until w) {
            pre[0] = 0
            for (y in 0 until h) pre[y + 1] = pre[y] + if (tmp[y * w + x]) 1 else 0
            for (y in 0 until h) {
                val a = max(0, y - r); val b = min(h - 1, y + r)
                val ones = pre[b + 1] - pre[a]
                out[y * w + x] = if (erode) ones == b - a + 1 else ones > 0
            }
        }
        return out
    }

    // ------------------------------------------------------------------ components and geometry

    /** Largest 8-connected component of [m], or null if [m] is empty. */
    fun largestComponent(m: BooleanArray, w: Int, h: Int): BooleanArray? {
        val labels = IntArray(w * h)
        val queue = IntArray(w * h)
        var next = 0
        var bestLabel = 0
        var bestSize = 0
        for (start in m.indices) {
            if (!m[start] || labels[start] != 0) continue
            next++
            var head = 0; var tail = 0
            queue[tail++] = start
            labels[start] = next
            while (head < tail) {
                val p = queue[head++]
                val px = p % w; val py = p / w
                for (dy in -1..1) {
                    val ny = py + dy
                    if (ny < 0 || ny >= h) continue
                    for (dx in -1..1) {
                        val nx = px + dx
                        if (nx < 0 || nx >= w || (dx == 0 && dy == 0)) continue
                        val q = ny * w + nx
                        if (m[q] && labels[q] == 0) { labels[q] = next; queue[tail++] = q }
                    }
                }
            }
            if (tail > bestSize) { bestSize = tail; bestLabel = next }
        }
        if (bestLabel == 0) return null
        return BooleanArray(w * h) { labels[it] == bestLabel }
    }

    data class Pt(val x: Double, val y: Double)

    /** Convex hull of the set pixels (Andrew's monotone chain on each row's extreme pixels). */
    fun convexHull(m: BooleanArray, w: Int, h: Int): List<Pt> {
        val pts = ArrayList<Pt>()
        for (y in 0 until h) {
            var lo = -1; var hi = -1
            val row = y * w
            for (x in 0 until w) if (m[row + x]) { if (lo < 0) lo = x; hi = x }
            if (lo >= 0) {
                pts.add(Pt(lo.toDouble(), y.toDouble()))
                if (hi != lo) pts.add(Pt(hi.toDouble(), y.toDouble()))
            }
        }
        return convexHull(pts)
    }

    fun convexHull(points: List<Pt>): List<Pt> {
        val p = points.distinct().sortedWith(compareBy({ it.x }, { it.y }))
        if (p.size < 3) return p
        fun cross(o: Pt, a: Pt, b: Pt) = (a.x - o.x) * (b.y - o.y) - (a.y - o.y) * (b.x - o.x)
        val lower = ArrayList<Pt>()
        for (pt in p) {
            while (lower.size >= 2 && cross(lower[lower.size - 2], lower[lower.size - 1], pt) <= 0) lower.removeAt(lower.size - 1)
            lower.add(pt)
        }
        val upper = ArrayList<Pt>()
        for (pt in p.asReversed()) {
            while (upper.size >= 2 && cross(upper[upper.size - 2], upper[upper.size - 1], pt) <= 0) upper.removeAt(upper.size - 1)
            upper.add(pt)
        }
        lower.removeAt(lower.size - 1)
        upper.removeAt(upper.size - 1)
        return lower + upper
    }

    /** Fills a convex polygon (boundary pixels included, like cv2.fillConvexPoly). */
    fun fillConvex(hull: List<Pt>, w: Int, h: Int): BooleanArray {
        val out = BooleanArray(w * h)
        if (hull.isEmpty()) return out
        val yMin = max(0, hull.minOf { it.y }.roundToInt())
        val yMax = min(h - 1, hull.maxOf { it.y }.roundToInt())
        for (y in yMin..yMax) {
            var xl = Double.POSITIVE_INFINITY; var xr = Double.NEGATIVE_INFINITY
            val yy = y.toDouble()
            for (i in hull.indices) {
                val a = hull[i]; val b = hull[(i + 1) % hull.size]
                if (yy < min(a.y, b.y) || yy > max(a.y, b.y)) continue
                if (a.y == b.y) {
                    xl = min(xl, min(a.x, b.x)); xr = max(xr, max(a.x, b.x))
                } else {
                    val x = a.x + (yy - a.y) * (b.x - a.x) / (b.y - a.y)
                    xl = min(xl, x); xr = max(xr, x)
                }
            }
            if (hull.size == 1) { xl = hull[0].x; xr = hull[0].x }
            if (xl > xr) continue
            val x0 = max(0, ceil(xl - 1e-6).toInt()); val x1 = min(w - 1, floor(xr + 1e-6).toInt())
            for (x in x0..x1) out[y * w + x] = true
        }
        return out
    }

    /** Side lengths (long, short) of the minimum-area rectangle around a convex hull. */
    fun minAreaRectSides(hull: List<Pt>): Pair<Double, Double> {
        if (hull.size < 2) return 0.0 to 0.0
        var bestArea = Double.POSITIVE_INFINITY
        var best = 0.0 to 0.0
        for (i in hull.indices) {
            val a = hull[i]; val b = hull[(i + 1) % hull.size]
            val len = hypot(b.x - a.x, b.y - a.y)
            if (len == 0.0) continue
            val ux = (b.x - a.x) / len; val uy = (b.y - a.y) / len
            var minU = Double.POSITIVE_INFINITY; var maxU = Double.NEGATIVE_INFINITY
            var minV = Double.POSITIVE_INFINITY; var maxV = Double.NEGATIVE_INFINITY
            for (p in hull) {
                val u = p.x * ux + p.y * uy
                val v = -p.x * uy + p.y * ux
                minU = min(minU, u); maxU = max(maxU, u); minV = min(minV, v); maxV = max(maxV, v)
            }
            val area = (maxU - minU) * (maxV - minV)
            if (area < bestArea) {
                bestArea = area
                val s1 = maxU - minU; val s2 = maxV - minV
                best = max(s1, s2) to min(s1, s2)
            }
        }
        return best
    }

    // ------------------------------------------------------------------ blur (blank-frame path)

    /** Separable Gaussian blur of one plane (cv2.GaussianBlur, ksize from sigma, reflect-101 border). */
    fun gaussianBlur(src: FloatArray, w: Int, h: Int, sigma: Double): FloatArray {
        val ks = ((sigma * 4 * 2 + 1).roundToInt()) or 1
        val r = ks / 2
        val kern = DoubleArray(ks) { val d = (it - r).toDouble(); exp(-d * d / (2 * sigma * sigma)) }
        val sum = kern.sum()
        for (i in kern.indices) kern[i] /= sum
        fun reflect(i: Int, n: Int): Int {
            if (n == 1) return 0
            var j = i
            while (j < 0 || j >= n) j = if (j < 0) -j else 2 * n - 2 - j
            return j
        }
        val tmp = FloatArray(w * h)
        for (y in 0 until h) {
            val row = y * w
            for (x in 0 until w) {
                var acc = 0.0
                for (k in 0 until ks) acc += src[row + reflect(x + k - r, w)] * kern[k]
                tmp[row + x] = acc.toFloat()
            }
        }
        val out = FloatArray(w * h)
        for (y in 0 until h) for (x in 0 until w) {
            var acc = 0.0
            for (k in 0 until ks) acc += tmp[reflect(y + k - r, h) * w + x] * kern[k]
            out[y * w + x] = acc.toFloat()
        }
        return out
    }
}
