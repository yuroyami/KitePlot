/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.stat

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.sin
import kotlin.math.sqrt

/** The Student t distribution, for confidence bands. */
public object StudentT {
    /** The probability that a t value with [df] degrees of freedom is at most [t]. */
    public fun cdf(t: Double, df: Double): Double {
        require(df > 0.0) { "df must be positive, got $df" }
        if (t.isNaN()) return Double.NaN
        // x and 1 - x both come from their own formula, so neither loses digits when the other is tiny.
        val tail = 0.5 * Special.regularizedBeta(df / (df + t * t), df / 2, 0.5, t * t / (df + t * t))
        return if (t >= 0) 1 - tail else tail
    }

    /** The t value with probability [p] at or below it, for [df] degrees of freedom. */
    public fun quantile(p: Double, df: Double): Double {
        require(p > 0.0 && p < 1.0) { "p must be between 0 and 1, got $p" }
        require(df > 0.0) { "df must be positive, got $df" }
        if (p == 0.5) return 0.0
        // The quantile is odd around p = 0.5, so the search runs on the upper half.
        val upper = if (p > 0.5) p else 1 - p
        var hi = 1.0
        while (cdf(hi, df) < upper) hi *= 2
        var lo = 0.0
        repeat(200) {
            val mid = (lo + hi) / 2
            if (mid == lo || mid == hi) return@repeat
            if (cdf(mid, df) < upper) lo = mid else hi = mid
        }
        val t = (lo + hi) / 2
        return if (p > 0.5) t else -t
    }
}

/**
 * A least squares line through ([xs], [ys]). Pairs with a missing value are left out. It needs at least
 * three pairs with two different x values.
 */
public class LinearFit(xs: DoubleArray, ys: DoubleArray) {
    public val intercept: Double
    public val slope: Double

    /** The standard error of the residuals. */
    public val residualError: Double

    /** The number of pairs used. */
    public val count: Int

    private val meanX: Double
    private val sxx: Double

    init {
        require(xs.size == ys.size) { "x and y must have the same size, got ${xs.size} and ${ys.size}" }
        val keep = xs.indices.filter { xs[it].isFinite() && ys[it].isFinite() }
        count = keep.size
        require(count >= 3) { "a fit with a band needs at least 3 pairs, got $count" }
        meanX = keep.sumOf { xs[it] } / count
        val meanY = keep.sumOf { ys[it] } / count
        sxx = keep.sumOf { (xs[it] - meanX) * (xs[it] - meanX) }
        require(sxx > 0.0) { "a fit needs at least two different x values" }
        slope = keep.sumOf { (xs[it] - meanX) * (ys[it] - meanY) } / sxx
        intercept = meanY - slope * meanX
        residualError = sqrt(keep.sumOf { val r = ys[it] - (intercept + slope * xs[it]); r * r } / (count - 2))
    }

    /** The fitted value at [x]. */
    public fun at(x: Double): Double = intercept + slope * x

    /**
     * The confidence band of the mean at [x] for the given [level]: the low end and the high end. It uses the
     * t distribution with n - 2 degrees of freedom, as R `predict(interval = "confidence")` does.
     */
    public fun band(x: Double, level: Double = 0.95): Pair<Double, Double> {
        require(level > 0.0 && level < 1.0) { "level must be between 0 and 1, got $level" }
        val t = StudentT.quantile(1 - (1 - level) / 2, (count - 2).toDouble())
        val se = residualError * sqrt(1.0 / count + (x - meanX) * (x - meanX) / sxx)
        val f = at(x)
        return (f - t * se) to (f + t * se)
    }
}

internal object Special {
    // The regularized incomplete beta function I_x(a, b), by the continued fraction of Lentz.
    // [y] is 1 - x, given apart when the caller knows it more exactly.
    fun regularizedBeta(x: Double, a: Double, b: Double, y: Double = 1 - x): Double {
        if (x <= 0.0) return 0.0
        if (y <= 0.0) return 1.0
        val lnX = if (x > 0.5) kotlin.math.ln1p(-y) else ln(x)
        val lnY = if (y > 0.5) kotlin.math.ln1p(-x) else ln(y)
        val front = exp(lnBetaInverse(a, b) + a * lnX + b * lnY)
        // The fraction converges fast for x below (a + 1) / (a + b + 2); the other side uses the symmetry.
        return if (x < (a + 1) / (a + b + 2)) front * fraction(x, a, b) / a else 1 - front * fraction(y, b, a) / b
    }

