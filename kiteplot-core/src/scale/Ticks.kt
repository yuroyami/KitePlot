/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.scale

import io.github.yuroyami.kiteplot.format.Decimal
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

/** Tick generators for continuous scales. Every tick is an exact [Decimal]. */
public object Ticks {
    // The step mantissas of the extended algorithm in order of preference, times 10 so they are whole numbers.
    private val Q = intArrayOf(10, 50, 20, 25, 40, 30)
    private const val W_SIMPLICITY = 0.25
    private const val W_COVERAGE = 0.2
    private const val W_DENSITY = 0.5
    private const val W_LEGIBILITY = 0.05

    /**
     * The number of ticks that fits an axis of [length] dp: about one tick per 70 dp across and one per 45 dp
     * down, and never fewer than 2.
     */
    public fun targetCount(length: Double, horizontal: Boolean): Int =
        max(2, (length / if (horizontal) 70.0 else 45.0).roundToInt() + 1)

    /**
     * Linear ticks for the range [min] to [max], about [count] of them, from the extended Wilkinson algorithm
     * (Talbot, Lin and Hanrahan, InfoVis 2010). The search scores simplicity, coverage and density.
     *
     * With [onlyLoose], the ticks cover the whole range. Otherwise they may stop inside it.
     */
    public fun linear(min: Double, max: Double, count: Int = 5, onlyLoose: Boolean = false): List<Decimal> {
        require(min.isFinite() && max.isFinite()) { "tick range must be finite, got $min..$max" }
        require(count >= 2) { "count must be 2 or more, got $count" }
        val dmin = min(min, max)
        val dmax = max(min, max)
        if (dmin == dmax) return listOf(Decimal.of(dmin))
        val best = search(dmin, dmax, count, onlyLoose) ?: return listOf(Decimal.of(dmin), Decimal.of(dmax))
        return List(best.k) { i -> Decimal.of((best.start + i.toLong() * best.j) * Q[best.qi], best.z - 1) }
    }

    /**
     * Log ticks: one at each power of [base] inside the range, or at every n-th power when there are too many.
     * A range of about two decades or less has too few powers, so its ticks are 1, 2 and 5 times each power, or
     * [linear] ticks.
     */
    public fun log(min: Double, max: Double, count: Int = 5, base: Double = 10.0): List<Decimal> {
        require(min > 0.0 && max > 0.0) { "log ticks need a positive range, got $min..$max" }
        val lo = min(min, max)
        val hi = max(min, max)
        val a = log10(lo) / log10(base)
        val b = log10(hi) / log10(base)
        val first = ceil(min(a, b) - 1e-9).toInt()
        val last = floor(max(a, b) + 1e-9).toInt()
        val powers = last - first + 1
        if (powers <= 2 && base == 10.0) {
            val steps = (first - 1..last).flatMap { p -> longArrayOf(1, 2, 5).map { Decimal.of(it, p) } }.filter { it.toDouble() in lo..hi }
            if (steps.size in 3..count + 3) return steps
        }
        if (powers < 2) return linear(lo, hi, count)
        val every = max(1, ceil(powers.toDouble() / count).toInt())
        // Multiples of the step keep the ticks in place while the axis pans.
        return (first..last).filter { it.mod(every) == 0 }.map { if (base == 10.0) Decimal.of(1L, it) else Decimal.of(base.pow(it)) }
    }

    /**
     * The minor ticks of a base-10 log axis: 2 to 9 times each power of ten inside the range. Over more than ten
     * decades they are the powers of ten.
     */
    public fun logMinor(min: Double, max: Double): List<Decimal> {
        val lo = min(min, max)
        val hi = max(min, max)
        val powers = Decimal.floorLog10(lo)..Decimal.ceilLog10(hi)
        val steps = if (powers.last - powers.first > 11) 1L..1L else 2L..9L
        return powers.flatMap { p -> steps.map { Decimal.of(it, p) } }.filter { it.toDouble() in lo..hi }
    }

    /**
     * Ticks for any [transform]: the [linear] ones when they are spread well over the axis. Otherwise the roundest
     * number in each of [count] equal parts of the axis.
     */
    internal fun spread(transform: ScaleTransform, min: Double, max: Double, count: Int): List<Decimal> {
        val axis = Axis(transform, min(min, max), max(min, max))
        val even = linear(axis.lo, axis.hi, count).filter { axis.shows(it) }
        if (axis.isDegenerate || axis.isWellSpread(even, count)) return even
        val round = (0 until count).mapNotNull { k -> roundest(axis.at(k.toDouble() / count), axis.at((k + 1.0) / count)) }
        val out = axis.thin(round, count)
        return if (out.size >= 2) out else even
    }

