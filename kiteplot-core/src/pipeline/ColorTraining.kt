/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.pipeline

import io.github.yuroyami.kiteplot.ColorNorm
import io.github.yuroyami.kiteplot.ColorRange
import io.github.yuroyami.kiteplot.ColorSteps
import io.github.yuroyami.kiteplot.color.ColorScale
import io.github.yuroyami.kiteplot.color.Colormap
import io.github.yuroyami.kiteplot.color.Norm
import io.github.yuroyami.kiteplot.format.NumberSymbols
import io.github.yuroyami.kiteplot.format.ValueUnit
import io.github.yuroyami.kiteplot.scale.Interval
import io.github.yuroyami.kiteplot.scale.Ticks
import io.github.yuroyami.kiteplot.stat.Distribution
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln

/** Trains the scale that colors by a number. One plot has one, and a figure with a shared legend has one for all panels. */
internal object ColorTraining {
    /** The scale for the values of [layers], which all color by a number. */
    fun train(layers: List<BuiltLayer>, colormap: Colormap, range: ColorRange?, symbols: NumberSymbols, unit: ValueUnit?, inDurations: Boolean): ColorScales.Continuous {
        var lo = Double.POSITIVE_INFINITY
        var hi = Double.NEGATIVE_INFINITY
        for (l in layers) l.colorKeys!!.numbers!!.forEach { if (it.isFinite()) { lo = minOf(lo, it); hi = maxOf(hi, it) } }
        if (lo > hi) { lo = 0.0; hi = 1.0 }
        val lowest = lo
        val highest = hi
        val center = range?.center
        if (center != null) {
            val reach = maxOf(abs(lo - center), abs(hi - center)).let { if (it > 0) it else 0.5 }
            lo = center - reach
            hi = center + reach
        }
        range?.min?.let { lo = it }
        range?.max?.let { hi = it }
        // The data can lie outside of the one end that is set.
        if (lo >= hi) { if (range?.min != null) hi = lo + 1 else if (range?.max != null) lo = hi - 1 else { lo -= 0.5; hi += 0.5 } }
        val kind = layers.firstNotNullOfOrNull { it.spec.raster?.norm ?: it.spec.stream?.raster?.norm } ?: ColorNorm.Linear
        val whole = layers.all { it.colorKeys!!.whole }
        val edges = range?.steps?.let { edges(it, lo, hi, range, kind, layers) }
        if (edges != null) return ColorScales.Continuous(
            ColorScale(Norm.steps(edges), colormap.bands(edges.size - 1)), Interval(edges.first(), edges.last()), whole, symbols, unit, even = false,
            hasUnder = lowest < edges.first(), hasOver = highest > edges.last(), inDurations = inDurations, edges = edges,
        )
        val norm = when {
            kind == ColorNorm.Log && lo > 0.0 -> Norm.log(lo, hi)
            kind == ColorNorm.EqualHistogram -> Norm.equalHistogram(sample(layers))
            center != null -> Norm.twoSlope(lo, center, hi)
            else -> Norm.linear(lo, hi)
        }
        return ColorScales.Continuous(
            ColorScale(norm, colormap), Interval(lo, hi), whole, symbols, unit, even = kind == ColorNorm.Linear,
            hasUnder = lowest < lo, hasOver = highest > hi, inDurations = inDurations,
        )
    }

    // The values where one color ends and the next one starts. Null when the data has too few different values for quantiles.
    private fun edges(steps: ColorSteps, lo: Double, hi: Double, range: ColorRange, kind: ColorNorm, layers: List<BuiltLayer>): List<Double>? = when {
        steps is ColorSteps.Edges -> steps.values
        steps is ColorSteps.Quantiles || kind == ColorNorm.EqualHistogram -> {
            val sorted = sample(layers).also { it.sort() }
            if (sorted.isEmpty()) null
            else (0..steps.count).map { Distribution.quantileOfSorted(sorted, it.toDouble() / steps.count) }.distinct().takeIf { it.size >= 2 }
        }
        kind == ColorNorm.Log && lo > 0.0 -> even(ln(lo), ln(hi), steps.count).mapIndexed { i, v -> if (i == 0) lo else if (i == steps.count) hi else exp(v) }
        else -> {
            val round = if (range.center == null) Ticks.linear(lo, hi, steps.count + 1, onlyLoose = true).map { it.toDouble() } else emptyList()
            // Round steps can start below an end that the user set. Then equal steps between the ends are right.
            if (round.size >= 2 && (range.min == null || round.first() == lo) && (range.max == null || round.last() == hi)) round else even(lo, hi, steps.count)
        }
    }

    private fun even(lo: Double, hi: Double, count: Int): MutableList<Double> = MutableList(count + 1) { if (it == count) hi else lo + (hi - lo) * it / count }

    // A copy of the values, or an even sample of a large grid.
    private fun sample(layers: List<BuiltLayer>): DoubleArray {
        val out = ArrayList<Double>()
        for (l in layers) {
            val grid = l.spec.raster?.grid
            if (grid != null) {
                val step = maxOf(1, grid.values.size / 65_536)
                for (i in grid.values.indices step step) grid.values[i].let { if (it.isFinite()) out += it.toDouble() }
            } else {
                l.colorKeys?.numbers?.forEach { if (it.isFinite()) out += it }
            }
        }
        return out.toDoubleArray()
    }
}
