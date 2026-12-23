/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.pipeline

import io.github.yuroyami.kiteplot.Aes
import io.github.yuroyami.kiteplot.ScaleKind
import io.github.yuroyami.kiteplot.mark.shape
import kotlin.math.abs

/**
 * Writes the screen reader summary of a plot from its data: the type, the title, the series, the axis ranges,
 * and for each series its trend, extremes and last value. It ends with the values the plot does not show.
 */
internal object Summary {

    fun of(plot: BuiltPlot): String {
        plot.spec.description?.let { return it }
        // A live plot changes on each frame, so its summary names the series and not the values.
        val live = plot.layers.filter { it.spec.stream != null }
        if (live.isNotEmpty()) {
            val names = live.joinToString(", ") { it.spec.name }
            return "Live line plot" + (plot.spec.title?.let { ": $it." } ?: ".") + " ${live.size} series: $names."
        }
        val parts = ArrayList<String>()
        val series = plot.layers.filter { it.spec.shape.ruleAxis == null }
        val kinds = series.map { it.spec.custom?.name ?: if (it.spec.raster?.image != null) "image" else it.spec.shape.title }.distinct()
        val head = (if (kinds.size == 1) kinds[0].replaceFirstChar { it.uppercase() } else "Plot") + " plot"
        parts += head + (plot.spec.title?.let { ": $it." } ?: ".")
        val count = series.sumOf { l -> l.colorKeys?.categories?.filterNotNull()?.distinct()?.size?.takeIf { it > 1 } ?: 1 }
        parts += if (count == 1) "1 series." else "$count series."
        axisRange("x", plot, plot.x, series, isX = true)?.let { parts += it }
        axisRange("y", plot, plot.y, series, isX = false)?.let { parts += it }
        for (layer in series) describe(plot, layer)?.let { parts += it }
        plot.diagnostics.summary()?.let { parts += "$it." }
        return parts.joinToString(" ")
    }

    // A listener hears the range of the data, not the padded range of the axis.
    private fun axisRange(name: String, plot: BuiltPlot, scale: PositionScale, series: List<BuiltLayer>, isX: Boolean): String? {
        val title = (if (isX) plot.spec.x.title ?: plot.defaultTitle(Aes.X) else plot.spec.y.title ?: plot.defaultTitle(Aes.Y))?.let { "$name ($it)" } ?: name
        return when (scale) {
            is PositionScale.Continuous -> {
                val values = series.flatMap { l -> (if (isX) l.x else l.y)?.numbers?.take(l.n).orEmpty() }.filter { it.isFinite() }
                if (values.isEmpty()) null else "$title from ${scale.text(values.min())} to ${scale.text(values.max())}."
            }
            is PositionScale.Time -> singleDay(scale, series, isX)?.let { "$title: $it." } ?: "$title from ${timeText(scale.scale.start, scale.scale.unit, scale.scale.zone)} to ${timeText(scale.scale.end, scale.scale.unit, scale.scale.zone)}."
            is PositionScale.Category -> {
                val levels = scale.band.levels
                if (levels.size <= 6) "$title: ${levels.joinToString(", ")}." else "$title: ${levels.size} categories, ${levels.first()} to ${levels.last()}."
            }
        }
    }

    // The only date in the data. The axis around it is wider.
    private fun singleDay(scale: PositionScale.Time, series: List<BuiltLayer>, isX: Boolean): String? {
        if (!scale.daily || series.any { it.xStart != null }) return null
        val place = series.flatMap { l -> (if (isX) l.x else l.y)?.let { r -> List(l.n) { millisOf(r.times!![it], r.unit) }.filter { it.isFinite() } }.orEmpty() }.distinct().singleOrNull()
        return place?.let { timeText(timeOf(it, scale.scale.unit), scale.scale.unit, scale.scale.zone) }
    }

    // Trend, extremes and last value of one series, for a continuous y.
    private fun describe(plot: BuiltPlot, layer: BuiltLayer): String? {
        val ys = layer.y?.takeIf { it.kind == ScaleKind.Continuous }?.numbers ?: return null
        val own = DoubleArray(layer.n) { i ->
            val lower = layer.yMin?.get(i)
            if (layer.position is io.github.yuroyami.kiteplot.PositionSpec.Stack && lower != null) ys[i] - lower else ys[i]
        }
        val rows = (0 until layer.n).filter { own[it].isFinite() && layer.x?.let { x -> plot.x.position(x, it).isFinite() } == true }
        if (rows.isEmpty()) return null
        val ordered = rows.sortedBy { plot.x.position(layer.x!!, it) }
        val low = rows.minBy { own[it] }
        val high = rows.maxBy { own[it] }
        val last = ordered.last()
        val parts = ArrayList<String>()
        if (layer.spec.shape.hasTrend && ordered.size >= 3) parts += trend(plot, layer, ordered, own)
        parts += "lowest ${plot.y.text(own[low])} at ${valueText(layer.x, plot.x, low)}"
        parts += "highest ${plot.y.text(own[high])} at ${valueText(layer.x, plot.x, high)}"
        if (layer.spec.shape.hasLastValue) parts += "last ${plot.y.text(own[last])}"
        return "${layer.spec.name.replaceFirstChar { it.uppercase() }}: ${parts.joinToString(", ")}."
    }

    // Rising or falling when the correlation with x is at least 0.5. Otherwise flat when the values stay within
    // 10% of their mean, and no clear trend when they do not.
    private fun trend(plot: BuiltPlot, layer: BuiltLayer, rows: List<Int>, ys: DoubleArray): String {
        val xs = rows.map { plot.x.position(layer.x!!, it) }
        val vs = rows.map { ys[it] }
        val mx = xs.average()
        val my = vs.average()
        var sxy = 0.0
        var sxx = 0.0
        var syy = 0.0
        for (k in xs.indices) {
            sxy += (xs[k] - mx) * (vs[k] - my)
            sxx += (xs[k] - mx) * (xs[k] - mx)
            syy += (vs[k] - my) * (vs[k] - my)
        }
        val range = vs.max() - vs.min()
        if (sxx == 0.0 || syy == 0.0 || range == 0.0) return "flat"
        val r = sxy / kotlin.math.sqrt(sxx * syy)
        return when {
            r >= 0.5 -> "rising"
            r <= -0.5 -> "falling"
            my != 0.0 && range / abs(my) < 0.1 -> "flat"
            else -> "no clear trend"
        }
    }
}