    /**
     * About [count] ticks inside [min] to [max] for a colorbar. [valueAt] gives the value at a share of the bar and [shareOf] turns it
     * back. The [linear] ticks when the bar is even, else the roundest number in each of [count] equal parts of the bar.
     */
    internal fun alongBar(min: Double, max: Double, count: Int, whole: Boolean, valueAt: (Double) -> Double, shareOf: (Double) -> Double): List<Decimal> {
        val isEven = (1..3).all { abs(shareOf(min + (max - min) * it / 4) - it / 4.0) < 1e-6 }
        if (!isEven) {
            val round = (0 until count).mapNotNull { k -> roundest(valueAt(k.toDouble() / count), valueAt((k + 1.0) / count)) }.distinctBy { it.toDouble() }
            if (round.size >= 2) return round
        }
        fun inside(n: Int) = linear(min, max, n).filter { it.toDouble() in min..max }
        if (whole) (count downTo 2).firstNotNullOfOrNull { n -> inside(n).takeIf { t -> t.size >= 2 && t.all { it.toDouble() == floor(it.toDouble()) } } }?.let { return it }
        return (count..count + 6).firstNotNullOfOrNull { n -> inside(n).takeIf { it.size >= 2 } } ?: listOf(Decimal.significant(min, 3), Decimal.significant(max, 3))
    }

    /** Ticks for an axis that is linear near zero and logarithmic beyond [threshold]: zero and powers of ten on both sides. */
    internal fun symmetricLog(transform: ScaleTransform, threshold: Double, min: Double, max: Double, count: Int): List<Decimal> {
        val axis = Axis(transform, min(min, max), max(min, max))
        val far = max(abs(axis.lo), abs(axis.hi))
        if (axis.lo > threshold) return log(axis.lo, axis.hi, count)
        if (axis.hi < -threshold) return log(-axis.hi, -axis.lo, count).map { Decimal.of(-it.mantissa, it.exponent) }.asReversed()
        if (far <= 10 * threshold) return spread(transform, min, max, count)
        val from = ceil(log10(threshold) - 1e-9).toInt()
        val to = floor(log10(far) + 1e-9).toInt()
        val sides = (if (axis.hi > threshold) 1 else 0) + (if (axis.lo < -threshold) 1 else 0)
        val every = max(1, ceil((to - from + 1.0) * sides / count).toInt())
        val powers = (from..to).filter { (to - it) % every == 0 }.flatMap { listOf(Decimal.of(1L, it), Decimal.of(-1L, it)) }
        return axis.thin(powers + Decimal.of(0L), count)
    }

    /** Ticks for shares between 0 and 1: 0.5, and the powers of ten away from both ends, such as 0.01 and 0.99. */
    internal fun logit(transform: ScaleTransform, min: Double, max: Double, count: Int): List<Decimal> {
        val axis = Axis(transform, min(min, max), max(min, max))
        val low = floor(-log10(axis.lo) + 1e-9).toInt().coerceIn(0, 17)
        val high = floor(-log10(1.0 - axis.hi) + 1e-9).toInt().coerceIn(0, 17)
        val every = max(1, ceil((low + high + 1.0) / count).toInt())
        val out = (1..max(low, high)).filter { it % every == 0 }.flatMap { listOf(Decimal.of(1L, -it), Decimal.of(pow10(it) - 1, -it)) } + Decimal.of(5L, -1)
        val shown = axis.thin(out, count)
        return if (shown.size >= 3) shown else spread(transform, min, max, count)
    }

    /** [linear] ticks for an axis with gaps: one step for the whole axis, and no tick inside a gap. */
    internal fun broken(transform: AxisBreaks, min: Double, max: Double, count: Int): List<Decimal> {
        val axis = Axis(transform, min(min, max), max(min, max))
        val even = linear(0.0, abs(axis.b - axis.a).takeIf { it > 0.0 && it.isFinite() } ?: return linear(axis.lo, axis.hi, count), count)
        val step = stepOf(even) ?: return even
        val size = step.toDouble()
        val out = ArrayList<Decimal>()
        var from = axis.lo
        for (gap in transform.breaks + Interval(Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY)) {
            val end = min(gap.start, axis.hi)
            if (end >= from) for (k in ceil(from / size - 1e-9).toLong()..floor(end / size + 1e-9).toLong()) out += Decimal.of(k * step.mantissa, step.exponent)
            from = max(from, gap.end)
        }
        return axis.thin(out, count)
    }

