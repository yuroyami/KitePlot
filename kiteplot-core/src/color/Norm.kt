/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.color

import io.github.yuroyami.kiteplot.KitePlotExtensionApi
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sign

/**
 * Maps a data value to a position from 0 to 1 for a [Colormap].
 *
 * A value below the range gives a position below 0, so the colormap shows its under color. A colorbar reads the
 * same norm as its mark, so the two always agree.
 */
@SubclassOptInRequired(KitePlotExtensionApi::class)
public abstract class Norm {
    /** The position of [value]. NaN stays NaN. */
    public abstract fun normalize(value: Double): Double

    public companion object {
        /** Linear from [min] to [max]. */
        public fun linear(min: Double, max: Double): Norm = Linear(min, max)

        /** Logarithmic from [min] to [max]. Both must be positive. Zero and negative values map to NaN. */
        public fun log(min: Double, max: Double): Norm = Log(min, max)

        /** Linear inside -[threshold] to [threshold] and logarithmic outside it. */
        public fun symlog(min: Double, max: Double, threshold: Double = 1.0): Norm = Symlog(min, max, threshold)

        /** `((v - min) / (max - min))^gamma`. */
        public fun power(min: Double, max: Double, gamma: Double): Norm = Power(min, max, gamma)

        /** Two linear slopes that meet at [center], which maps to 0.5. For diverging colormaps. */
        public fun twoSlope(min: Double, center: Double, max: Double): Norm = TwoSlope(min, center, max)

        /**
         * Gives each part between two of the rising [edges] the same share of the range. With [Colormap.bands] of one color for each
         * part, it makes a color scale in steps.
         */
        public fun steps(edges: List<Double>): Norm = Steps(edges.toDoubleArray())

        /**
         * Histogram equalization: each color gets about the same number of values. For data with a long tail,
         * such as counts in a density plot.
         */
        public fun equalHistogram(values: DoubleArray, bins: Int = 256): Norm = EqualHistogram(values, bins)
    }

    private class Linear(val min: Double, val max: Double) : Norm() {
        init { require(min != max) { "a norm needs two different ends, got $min twice" } }
        override fun normalize(value: Double): Double = (value - min) / (max - min)
    }

    private class Log(min: Double, max: Double) : Norm() {
        init { require(min > 0.0 && max > 0.0 && min != max) { "a log norm needs two different positive ends, got $min and $max" } }
        private val lo = log10(min)
        private val hi = log10(max)
        override fun normalize(value: Double): Double = if (value > 0.0) (log10(value) - lo) / (hi - lo) else Double.NaN
    }

    private class Symlog(min: Double, max: Double, val threshold: Double) : Norm() {
        init { require(threshold > 0.0 && min != max) { "a symlog norm needs a positive threshold and two different ends" } }
        private fun f(v: Double) = sign(v) * log10(1.0 + abs(v) / threshold)
        private val lo = f(min)
        private val hi = f(max)
        override fun normalize(value: Double): Double = (f(value) - lo) / (hi - lo)
    }

    private class Power(val min: Double, val max: Double, val gamma: Double) : Norm() {
        init { require(gamma > 0.0 && min != max) { "a power norm needs a positive gamma and two different ends" } }
        override fun normalize(value: Double): Double {
            val t = (value - min) / (max - min)
            return if (t <= 0.0 || t >= 1.0) t else t.pow(gamma)
        }
    }

    private class TwoSlope(val min: Double, val center: Double, val max: Double) : Norm() {
        init { require(min < center && center < max) { "two-slope needs min < center < max, got $min, $center, $max" } }
        override fun normalize(value: Double): Double =
            if (value <= center) 0.5 * (value - min) / (center - min) else 0.5 + 0.5 * (value - center) / (max - center)
    }

    private class Steps(val edges: DoubleArray) : Norm() {
        init { require(edges.size >= 2 && (1 until edges.size).all { edges[it - 1] < edges[it] }) { "steps need two or more rising edges, got ${edges.toList()}" } }

        override fun normalize(value: Double): Double {
            if (value.isNaN()) return Double.NaN
            if (value < edges.first()) return -0.01
            if (value > edges.last()) return 1.01
            var lo = 0
            var hi = edges.size - 1
            while (hi - lo > 1) {
                val mid = (lo + hi) ushr 1
                if (edges[mid] <= value) lo = mid else hi = mid
            }
            return (lo + (value - edges[lo]) / (edges[hi] - edges[lo])) / (edges.size - 1)
        }
    }

    private class EqualHistogram(values: DoubleArray, bins: Int) : Norm() {
        private val edges: DoubleArray

        init {
            require(bins >= 2) { "bins must be 2 or more, got $bins" }
            val sorted = values.filter { it.isFinite() }.sorted()
            require(sorted.isNotEmpty()) { "histogram equalization needs at least one finite value" }
            edges = DoubleArray(bins + 1) { i -> sorted[minOf(sorted.size - 1, (i.toLong() * (sorted.size - 1) / bins).toInt())] }
        }

        override fun normalize(value: Double): Double {
            if (value.isNaN()) return Double.NaN
            if (value < edges.first()) return -0.01
            if (value > edges.last()) return 1.01
            var lo = 0
            var hi = edges.size - 1
            while (hi - lo > 1) {
                val mid = (lo + hi) ushr 1
                if (edges[mid] <= value) lo = mid else hi = mid
            }
            val span = edges[hi] - edges[lo]
            val f = if (span > 0.0) (value - edges[lo]) / span else 0.0
            return (lo + f) / (edges.size - 1)
        }
    }
}

/** A color for each value: [norm], then [colormap]. */
public class ColorScale(public val norm: Norm, public val colormap: Colormap) {
    /** The color of [value]. */
    public fun colorOf(value: Double): PlotColor = colormap.map(norm.normalize(value))
}