    // ln Γ(a + b) - ln Γ(a) - ln Γ(b). For a large argument the difference comes from ln1p and a Stirling
    // series, because the plain difference of two large logs loses digits.
    private fun lnBetaInverse(a: Double, b: Double): Double {
        val big = maxOf(a, b)
        val small = minOf(a, b)
        if (big < 10.0) return lnGamma(a + b) - lnGamma(a) - lnGamma(b)
        val ratio = (big - 0.5) * kotlin.math.ln1p(small / big) + small * ln(big + small) - small + stirling(big + small) - stirling(big)
        return ratio - lnGamma(small)
    }

    // The remainder of the Stirling series of ln Γ(x), for x of 10 or more.
    private fun stirling(x: Double): Double {
        val x2 = x * x
        return (1.0 / 12 - (1.0 / 360 - (1.0 / 1260 - 1.0 / (1680 * x2)) / x2) / x2) / x
    }

    private fun fraction(x: Double, a: Double, b: Double): Double {
        val tiny = 1e-300
        var c = 1.0
        var d = 1 - (a + b) * x / (a + 1)
        if (abs(d) < tiny) d = tiny
        d = 1 / d
        var h = d
        for (m in 1..1000) {
            val m2 = 2 * m
            var aa = m * (b - m) * x / ((a + m2 - 1) * (a + m2))
            d = 1 + aa * d; if (abs(d) < tiny) d = tiny
            c = 1 + aa / c; if (abs(c) < tiny) c = tiny
            d = 1 / d
            h *= d * c
            aa = -(a + m) * (a + b + m) * x / ((a + m2) * (a + m2 + 1))
            d = 1 + aa * d; if (abs(d) < tiny) d = tiny
            c = 1 + aa / c; if (abs(c) < tiny) c = tiny
            d = 1 / d
            val del = d * c
            h *= del
            if (abs(del - 1) < 1e-16) break
        }
        return h
    }

    // ln Γ(x) by the Lanczos form with g = 7 and 9 terms, with the reflection formula below 0.5.
    fun lnGamma(x: Double): Double {
        if (x < 0.5) return ln(PI / abs(sin(PI * x))) - lnGamma(1 - x)
        val z = x - 1
        var sum = LANCZOS[0]
        for (i in 1 until LANCZOS.size) sum += LANCZOS[i] / (z + i)
        val t = z + 7.5
        return 0.5 * ln(2 * PI) + (z + 0.5) * ln(t) - t + ln(sum)
    }

    private val LANCZOS = doubleArrayOf(
        0.99999999999980993, 676.5203681218851, -1259.1392167224028, 771.32342877765313, -176.61502916214059,
        12.507343278686905, -0.13857109526572012, 9.9843695780195716e-6, 1.5056327351493116e-7,
    )
}

/** The standard normal distribution. */
public object Normal {
    /** The z value with probability [p] at or below it, by algorithm AS241 of Wichura (about 1e-16 relative). */
    public fun quantile(p: Double): Double {
        require(p > 0.0 && p < 1.0) { "p must be between 0 and 1, got $p" }
        val q = p - 0.5
        if (abs(q) <= 0.425) {
            val r = 0.180625 - q * q
            return q * poly(r, A) / poly(r, B)
        }
        var r = sqrt(-ln(if (q < 0) p else 1 - p))
        val v = if (r <= 5.0) { r -= 1.6; poly(r, C) / poly(r, D) } else { r -= 5.0; poly(r, E) / poly(r, F) }
        return if (q < 0) -v else v
    }

    // Horner form, with c[0] the constant term.
    private fun poly(x: Double, c: DoubleArray): Double {
        var s = 0.0
        for (i in c.indices.reversed()) s = s * x + c[i]
        return s
    }

