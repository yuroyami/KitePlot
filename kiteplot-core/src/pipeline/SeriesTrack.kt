/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.pipeline

import io.github.yuroyami.kiteplot.mark.MarkFrame
import io.github.yuroyami.kiteplot.mark.shape

/**
 * The rows of one series that a [PlotFrame] shows, in the order of the data.
 *
 * @property series the name of the layer, as in [PlotHit.series].
 * @property label the color category of the rows when the layer has a track for each, else the name of the layer.
 * @property x where each row lies on the x axis, from 0 to 1.
 * @property y where each row lies on the y axis, from 0 at the lower end to 1. NaN for a missing value.
 * @property zero where the value 0 lies on the y axis. It can be outside of 0 to 1. NaN when the axis has no zero, as a log axis.
 */
public class SeriesTrack internal constructor(
    public val series: String, public val label: String, private val rows: IntArray, public val x: DoubleArray, public val y: DoubleArray, public val zero: Double,
) {
    /** The index of [mark] in [x] and [y], or -1. */
    public fun indexOf(mark: PlotHit): Int = if (mark.series == series) rows.indexOf(mark.row) else -1

    override fun toString(): String = "SeriesTrack($label, ${x.size} rows)"

    internal companion object {
        /** The tracks of the layer of [frame]. */
        fun of(frame: MarkFrame): List<SeriesTrack> {
            val layer = frame.layer
            if (frame.isHidden || !frame.spec.shape.hasRows || layer.x == null || layer.y == null) return emptyList()
            // A row outside of the view is left out. A row in view without a value is a gap.
            val shown = (0 until layer.n).filter { i -> frame.u(i) in 0.0..1.0 && frame.v(i).let { it.isNaN() || it in 0.0..1.0 } }
            if (shown.isEmpty()) return emptyList()
            val zero = (frame.plot.y as? PositionScale.Continuous)?.positionOf(0.0)?.takeIf { it.isFinite() } ?: Double.NaN
            fun track(label: String, rows: IntArray) =
                SeriesTrack(frame.spec.name, label, rows, DoubleArray(rows.size) { frame.u(rows[it]) }, DoubleArray(rows.size) { frame.v(rows[it]) }, zero)
            if (!isSplit(frame, shown)) return listOf(track(frame.spec.name, shown.toIntArray()))
            return shown.groupBy { layer.rows.groupOf(it) }.values.map { rows -> track(frame.groupText(rows[0]).ifEmpty { frame.spec.name }, rows.toIntArray()) }
        }

        // Bars with a color each are one series. Groups that share an x value, as lines do, are not.
        private fun isSplit(frame: MarkFrame, rows: List<Int>): Boolean {
            if (frame.layer.groupCount < 2) return false
            if (frame.spec.shape.colorsByGroup) return true
            val groupAt = HashMap<Double, Int>()
            return rows.any { i -> frame.layer.rows.groupOf(i).let { groupAt.getOrPut(frame.u(i)) { it } != it } }
        }
    }
}
