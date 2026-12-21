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