    /** Whether [ticks] are at equal steps. */
    internal fun isEven(ticks: List<Decimal>): Boolean {
        if (ticks.size < 3) return ticks.size == 2
        val step = ticks[1].toDouble() - ticks[0].toDouble()
        return (2 until ticks.size).all { abs(ticks[it].toDouble() - ticks[it - 1].toDouble() - step) <= 1e-6 * abs(step) }
    }

    // The exact distance between the first two ticks.
    private fun stepOf(ticks: List<Decimal>): Decimal? {
        if (ticks.size < 2) return null
        val e = ticks.filter { it.mantissa != 0L }.minOf { it.exponent }
        return Decimal.of(scaled(ticks[1], e) - scaled(ticks[0], e), e)
    }

    private fun pow10(n: Int): Long = (1..n).fold(1L) { v, _ -> v * 10 }

    // The roundest number between two values: zero, then a power of ten, then 5, 2 and the other digits.
    private fun roundest(from: Double, to: Double): Decimal? {
        val lo = min(from, to)
        val hi = max(from, to)
        if (!lo.isFinite() || !hi.isFinite()) return null
        if (lo <= 0.0 && hi >= 0.0) return Decimal.of(0L)
        val m0 = min(abs(lo), abs(hi))
        val m1 = max(abs(lo), abs(hi))
        val top = Decimal.floorLog10(m1)
        for (p in top downTo top - 15) {
            val step = Decimal.pow10(p)
            val digits = ceil(m0 / step - 1e-9).toLong()..floor(m1 / step + 1e-9).toLong()
            if (digits.isEmpty()) continue
            val middle = (m0 + m1) / 2 / step
            val best = digits.minWith(compareBy<Long> { d -> if (d % 10 == 0L || d == 1L) 0 else if (d % 5 == 0L) 1 else if (d == 2L) 2 else 3 }.thenBy { abs(it - middle) })
            return Decimal.of(if (lo < 0) -best else best, p)
        }
        return null
    }

    /** An axis from [lo] to [hi] through [transform], for ticks that must look evenly spread. */
    private class Axis(val transform: ScaleTransform, val lo: Double, val hi: Double) {
        val a = transform.forward(lo)
        val b = transform.forward(hi)
        val isDegenerate: Boolean get() = !a.isFinite() || !b.isFinite() || a == b

        fun at(p: Double): Double = transform.inverse(a + (b - a) * p).coerceIn(lo, hi)
        fun place(d: Decimal): Double = (transform.forward(d.toDouble()) - a) / (b - a)
        fun shows(d: Decimal): Boolean = isDegenerate || place(d) in -1e-9..1 + 1e-9

        fun isWellSpread(ticks: List<Decimal>, count: Int): Boolean {
            if (ticks.size < 3) return false
            val places = ticks.map { place(it) }.sorted()
            val gaps = places.zipWithNext { x, y -> y - x }
            return gaps.min() >= 0.3 / count && max(gaps.max(), max(places.first(), 1 - places.last())) <= 0.55
        }

        // Drops a tick that is too close to a rounder neighbor.
        fun thin(ticks: List<Decimal>, count: Int): List<Decimal> {
            val out = ArrayList<Decimal>()
            for (t in ticks.distinct().filter { shows(it) }.sorted()) {
                val last = out.lastOrNull()
                if (last == null || abs(place(t) - place(last)) >= 0.35 / count) out += t
                else if (roughness(t) < roughness(last)) out[out.size - 1] = t
            }
            return out
        }

        private fun roughness(d: Decimal): Int = if (d.mantissa == 0L) 0 else d.digits.length * 10 + (if (d.digits.last() == '1' && d.digits.length == 1) 0 else 1)
    }

    /**
     * Minor ticks between each pair of [majors], [subdivisions] parts to a step. The majors must be evenly
     * spaced. Subdivisions of 2, 4, 5 and 10 give exact values.
     */
    public fun minor(majors: List<Decimal>, subdivisions: Int = 5): List<Decimal> {
        require(subdivisions >= 2) { "subdivisions must be 2 or more, got $subdivisions" }
        if (majors.size < 2) return emptyList()
        // Zero has no exponent of its own. Two more digits leave room for the subdivisions.
        val e = (majors.filter { it.mantissa != 0L }.minOfOrNull { it.exponent } ?: return emptyList()) - 2
        if (majors.any { it.mantissa != 0L && it.digits.length + it.exponent - e > 18 }) return emptyList()
        val out = ArrayList<Decimal>()
        for (i in 0 until majors.size - 1) {
            val a = scaled(majors[i], e)
            val d = scaled(majors[i + 1], e) - a
            if (d % subdivisions != 0L) return emptyList()
            for (s in 1 until subdivisions) out += Decimal.of(a + d / subdivisions * s, e)
        }
        return out
    }