    private val A = doubleArrayOf(
        3.387132872796366608, 133.14166789178437745, 1971.5909503065514427, 13731.693765509461125,
        45921.953931549871457, 67265.770927008700853, 33430.575583588128105, 2509.0809287301226727,
    )
    private val B = doubleArrayOf(
        1.0, 42.313330701600911252, 687.1870074920579083, 5394.1960214247511077,
        21213.794301586595867, 39307.89580009271061, 28729.085735721942674, 5226.495278852545925,
    )
    private val C = doubleArrayOf(
        1.42343711074968357734, 4.6303378461565452959, 5.7694972214606914055, 3.64784832476320460504,
        1.27045825245236838258, 0.24178072517745061177, 0.0227238449892691845833, 7.7454501427834140764e-4,
    )
    private val D = doubleArrayOf(
        1.0, 2.05319162663775882187, 1.6763848301838038494, 0.68976733498510000455,
        0.14810397642748007459, 0.0151986665636164571966, 5.475938084995344946e-4, 1.05075007164441684324e-9,
    )
    private val E = doubleArrayOf(
        6.6579046435011037772, 5.4637849111641143699, 1.7848265399172913358, 0.29656057182850489123,
        0.026532189526576123093, 0.0012426609473880784386, 2.71155556874348757815e-5, 2.01033439929228813265e-7,
    )
    private val F = doubleArrayOf(
        1.0, 0.59983220655588793769, 0.13692988092273580531, 0.0148753612908506148525,
        7.868691311456132591e-4, 1.8463183175100546818e-5, 1.4215117583164458887e-7, 2.04426310338993978564e-15,
    )
}

/**
 * A LOESS curve through ([xs], [ys]) by the direct definition of Cleveland. At each x, the nearest
 * floor([span] × n) points get tricube weights, and a weighted polynomial of [degree] 1 or 2 is fit there. R
 * `loess` interpolates on a k-d tree by default, so its values differ slightly from this direct fit.
 */
public class Loess(xs: DoubleArray, ys: DoubleArray, public val span: Double = 0.75, public val degree: Int = 2) {
    private val x: DoubleArray
    private val y: DoubleArray
    private val q: Int

    init {
        require(xs.size == ys.size) { "x and y must have the same size, got ${xs.size} and ${ys.size}" }
        require(span > 0.0 && span <= 1.0) { "span must be above 0 and at most 1, got $span" }
        require(degree == 1 || degree == 2) { "degree must be 1 or 2, got $degree" }
        val keep = xs.indices.filter { xs[it].isFinite() && ys[it].isFinite() }
        x = DoubleArray(keep.size) { xs[keep[it]] }
        y = DoubleArray(keep.size) { ys[keep[it]] }
        q = kotlin.math.floor(x.size * span).toInt()
        require(q >= degree + 1) { "the span holds $q points, and a degree $degree fit needs ${degree + 1}" }
    }

    /** The curve at [at]. NaN when the window has too few distinct points. */
    public fun at(at: Double): Double {
        val l = weights(at) ?: return Double.NaN
        var f = 0.0
        for (j in l.indices) f += l[j] * y[j]
        return f
    }

    // R loess with statistics = "exact": the residual error over delta1 = trace((I - L)'(I - L)), and the lookup
    // degrees of freedom delta1^2 / delta2 with delta2 = trace(((I - L)'(I - L))^2). L is the n x n smoother.
    private val stats: DoubleArray? by lazy {
        val n = x.size
        if (n > BAND_LIMIT) return@lazy null
        val il = Array(n) { i -> (weights(x[i]) ?: return@lazy null).also { row -> for (j in 0 until n) row[j] = -row[j]; row[i] += 1.0 } }
        var rss = 0.0
        for (i in 0 until n) { var r = 0.0; for (j in 0 until n) r += il[i][j] * y[j]; rss += r * r }
        // m = (I - L)'(I - L) is symmetric, so delta2 is the sum of its squared entries.
        var d1 = 0.0
        var d2 = 0.0
        val col = DoubleArray(n)
        for (a in 0 until n) {
            for (b in a until n) {
                var m = 0.0
                for (k in 0 until n) m += il[k][a] * il[k][b]
                col[b] = m
            }
            d1 += col[a]
            d2 += col[a] * col[a]
            for (b in a + 1 until n) d2 += 2 * col[b] * col[b]
        }
        doubleArrayOf(sqrt(rss / d1), d1 * d1 / d2)
    }

