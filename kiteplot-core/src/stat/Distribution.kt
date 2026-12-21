/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.stat

import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.pow
import kotlin.math.sqrt

/** Statistics that describe the spread of a set of values. NaN and infinite values are left out. */
public object Distribution {
    /**
     * The [p] quantile of [values], with linear interpolation between the closest ranks. This is type 7 of R
     * and the default of NumPy. NaN when no value is finite.
     */
    public fun quantile(values: DoubleArray, p: Double): Double {
        require(p in 0.0..1.0) { "p must be from 0 to 1, got $p" }
        val s = sortedFinite(values)
        return if (s.isEmpty()) Double.NaN else quantileOfSorted(s, p)
    }

    /**
     * The five numbers of a Tukey box plot. The whiskers reach the most extreme values within [whisker] times
     * the interquartile range of the quartiles. The values past the whiskers are outliers.
     */
    public fun box(values: DoubleArray, whisker: Double = 1.5): BoxStats {
        val s = sortedFinite(values)
        if (s.isEmpty()) return BoxStats(Double.NaN, Double.NaN, Double.NaN, Double.NaN, Double.NaN, DoubleArray(0), 0)
        val q1 = quantileOfSorted(s, 0.25)
        val q3 = quantileOfSorted(s, 0.75)
        val reach = (q3 - q1) * whisker
        val low = s.first { it >= q1 - reach }
        val high = s.last { it <= q3 + reach }
        val outliers = s.filter { it < q1 - reach || it > q3 + reach }.toDoubleArray()
        return BoxStats(q1, quantileOfSorted(s, 0.5), q3, low, high, outliers, s.size)
    }

    internal fun sortedFinite(values: DoubleArray): DoubleArray = values.filter { it.isFinite() }.toDoubleArray().also { it.sort() }

    internal fun quantileOfSorted(sorted: DoubleArray, p: Double): Double {
        val pos = p * (sorted.size - 1)
        val i = floor(pos).toInt()
        val f = pos - i
        return if (i + 1 < sorted.size) sorted[i] + (sorted[i + 1] - sorted[i]) * f else sorted[i]
    }
}

/** The numbers of one box in a box plot. */
public class BoxStats(
    public val q1: Double,
    public val median: Double,
    public val q3: Double,
    /** The lower end of the whisker: the smallest value that is not an outlier. */
    public val low: Double,
    /** The upper end of the whisker: the largest value that is not an outlier. */
    public val high: Double,
    public val outliers: DoubleArray,
    /** The number of finite values. */
    public val count: Int,
) {
    /** The lower end of the notch: median - 1.58 IQR / sqrt(count), as in R. Two notches that do not overlap suggest different medians. */
    public val notchLow: Double get() = median - 1.58 * (q3 - q1) / kotlin.math.sqrt(count.toDouble())

    /** The upper end of the notch: median + 1.58 IQR / sqrt(count). */
    public val notchHigh: Double get() = median + 1.58 * (q3 - q1) / kotlin.math.sqrt(count.toDouble())

    override fun toString(): String = "BoxStats(q1=$q1, median=$median, q3=$q3, low=$low, high=$high, ${outliers.size} outliers)"
}

/**
 * A Gaussian kernel density estimate of [values]. With no [bandwidth], it uses the rule of Scott: the sample
 * standard deviation times n^(-1/5). SciPy `gaussian_kde` uses the same rule.
 */
public class Kde(values: DoubleArray, bandwidth: Double? = null) {
    private val data = Distribution.sortedFinite(values)

    init {
        require(data.isNotEmpty()) { "a density needs at least one finite value" }
    }

    /** The standard deviation of the kernel. */
    public val bandwidth: Double = (bandwidth ?: scott(data)).also { require(it > 0.0) { "the bandwidth must be positive, got $it" } }

    /** The density at [x]. */
    public fun at(x: Double): Double {
        var sum = 0.0
        // A kernel 12 bandwidths away adds under 1e-31 of its height, so the sorted data is cut there.
        val from = lowerBound(x - CUT * bandwidth)
        for (i in from until data.size) {
            val v = data[i]
            if (v > x + CUT * bandwidth) break
            val z = (x - v) / bandwidth
            sum += exp(-0.5 * z * z)
        }
        return sum / (data.size * bandwidth * sqrt(2 * PI))
    }