    private fun scaled(d: Decimal, exponent: Int): Long {
        var m = d.mantissa
        if (m != 0L) repeat(d.exponent - exponent) { m *= 10L }
        return m
    }

    private class Best(val qi: Int, val j: Long, val start: Long, val z: Int, val k: Int, val score: Double)

    private fun search(dmin: Double, dmax: Double, m: Int, onlyLoose: Boolean): Best? {
        var best: Best? = null
        var bestScore = -2.0
        var j = 1L
        jLoop@ while (j <= 64) {
            for (qi in Q.indices) {
                val q = Q[qi] / 10.0
                val sm = simplicityMax(qi, j)
                if (W_SIMPLICITY * sm + W_COVERAGE + W_DENSITY + W_LEGIBILITY < bestScore) break@jLoop
                var k = 2
                while (k <= 100) {
                    val dm = densityMax(k, m)
                    if (W_SIMPLICITY * sm + W_COVERAGE + W_DENSITY * dm + W_LEGIBILITY < bestScore) break
                    val delta = (dmax - dmin) / (k + 1) / j / q
                    var z = Decimal.ceilLog10(delta)
                    var zSteps = 0
                    while (zSteps++ < 40) {
                        val step = j * q * Decimal.pow10(z)
                        val cm = coverageMax(dmin, dmax, step * (k - 1))
                        if (W_SIMPLICITY * sm + W_COVERAGE * cm + W_DENSITY * dm + W_LEGIBILITY < bestScore) break
                        val minStart = floor(dmax / step).toLong() * j - (k - 1) * j
                        val maxStart = ceil(dmin / step).toLong() * j
                        if (minStart <= maxStart) {
                            for (start in minStart..maxStart) {
                                val lmin = start * (step / j)
                                val lmax = lmin + step * (k - 1)
                                val s = simplicity(qi, j, start, lmin, lmax)
                                val c = coverage(dmin, dmax, lmin, lmax)
                                val g = density(k, m, dmin, dmax, lmin, lmax)
                                val score = W_SIMPLICITY * s + W_COVERAGE * c + W_DENSITY * g + W_LEGIBILITY
                                if (score > bestScore && (!onlyLoose || (lmin <= dmin && lmax >= dmax))) {
                                    bestScore = score
                                    best = Best(qi, j, start, z, k, score)
                                }
                            }
                        }
                        z++
                    }
                    k++
                }
            }
            j++
        }
        return best
    }

    private fun simplicity(qi: Int, j: Long, start: Long, lmin: Double, lmax: Double): Double {
        // The range holds zero as a tick when the first tick index is a multiple of j.
        val v = if (start % j == 0L && lmin <= 0.0 && lmax >= 0.0) 1.0 else 0.0
        return 1.0 - qi.toDouble() / (Q.size - 1) - j + v
    }

    private fun simplicityMax(qi: Int, j: Long): Double = 1.0 - qi.toDouble() / (Q.size - 1) - j + 1.0

    private fun coverage(dmin: Double, dmax: Double, lmin: Double, lmax: Double): Double {
        val range = dmax - dmin
        return 1.0 - 0.5 * (square(dmax - lmax) + square(dmin - lmin)) / square(0.1 * range)
    }

    // `pow(2)` can differ in the last bit between two processors. A product never does.
    private fun square(v: Double): Double = v * v

    private fun coverageMax(dmin: Double, dmax: Double, span: Double): Double {
        val range = dmax - dmin
        if (span <= range) return 1.0
        val half = (span - range) / 2
        return 1.0 - 0.5 * (2 * half * half) / square(0.1 * range)
    }

    private fun density(k: Int, m: Int, dmin: Double, dmax: Double, lmin: Double, lmax: Double): Double {
        val r = (k - 1) / (lmax - lmin)
        val rt = (m - 1) / (max(lmax, dmax) - min(dmin, lmin))
        return 2.0 - max(r / rt, rt / r)
    }

    private fun densityMax(k: Int, m: Int): Double = if (k >= m) 2.0 - (k - 1.0) / (m - 1.0) else 1.0
}
