/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot

import io.github.yuroyami.kiteplot.format.NumberFormat
import io.github.yuroyami.kiteplot.format.TickLabels
import io.github.yuroyami.kiteplot.scale.Ticks
import io.github.yuroyami.kiteplot.scene.TextAnchor

/**
 * One axis of [parallel]. Its range is the range of [value], or [min] to [max] when they are set.
 *
 * @property reversed true puts the largest value at the bottom. It helps when small values are good, such as a price.
 */
public class ParallelAxis<T>(
    public val name: String, public val min: Double? = null, public val max: Double? = null, public val reversed: Boolean = false, public val value: (T) -> Double,
) {
    /** The range that [data] needs. */
    internal fun range(data: List<T>): ClosedFloatingPointRange<Double> {
        val values = data.map(value).filter { it.isFinite() }
        val low = min ?: values.minOrNull() ?: 0.0
        val high = max ?: values.maxOrNull() ?: 1.0
        require(low <= high) { "the axis $name runs from $low to $high" }
        return if (low == high) low - 0.5..high + 0.5 else low..high
    }

    /** The place of a value on the axis, from 0 at the bottom to 1 at the top. */
    internal fun place(v: Double, range: ClosedFloatingPointRange<Double>): Double =
        ((v - range.start) / (range.endInclusive - range.start)).let { if (reversed) 1 - it else it }

    /** The value at a place. */
    internal fun valueAt(place: Double, range: ClosedFloatingPointRange<Double>): Double =
        range.start + (if (reversed) 1 - place else place) * (range.endInclusive - range.start)
}

/**
 * Parallel coordinates: an upright axis for each of [axes], and a line for each row that crosses every axis at its value. It
 * shows many numbers of a row at once. Color the lines with `colorBy`. A missing value leaves a gap in the line.
 */
public fun <T> CartesianScope.parallel(data: List<T>, axes: List<ParallelAxis<T>>, style: ShapeScope<T>.() -> Unit = {}) {
    require(axes.size >= 2) { "parallel coordinates need 2 axes or more, got ${axes.size}" }
    val ranges = axes.map { it.range(data) }
    xAxis { hide(); limits(-0.35, axes.size - 0.65) }
    yAxis { hide(); limits(-0.04, 1.12) }
    shape(data, { row ->
        val lines = ArrayList<DoubleArray>()
        var line = ArrayList<Double>()
        for ((i, axis) in axes.withIndex()) {
            val v = axis.value(row)
            if (v.isFinite()) { line += i.toDouble(); line += axis.place(v, ranges[i]) }
            if ((!v.isFinite() || i == axes.size - 1) && line.isNotEmpty()) {
                if (line.size > 2) lines += line.toDoubleArray()
                line = ArrayList()
            }
        }
        PlotShape(emptyList(), lines)
    }) {
        lineWidth(1.2f)
        describe { row -> axes.joinToString(", ") { a -> "${a.name} ${a.value(row).let { if (it.isFinite()) NumberFormat.significant(4).format(it) else "missing" }}" } }
        style()
    }
    drawAbovePanel {
        for ((i, axis) in axes.withIndex()) {
            val bottom = at(i.toDouble(), 0.0) ?: continue
            val top = at(i.toDouble(), 1.0) ?: continue
            line(bottom.x, bottom.y, top.x, top.y, theme.axisLine.color, 1f)
            text(axis.name, top.x, top.y - 6f, theme.typography.axisTitle, TextAnchor(TextAnchor.Horizontal.Center, TextAnchor.Vertical.Bottom))
            val ticks = Ticks.linear(ranges[i].start, ranges[i].endInclusive, 5).filter { it.toDouble() in ranges[i] }
            for ((tick, label) in ticks.zip(TickLabels.of(ticks))) {
                val p = at(i.toDouble(), axis.place(tick.toDouble(), ranges[i])) ?: continue
                line(p.x - 4f, p.y, p.x, p.y, theme.axisLine.color, 1f)
                text(label, p.x - 6f, p.y, theme.typography.tickLabel, TextAnchor.MiddleEnd)
            }
        }
    }
}
