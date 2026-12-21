/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.scale

import io.github.yuroyami.kiteplot.format.Decimal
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
     * Log ticks: one at each power of [base] inside the range, or every n-th power when there are too many.
     * Below one decade, the ticks fall back to [linear] ticks in data space.
     */
    public fun log(min: Double, max: Double, count: Int = 5, base: Double = 10.0): List<Decimal> {
        require(min > 0.0 && max > 0.0) { "log ticks need a positive range, got $min..$max" }
        val lo = min(min, max)
        val hi = max(min, max)
        val first = ceil(log10(lo) / log10(base) - 1e-9).toInt()
        val last = floor(log10(hi) / log10(base) + 1e-9).toInt()
        if (last - first < 1) return linear(lo, hi, count)
        val every = max(1, ceil((last - first + 1).toDouble() / count).toInt())
        val out = ArrayList<Decimal>()
        var p = first
        while (p <= last) {
            out += if (base == 10.0) Decimal.of(1L, p) else Decimal.of(base.pow(p))
            p += every
        }
        return out
    }

    /** The minor ticks of a base-10 log axis: 2 to 9 times each power of ten inside the range. */
    public fun logMinor(min: Double, max: Double): List<Decimal> {
        val lo = min(min, max)
        val hi = max(min, max)
        val out = ArrayList<Decimal>()
        for (p in floor(log10(lo)).toInt()..ceil(log10(hi)).toInt()) {
            for (d in 2L..9L) {
                val v = Decimal.of(d, p)
                if (v.toDouble() in lo..hi) out += v
            }
        }
        return out
    }

    /**
     * Minor ticks between each pair of [majors], [subdivisions] parts to a step. The majors must be evenly
     * spaced. Subdivisions of 2, 4, 5 and 10 give exact values.
     */
    public fun minor(majors: List<Decimal>, subdivisions: Int = 5): List<Decimal> {
        require(subdivisions >= 2) { "subdivisions must be 2 or more, got $subdivisions" }
        if (majors.size < 2) return emptyList()
        val e = majors.minOf { it.exponent } - 2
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
        repeat(d.exponent - exponent) { m *= 10L }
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
                    var z = ceil(log10(delta)).toInt()
                    var zSteps = 0
                    while (zSteps++ < 40) {
                        val step = j * q * 10.0.pow(z)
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
        return 1.0 - 0.5 * ((dmax - lmax).pow(2) + (dmin - lmin).pow(2)) / (0.1 * range).pow(2)
    }

    private fun coverageMax(dmin: Double, dmax: Double, span: Double): Double {
        val range = dmax - dmin
        if (span <= range) return 1.0
        val half = (span - range) / 2
        return 1.0 - 0.5 * (2 * half * half) / (0.1 * range).pow(2)
    }

    private fun density(k: Int, m: Int, dmin: Double, dmax: Double, lmin: Double, lmax: Double): Double {
        val r = (k - 1) / (lmax - lmin)
        val rt = (m - 1) / (max(lmax, dmax) - min(dmin, lmin))
        return 2.0 - max(r / rt, rt / r)
    }

    private fun densityMax(k: Int, m: Int): Double = if (k >= m) 2.0 - (k - 1.0) / (m - 1.0) else 1.0
}
