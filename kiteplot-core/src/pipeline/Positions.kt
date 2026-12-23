/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.pipeline

import io.github.yuroyami.kiteplot.LayerSpec
import io.github.yuroyami.kiteplot.PositionSpec
import io.github.yuroyami.kiteplot.mark.shape
import kotlin.math.abs

/** Places the groups of a layer: on each other, or side by side. */
internal object Positions {
    /**
     * The position of a layer with [rows]. Without a setting, groups that a stat counted stack, and boxes, violins
     * and summaries go side by side, because on top of each other they would hide each other.
     */
    fun of(spec: LayerSpec, rows: Rows): PositionSpec =
        if (spec.position != PositionSpec.Identity || rows.groupCount < 2) spec.position else spec.shape.defaultPosition(spec.stat)

    /**
     * Stacks the groups at each x in group order, so a group has the same place in every stack. Positive and
     * negative values stack apart, on opposite sides of zero. A row that [skip] names takes no room.
     * A centered stack then moves so that its middle is at zero.
     */
    fun stack(rows: Rows, stack: PositionSpec.Stack, skip: (Int) -> Boolean = { false }): Rows {
        val x = rows.x ?: return rows
        val y = rows.y?.numbers ?: return rows
        val total = HashMap<Any, Double>()
        fun takes(i: Int) = y[i].isFinite() && !skip(i)
        if (stack.normalize) for (i in 0 until rows.n) {
            val at = x.place(i) ?: continue
            if (takes(i)) total[at] = (total[at] ?: 0.0) + abs(y[i])
        }
        val up = HashMap<Any, Double>()
        val down = HashMap<Any, Double>()
        val lower = DoubleArray(rows.n) { Double.NaN }
        val upper = DoubleArray(rows.n) { Double.NaN }
        for (g in 0 until rows.groupCount) for (i in rows.members(g)) {
            val at = x.place(i) ?: continue
            if (!takes(i)) continue
            val v = if (stack.normalize) total.getValue(at).let { t -> if (t > 0) y[i] / t else 0.0 } else y[i]
            val side = if (v >= 0) up else down
            val base = side[at] ?: 0.0
            lower[i] = base
            upper[i] = base + v
            side[at] = base + v
        }
        if (stack.centered) for (i in 0 until rows.n) {
            val at = x.place(i) ?: continue
            val middle = ((up[at] ?: 0.0) + (down[at] ?: 0.0)) / 2
            lower[i] -= middle
            upper[i] -= middle
        }
        return rows.copy(y = Values(upper, whole = rows.y?.whole == true && !stack.normalize && !stack.centered), yMin = lower)
    }

    /** The number of places side by side at one x: 1 when no x holds two groups. */
    fun slots(rows: Rows): Int {
        val x = rows.x
        if (x == null || rows.groupCount < 2) return 1
        val first = HashMap<Any, Int>()
        for (i in 0 until rows.n) {
            val at = x.place(i) ?: continue
            if (first.getOrPut(at) { rows.groupOf(i) } != rows.groupOf(i)) return rows.groupCount
        }
        return 1
    }
}

/** The room on the x axis for each row of a layer: its bin, its band, or the gap around its value. */
internal class Slots(private val plot: BuiltPlot, private val layer: BuiltLayer) {
    private val count = layer.slots
    private val padding = (layer.position as? PositionSpec.Dodge)?.padding ?: 0f

    // The smallest gap between two values of x on screen, for marks on a number or time axis.
    private val gap: Double by lazy {
        val x = layer.x
        (if (x == null) null else smallestStep(DoubleArray(layer.n) { plot.x.position(x, it) })) ?: 0.1
    }

    /** The left and right end that [find] set, from 0 to 1. */
    var start = 0.0
        private set
    var end = 0.0
        private set

    /** Sets [start] and [end] for row [i]. False when the row has no place on the axis. */
    fun find(i: Int): Boolean {
        val scale = plot.x
        val x = layer.x ?: return false
        val xStart = layer.xStart
        if (xStart == null && scale is PositionScale.Category) {
            val level = scale.indexOf(x.categories?.get(i))
            if (level < 0) return false
            // The slots are cut before the axis turns around, so a reversed axis mirrors them.
            cut(scale.band.start(level), scale.band.start(level) + scale.band.bandwidth, layer.rows.groupOf(i))
            start = scale.toWindow(start); end = scale.toWindow(end)
            if (scale.reversed) { start = 1 - start; end = 1 - end }
            return true
        }
        if (xStart != null) {
            // On a reversed axis the bin runs from right to left, so its slots do too.
            cut(scale.edgeOf(xStart[i]), scale.edgeOf(layer.xEnd!![i]), layer.rows.groupOf(i))
        } else {
            val center = scale.position(x, i)
            if (!center.isFinite()) return false
            cut(center - gap * 0.4, center + gap * 0.4, if (scale.reversed) count - 1 - layer.rows.groupOf(i) else layer.rows.groupOf(i))
        }
        return true
    }

    private fun cut(from: Double, to: Double, group: Int) {
        start = from; end = to
        if (count < 2) return
        val width = (to - from) / count
        start = from + width * (group + padding / 2)
        end = from + width * (group + 1 - padding / 2)
    }

    /** The middle of the slot of row [i] from 0 to 1, or NaN. Without a dodge it is the position of its x. */
    fun center(i: Int): Double = when {
        count < 2 -> layer.x?.let { plot.x.position(it, i) } ?: Double.NaN
        find(i) -> (start + end) / 2
        else -> Double.NaN
    }

    /** True when groups sit side by side. */
    val dodged: Boolean get() = count > 1
}
