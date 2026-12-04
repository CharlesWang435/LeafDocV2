package com.leafdoc.app.calibration

import kotlin.math.abs

/**
 * Robust 2D polynomial surface fit (leafcal `fit_surface`): least squares on the sampled
 * pixels, re-fitted four times with 3·MAD sigma clipping so dust, specks and missed leaf edges
 * don't bend the surface. Coordinates are normalised to [-1, 1] as in leafcal.
 */
internal object SurfaceFit {

    private const val MAX_POINTS = 30_000
    private const val CLIP_ROUNDS = 4

    /** Monomials u^i v^j with i + j ≤ degree, in leafcal's column order. */
    private fun terms(degree: Int): List<Pair<Int, Int>> =
        (0..degree).flatMap { i -> (0..(degree - i)).map { j -> i to j } }

    /**
     * Fits each plane of [planes] over the pixels where [sample] is true and returns the
     * surfaces evaluated over the whole (w × h) grid.
     */
    fun fit(planes: List<FloatArray>, sample: BooleanArray, w: Int, h: Int, degree: Int): List<FloatArray> {
        var idx = IntArray(ImageOps.count(sample))
        run { var j = 0; for (i in sample.indices) if (sample[i]) idx[j++] = i }
        if (idx.size < 50) throw CalibrationException("too little bare diffuser to fit the background")
        if (idx.size > MAX_POINTS) {
            // Deterministic subsample (partial Fisher–Yates), like leafcal's seeded rng.choice.
            val rng = java.util.Random(0)
            for (k in 0 until MAX_POINTS) {
                val j = k + rng.nextInt(idx.size - k)
                val t = idx[k]; idx[k] = idx[j]; idx[j] = t
            }
            idx = idx.copyOf(MAX_POINTS)
        }
        val t = terms(degree)
        val nt = t.size
        val n = idx.size
        // Design matrix, row-major n × nt.
        val a = DoubleArray(n * nt)
        for (r in 0 until n) {
            val p = idx[r]
            val u = (p % w).toDouble() / w * 2 - 1
            val v = (p / w).toDouble() / h * 2 - 1
            for (c in 0 until nt) a[r * nt + c] = pow(u, t[c].first) * pow(v, t[c].second)
        }

        // Basis over the grid, evaluated separably: u^i depends on x only, v^j on y only.
        val uPow = Array(degree + 1) { i -> DoubleArray(w) { x -> pow(x.toDouble() / w * 2 - 1, i) } }
        val vPow = Array(degree + 1) { j -> DoubleArray(h) { y -> pow(y.toDouble() / h * 2 - 1, j) } }

        return planes.map { plane ->
            val z = DoubleArray(n) { plane[idx[it]].toDouble() }
            val keep = BooleanArray(n) { true }
            var coef = DoubleArray(nt)
            val resid = DoubleArray(n)
            val absKept = DoubleArray(n)
            for (round in 0 until CLIP_ROUNDS) {
                val c = solveLeastSquares(a, z, keep, n, nt)
                    ?: if (round == 0) throw CalibrationException("background fit failed") else break
                coef = c
                var m = 0
                for (r in 0 until n) {
                    var fit = 0.0
                    for (k in 0 until nt) fit += a[r * nt + k] * coef[k]
                    resid[r] = z[r] - fit
                    if (keep[r]) absKept[m++] = abs(resid[r])
                }
                val mad = ImageOps.median(absKept, m) * 1.4826 + 1e-9
                var kept = 0
                for (r in 0 until n) { keep[r] = abs(resid[r]) < 3 * mad; if (keep[r]) kept++ }
                if (kept < nt) break
            }
            val out = FloatArray(w * h)
            for (y in 0 until h) for (x in 0 until w) {
                var s = 0.0
                for (k in 0 until nt) s += coef[k] * uPow[t[k].first][x] * vPow[t[k].second][y]
                out[y * w + x] = s.toFloat()
            }
            out
        }
    }

    private fun pow(x: Double, e: Int): Double {
        var r = 1.0
        repeat(e) { r *= x }
        return r
    }

    /** Normal-equations least squares over the kept rows; null if singular. */
    private fun solveLeastSquares(a: DoubleArray, z: DoubleArray, keep: BooleanArray, n: Int, nt: Int): DoubleArray? {
        val ata = DoubleArray(nt * nt)
        val atz = DoubleArray(nt)
        for (r in 0 until n) {
            if (!keep[r]) continue
            val base = r * nt
            for (i in 0 until nt) {
                val ai = a[base + i]
                atz[i] += ai * z[r]
                for (j in i until nt) ata[i * nt + j] += ai * a[base + j]
            }
        }
        for (i in 0 until nt) for (j in 0 until i) ata[i * nt + j] = ata[j * nt + i]
        return solve(ata, atz, nt)
    }

    /** Gaussian elimination with partial pivoting. */
    private fun solve(m: DoubleArray, rhs: DoubleArray, n: Int): DoubleArray? {
        val a = m.copyOf(); val b = rhs.copyOf()
        for (col in 0 until n) {
            var piv = col
            for (r in col + 1 until n) if (abs(a[r * n + col]) > abs(a[piv * n + col])) piv = r
            if (abs(a[piv * n + col]) < 1e-12) return null
            if (piv != col) {
                for (k in 0 until n) { val t = a[col * n + k]; a[col * n + k] = a[piv * n + k]; a[piv * n + k] = t }
                val t = b[col]; b[col] = b[piv]; b[piv] = t
            }
            for (r in col + 1 until n) {
                val f = a[r * n + col] / a[col * n + col]
                if (f == 0.0) continue
                for (k in col until n) a[r * n + k] -= f * a[col * n + k]
                b[r] -= f * b[col]
            }
        }
        val x = DoubleArray(n)
        for (r in n - 1 downTo 0) {
            var s = b[r]
            for (k in r + 1 until n) s -= a[r * n + k] * x[k]
            x[r] = s / a[r * n + r]
        }
        return x
    }
}

class CalibrationException(message: String) : Exception(message)
