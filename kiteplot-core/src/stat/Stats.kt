/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.stat

import io.github.yuroyami.kiteplot.scale.ScaleTransform
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.pow

/** The result of [Bins.compute]: [edges] has one more entry than [counts]. */
public class BinResult(public val edges: DoubleArray, public val counts: IntArray) {
    public val binCount: Int get() = counts.size
}

/** The rule that picks the number of bins of a histogram. */
public enum class BinRule {
    /** Bin width 2 × IQR × n^(-1/3). Robust to outliers. The default. */
    FreedmanDiaconis,

    /** log2(n) + 1 bins. */
    Sturges,

    /** Bin width 3.49 × σ × n^(-1/3). */
    Scott,
}

/**
 * 1D binning for histograms. Edges and counts follow NumPy `histogram` with `bins="fd"`, `"sturges"` or
 * `"scott"`: equal bins from the minimum to the maximum, each one closed on the left, the last one closed on
 * both sides.
 */
public object Bins {
    /** Bins the finite values of [values]. NaN and infinite values are skipped. */
    public fun compute(values: DoubleArray, rule: BinRule = BinRule.FreedmanDiaconis): BinResult {
        val finite = values.filter { it.isFinite() }.sorted().toDoubleArray()
        if (finite.isEmpty()) return BinResult(doubleArrayOf(0.0, 1.0), IntArray(1))
        val lo = finite.first()
        val hi = finite.last()
        if (lo == hi) return equalWidth(finite, lo - 0.5, hi + 0.5, 1)
        val n = finite.size
        val width = when (rule) {
            BinRule.FreedmanDiaconis -> 2.0 * (quantile(finite, 0.75) - quantile(finite, 0.25)) * n.toDouble().pow(-1.0 / 3)
            BinRule.Scott -> 3.49 * std(finite) * n.toDouble().pow(-1.0 / 3)
            BinRule.Sturges -> (hi - lo) / (ln(n.toDouble()) / ln(2.0) + 1)
        }
        // The width is zero when all values between the quartiles are equal. Sturges then sets the count.
        val count = if (width > 0.0) ceil((hi - lo) / width).toInt().coerceIn(1, 100_000) else ceil(ln(n.toDouble()) / ln(2.0) + 1).toInt()
        return equalWidth(finite, lo, hi, count)
    }

    /** [count] equal bins from [lo] to [hi]. */
    public fun compute(values: DoubleArray, count: Int): BinResult {
        require(count >= 1) { "count must be 1 or more, got $count" }
        val finite = values.filter { it.isFinite() }.sorted().toDoubleArray()
        if (finite.isEmpty()) return BinResult(doubleArrayOf(0.0, 1.0), IntArray(1))
        val lo = finite.first()
        val hi = finite.last()
        return if (lo == hi) equalWidth(finite, lo - 0.5, hi + 0.5, count) else equalWidth(finite, lo, hi, count)
    }

    /**
     * Bins for integer data: each bin is centered on an integer and holds a whole number of integers, so a
     * bar sits over its value.
     */
    public fun integers(values: DoubleArray, maxBins: Int = 50): BinResult {
        val finite = values.filter { it.isFinite() }
        if (finite.isEmpty()) return BinResult(doubleArrayOf(-0.5, 0.5), IntArray(1))
        val lo = finite.min()
        val hi = finite.max()
        val step = max(1.0, ceil((hi - lo + 1) / maxBins))
        val count = ceil((hi - lo + 1) / step).toInt()
        val edges = DoubleArray(count + 1) { lo - 0.5 + it * step }
        val counts = IntArray(count)
        for (v in finite) counts[minOf(count - 1, floor((v - edges[0]) / step).toInt())]++
        return BinResult(edges, counts)
    }

    /** The number of finite [values] in each bin of [edges], which are the edges of equal bins. */
    internal fun count(values: DoubleArray, edges: DoubleArray): IntArray {
        val counts = IntArray(edges.size - 1)
        val norm = counts.size / (edges.last() - edges.first())
        for (v in values) if (v.isFinite()) counts[binOf(v, edges, norm)]++
        return counts
    }