    /** The residual standard error, as R reports it. Null above [BAND_LIMIT] pairs. */
    public val residualError: Double? get() = stats?.get(0)

    /** The lookup degrees of freedom of the band. Null above [BAND_LIMIT] pairs. */
    public val degreesOfFreedom: Double? get() = stats?.get(1)

    /** The standard error of the curve at [at]. Null above [BAND_LIMIT] pairs or where the curve is NaN. */
    public fun standardError(at: Double): Double? {
        val s = residualError ?: return null
        val l = weights(at) ?: return null
        var sum = 0.0
        for (v in l) sum += v * v
        return s * sqrt(sum)
    }

    /**
     * The confidence band of the curve at [at] for [level], as R `predict(se = TRUE)` gives it with exact
     * statistics. Null above [BAND_LIMIT] pairs, where the exact traces cost too much.
     */
    public fun band(at: Double, level: Double = 0.95): Pair<Double, Double>? {
        require(level > 0.0 && level < 1.0) { "level must be between 0 and 1, got $level" }
        val se = standardError(at) ?: return null
        val df = degreesOfFreedom ?: return null
        val t = StudentT.quantile(1 - (1 - level) / 2, df)
        val f = at(at)
        return (f - t * se) to (f + t * se)
    }

    // The weight of each y in the curve at [at]: the first row of (X'WX)^-1 X'W. Null when the window is singular.
    private fun weights(at: Double): DoubleArray? {
        val dist = DoubleArray(x.size) { abs(x[it] - at) }.also { it.sort() }
        val h = dist[q - 1]
        val w = DoubleArray(x.size)
        for (i in x.indices) {
            val d = abs(x[i] - at)
            // With q ties at this x, the window has no width and the ties alone make the value.
            if (h <= 0.0) { if (d == 0.0) w[i] = 1.0; continue }
            if (d >= h) continue
            val u = d / h
            w[i] = (1 - u * u * u).let { it * it * it }
        }
        // The fit works on t = (x - at) / h, from -1 to 1. A window with too few distinct x for the degree takes a lower one.
        val unit = if (h > 0.0) h else 1.0
        for (deg in degree downTo 0) {
            val k = deg + 1
            val a = Array(k) { DoubleArray(k) }
            for (i in x.indices) {
                if (w[i] == 0.0) continue
                val t = (x[i] - at) / unit
                var pr = 1.0
                val pows = DoubleArray(2 * k - 1) { if (it == 0) 1.0 else { pr *= t; pr } }
                for (r in 0 until k) for (c in 0 until k) a[r][c] += w[i] * pows[r + c]
            }
            val c = solve(a, DoubleArray(k) { if (it == 0) 1.0 else 0.0 }) ?: continue
            return DoubleArray(x.size) { i ->
                if (w[i] == 0.0) 0.0 else {
                    val t = (x[i] - at) / unit
                    var v = 0.0
                    var p = 1.0
                    for (r in 0 until k) { v += c[r] * p; p *= t }
                    w[i] * v
                }
            }
        }
        return null
    }

    public companion object {
        /** The most pairs for which [band] works. The exact traces take time that grows with the cube of the pairs. */
        public const val BAND_LIMIT: Int = 600
    }

    // Gaussian elimination with partial pivoting. Null when the system is singular.
    private fun solve(a: Array<DoubleArray>, b: DoubleArray): DoubleArray? {
        val k = b.size
        val smallest = 1e-11 * a.maxOf { row -> row.maxOf { abs(it) } }
        for (col in 0 until k) {
            val p = (col until k).maxBy { abs(a[it][col]) }
            // Rounding leaves a small pivot where the exact one is zero, so the limit follows the size of the matrix.
            if (abs(a[p][col]) <= smallest) return null
            val tr = a[col]; a[col] = a[p]; a[p] = tr
            val tb = b[col]; b[col] = b[p]; b[p] = tb
            for (r in col + 1 until k) {
                val f = a[r][col] / a[col][col]
                for (c in col until k) a[r][c] -= f * a[col][c]
                b[r] -= f * b[col]
            }
        }
        val s = DoubleArray(k)
        for (r in k - 1 downTo 0) {
            var v = b[r]
            for (c in r + 1 until k) v -= a[r][c] * s[c]
            s[r] = v / a[r][r]
        }
        return s
    }
}