    /** The density at each of [points] even steps from [from] to [to]. */
    public fun sample(from: Double, to: Double, points: Int): Pair<DoubleArray, DoubleArray> {
        require(points >= 2) { "points must be 2 or more, got $points" }
        val xs = DoubleArray(points) { from + (to - from) * it / (points - 1) }
        return xs to DoubleArray(points) { at(xs[it]) }
    }

    /** The smallest value. */
    public val min: Double get() = data.first()

    /** The largest value. */
    public val max: Double get() = data.last()

    private fun lowerBound(v: Double): Int {
        var lo = 0
        var hi = data.size
        while (lo < hi) {
            val mid = (lo + hi) ushr 1
            if (data[mid] < v) lo = mid + 1 else hi = mid
        }
        return lo
    }

    private companion object {
        const val CUT = 12.0

        fun scott(s: DoubleArray): Double {
            val n = s.size
            if (n < 2) return 1.0
            val mean = s.average()
            val sd = sqrt(s.sumOf { (it - mean) * (it - mean) } / (n - 1))
            return if (sd > 0.0) sd * n.toDouble().pow(-0.2) else 1.0
        }
    }
}

/**
 * A 2D Gaussian kernel density of ([xs], [ys]), as SciPy `gaussian_kde` gives it by default: the kernel
 * covariance is the data covariance times Scott's factor n^(-1/6) squared. Pairs with a missing value are
 * left out. It needs at least 3 pairs that do not lie on one line.
 */
public class Kde2d(xs: DoubleArray, ys: DoubleArray) {
    private val x: DoubleArray
    private val y: DoubleArray
    private val ia: Double
    private val ib: Double
    private val id: Double
    private val norm: Double

    /** The kernel standard deviation along x. */
    public val bandwidthX: Double

    /** The kernel standard deviation along y. */
    public val bandwidthY: Double

    init {
        require(xs.size == ys.size) { "x and y must have the same size, got ${xs.size} and ${ys.size}" }
        val keep = xs.indices.filter { xs[it].isFinite() && ys[it].isFinite() }
        x = DoubleArray(keep.size) { xs[keep[it]] }
        y = DoubleArray(keep.size) { ys[keep[it]] }
        val n = x.size
        require(n >= 3) { "a 2D density needs at least 3 pairs, got $n" }
        val mx = x.average(); val my = y.average()
        var cxx = 0.0; var cyy = 0.0; var cxy = 0.0
        for (i in 0 until n) { cxx += (x[i] - mx) * (x[i] - mx); cyy += (y[i] - my) * (y[i] - my); cxy += (x[i] - mx) * (y[i] - my) }
        val f2 = Math2.pow(n.toDouble(), -1.0 / 3)
        val a = cxx / (n - 1) * f2; val b = cxy / (n - 1) * f2; val d = cyy / (n - 1) * f2
        val det = a * d - b * b
        // A determinant that is tiny next to the variances means the pairs lie on one line.
        require(det > 1e-12 * a * d) { "the pairs lie on one line, so they have no 2D density" }
        ia = d / det; ib = -b / det; id = a / det
        norm = 1.0 / (n * 2 * kotlin.math.PI * kotlin.math.sqrt(det))
        bandwidthX = kotlin.math.sqrt(a); bandwidthY = kotlin.math.sqrt(d)
    }

    /** The density at ([px], [py]). */
    public fun at(px: Double, py: Double): Double {
        var s = 0.0
        for (i in x.indices) {
            val dx = px - x[i]; val dy = py - y[i]
            s += kotlin.math.exp(-0.5 * (ia * dx * dx + 2 * ib * dx * dy + id * dy * dy))
        }
        return s * norm
    }

    private object Math2 {
        fun pow(a: Double, b: Double): Double = kotlin.math.exp(b * kotlin.math.ln(a))
    }
}