    // The bin of a value, corrected for rounding at the edges, as NumPy does.
    private fun binOf(v: Double, edges: DoubleArray, norm: Double): Int {
        val last = edges.size - 2
        var i = ((v - edges[0]) * norm).toInt().coerceIn(0, last)
        if (i > 0 && v < edges[i]) i--
        if (i < last && v >= edges[i + 1]) i++
        return i
    }

    /** True when every finite value is a whole number. */
    public fun allIntegers(values: DoubleArray): Boolean = values.all { !it.isFinite() || it == floor(it) }

    // NumPy: edges = linspace(lo, hi, count + 1); a value goes to bin floor((v - lo) / (hi - lo) * count),
    // and the maximum goes to the last bin.
    private fun equalWidth(sorted: DoubleArray, lo: Double, hi: Double, count: Int): BinResult {
        val step = (hi - lo) / count
        val edges = DoubleArray(count + 1) { if (it == count) hi else it * step + lo }
        val counts = IntArray(count)
        val norm = count / (hi - lo)
        for (v in sorted) {
            counts[binOf(v, edges, norm)]++
        }
        return BinResult(edges, counts)
    }

    // Linear interpolation between the closest ranks, as NumPy `percentile` by default.
    internal fun quantile(sorted: DoubleArray, q: Double): Double {
        val pos = q * (sorted.size - 1)
        val i = floor(pos).toInt()
        val f = pos - i
        return if (i + 1 < sorted.size) sorted[i] + (sorted[i + 1] - sorted[i]) * f else sorted[i]
    }

    private fun std(v: DoubleArray): Double {
        val mean = v.average()
        return kotlin.math.sqrt(v.sumOf { (it - mean) * (it - mean) } / v.size)
    }
}

/**
 * Samples y = f(x) for a function mark. It takes [points] even samples and adds more where the curve bends.
 * Where f is not finite, the curve breaks.
 */
public object FunctionSampler {
    public fun sample(f: (Double) -> Double, from: Double, to: Double, points: Int = 400): Pair<DoubleArray, DoubleArray> =
        sample(f, from, to, points, ScaleTransform.Linear)

    /** Samples at even steps of the scale [transform], so a log axis gets as many samples in each decade. */
    public fun sample(f: (Double) -> Double, from: Double, to: Double, points: Int, transform: ScaleTransform): Pair<DoubleArray, DoubleArray> {
        val t0 = transform.forward(from)
        val t1 = transform.forward(to)
        require(t0.isFinite() && t1.isFinite()) { "the scale ${transform.name} cannot show the range from $from to $to" }
        val (ts, ys) = even({ t -> f(transform.inverse(t)) }, t0, t1, points)
        return DoubleArray(ts.size) { if (it == 0) from else if (it == ts.size - 1) to else transform.inverse(ts[it]) } to ys
    }

    private fun even(f: (Double) -> Double, from: Double, to: Double, points: Int): Pair<DoubleArray, DoubleArray> {
        require(points >= 2) { "points must be 2 or more, got $points" }
        val xs = ArrayList<Double>(points * 2)
        val ys = ArrayList<Double>(points * 2)
        var px = from
        var py = f(from)
        xs += px; ys += py
        for (i in 1 until points) {
            val x = from + (to - from) * i / (points - 1)
            val y = f(x)
            refine(f, px, py, x, y, 4, xs, ys)
            xs += x; ys += y
            px = x; py = y
        }
        return xs.toDoubleArray() to ys.toDoubleArray()
    }

    // Splits a segment while the midpoint is far from the chord, up to [depth] times.
    private fun refine(f: (Double) -> Double, x0: Double, y0: Double, x1: Double, y1: Double, depth: Int, xs: MutableList<Double>, ys: MutableList<Double>) {
        if (depth == 0) return
        val xm = (x0 + x1) / 2
        val ym = f(xm)
        val chord = (y0 + y1) / 2
        val scale = maxOf(kotlin.math.abs(y0), kotlin.math.abs(y1), 1e-12)
        val bends = !ym.isFinite() || !y0.isFinite() || !y1.isFinite() || kotlin.math.abs(ym - chord) > 0.01 * scale
        if (!bends) return
        refine(f, x0, y0, xm, ym, depth - 1, xs, ys)
        xs += xm; ys += ym
        refine(f, xm, ym, x1, y1, depth - 1, xs, ys)
    }
}