/**
 * A least squares polynomial of [degree] through ([xs], [ys]), with a confidence band for the mean. Pairs with
 * a missing value are left out. It needs at least degree + 2 pairs and degree + 1 different x values.
 */
public class PolyFit(xs: DoubleArray, ys: DoubleArray, public val degree: Int) {
    private val center: Double
    private val scale: Double
    private val beta: DoubleArray
    private val inverse: Array<DoubleArray>

    /** The standard error of the residuals. */
    public val residualError: Double

    /** The number of pairs used. */
    public val count: Int

    init {
        require(degree >= 1) { "degree must be 1 or more, got $degree" }
        require(xs.size == ys.size) { "x and y must have the same size, got ${xs.size} and ${ys.size}" }
        val keep = xs.indices.filter { xs[it].isFinite() && ys[it].isFinite() }
        count = keep.size
        val p = degree + 1
        require(count >= p + 1) { "a degree $degree fit with a band needs at least ${p + 1} pairs, got $count" }
        require(keep.map { xs[it] }.distinct().size >= p) { "a degree $degree fit needs at least $p different x values" }
        // x is centered and scaled to about -1..1 so that its powers stay well conditioned.
        center = keep.sumOf { xs[it] } / count
        scale = keep.maxOf { abs(xs[it] - center) }.takeIf { it > 0.0 } ?: 1.0
        val a = Array(p) { DoubleArray(p) }
        val b = DoubleArray(p)
        val row = DoubleArray(p)
        for (i in keep) {
            powers(xs[i], row)
            for (r in 0 until p) { b[r] += row[r] * ys[i]; for (c in 0 until p) a[r][c] += row[r] * row[c] }
        }
        inverse = invert(a)
        beta = DoubleArray(p) { r -> (0 until p).sumOf { c -> inverse[r][c] * b[c] } }
        residualError = sqrt(keep.sumOf { val e = ys[it] - at(xs[it]); e * e } / (count - p))
    }

    /** The fitted value at [x]. */
    public fun at(x: Double): Double {
        val row = DoubleArray(degree + 1)
        powers(x, row)
        return row.indices.sumOf { beta[it] * row[it] }
    }

    /** The confidence band of the mean at [x] for [level], with the t distribution on n - degree - 1 degrees of freedom. */
    public fun band(x: Double, level: Double = 0.95): Pair<Double, Double> {
        require(level > 0.0 && level < 1.0) { "level must be between 0 and 1, got $level" }
        val p = degree + 1
        val row = DoubleArray(p)
        powers(x, row)
        var q = 0.0
        for (r in 0 until p) for (c in 0 until p) q += row[r] * inverse[r][c] * row[c]
        val t = StudentT.quantile(1 - (1 - level) / 2, (count - p).toDouble())
        val f = at(x)
        val half = t * residualError * sqrt(q)
        return (f - half) to (f + half)
    }

    private fun powers(x: Double, out: DoubleArray) {
        val u = (x - center) / scale
        var v = 1.0
        for (k in out.indices) { out[k] = v; v *= u }
    }

    // Gauss-Jordan inversion with partial pivoting.
    private fun invert(m: Array<DoubleArray>): Array<DoubleArray> {
        val k = m.size
        val a = Array(k) { r -> DoubleArray(2 * k) { c -> if (c < k) m[r][c] else if (c - k == r) 1.0 else 0.0 } }
        for (col in 0 until k) {
            val piv = (col until k).maxBy { abs(a[it][col]) }
            require(abs(a[piv][col]) > 1e-300) { "the fit is singular" }
            val tmp = a[col]; a[col] = a[piv]; a[piv] = tmp
            val f = a[col][col]
            for (c in 0 until 2 * k) a[col][c] /= f
            for (r in 0 until k) if (r != col) {
                val g = a[r][col]
                if (g != 0.0) for (c in 0 until 2 * k) a[r][c] -= g * a[col][c]
            }
        }
        return Array(k) { r -> DoubleArray(k) { c -> a[r][c + k] } }
    }
}
