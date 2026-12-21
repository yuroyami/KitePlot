/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.pipeline

import io.github.yuroyami.kiteplot.text.math.MathText.plain
import io.github.yuroyami.kiteplot.MarkKind
import io.github.yuroyami.kiteplot.ScaleKind
import io.github.yuroyami.kiteplot.format.NumberFormat
import kotlin.math.abs

/**
 * Writes the screen reader summary of a plot from its data: the type, the title, the series, the axis ranges,
 * and for each series its trend, extremes and last value. It ends with the values the plot does not show.
 */
internal object Summary {
    private val number = NumberFormat.significant(4)

    fun of(plot: BuiltPlot): String {
        plot.spec.description?.let { return it }
        // A live plot changes on each frame, so its summary names the series and not the values.
        val live = plot.layers.filter { it.spec.stream != null }
        if (live.isNotEmpty()) {
            val names = live.joinToString(", ") { plain(it.spec.name) }
            return "Live line plot" + (plot.spec.title?.let { ": ${plain(it)}." } ?: ".") + " ${live.size} series: $names."
        }
        val parts = ArrayList<String>()
        val series = plot.layers.filter { it.spec.mark != MarkKind.HRule && it.spec.mark != MarkKind.VRule }
        val kinds = series.map { it.spec.custom?.name ?: if (it.spec.raster?.image != null) "image" else kindName(it.spec.mark) }.distinct()
        val head = (if (kinds.size == 1) kinds[0].replaceFirstChar { it.uppercase() } else "Plot") + " plot"
        parts += head + (plot.spec.title?.let { ": ${plain(it)}." } ?: ".")
        val count = series.sumOf { l -> l.colorKeys?.categories?.filterNotNull()?.distinct()?.size?.takeIf { it > 1 } ?: 1 }
        parts += if (count == 1) "1 series." else "$count series."
        axisRange("x", plot, plot.x, series, isX = true)?.let { parts += it }
        axisRange("y", plot, plot.y, series, isX = false)?.let { parts += it }
        for (layer in series) describe(plot, layer)?.let { parts += it }
        plot.diagnostics.summary()?.let { parts += "$it." }
        return parts.joinToString(" ")
    }

    private fun kindName(mark: MarkKind): String = when (mark) {
        MarkKind.Point -> "scatter"
        MarkKind.Custom -> "custom"
        MarkKind.Line, MarkKind.Function -> "line"
        MarkKind.Area -> "area"
        MarkKind.Bar -> "bar"
        MarkKind.Text -> "text"
        MarkKind.HRule, MarkKind.VRule -> "rule"
        MarkKind.Tile, MarkKind.Raster -> "heatmap"
        MarkKind.Stream -> "live line"
        MarkKind.Box -> "box"
        MarkKind.Violin -> "violin"
        MarkKind.Range -> "error bar"
        MarkKind.Hex -> "hexagon"
        MarkKind.Mesh -> "filled contour"
        MarkKind.Polygon -> "polygon"
        MarkKind.Candle -> "candlestick"
        MarkKind.Segment -> "segment"
        MarkKind.Trail -> "trail"
    }

    // A listener hears the range of the data, not the padded range of the axis.
    private fun axisRange(name: String, plot: BuiltPlot, scale: PositionScale, series: List<BuiltLayer>, isX: Boolean): String? {
        val title = (if (isX) plot.spec.x.title else plot.spec.y.title)?.let { "$name (${plain(it)})" } ?: name
        return when (scale) {
            is PositionScale.Continuous -> {
                val values = series.flatMap { l -> (if (isX) l.x else l.y)?.numbers?.take(l.n).orEmpty() }.filter { it.isFinite() }
                if (values.isEmpty()) null else "$title from ${number.format(values.min())} to ${number.format(values.max())}."
            }
            is PositionScale.Time -> "$title from ${timeText(scale.scale.start, scale)} to ${timeText(scale.scale.end, scale)}."
            is PositionScale.Category -> {
                val levels = scale.band.levels
                if (levels.size <= 6) "$title: ${levels.joinToString(", ")}." else "$title: ${levels.size} categories, ${levels.first()} to ${levels.last()}."
            }
        }
    }

    // Trend, extremes and last value of one series, for a continuous y.
    private fun describe(plot: BuiltPlot, layer: BuiltLayer): String? {
        val ys = layer.y?.takeIf { it.kind == ScaleKind.Continuous }?.numbers ?: return null
        val own = DoubleArray(layer.n) { i ->
            val lower = layer.yMin?.get(i)
            if (layer.spec.position is io.github.yuroyami.kiteplot.PositionSpec.Stack && lower != null) ys[i] - lower else ys[i]
        }
        val rows = (0 until layer.n).filter { own[it].isFinite() && layer.x?.let { x -> plot.x.position(x, it).isFinite() } == true }
        if (rows.isEmpty()) return null
        val ordered = rows.sortedBy { plot.x.position(layer.x!!, it) }
        val low = rows.minBy { own[it] }
        val high = rows.maxBy { own[it] }
        val last = ordered.last()
        val parts = ArrayList<String>()
        if (layer.spec.mark != MarkKind.Bar && layer.spec.mark != MarkKind.Point && ordered.size >= 3) parts += trend(plot, layer, ordered, own)
        parts += "lowest ${number.format(own[low])} at ${valueText(layer.x, plot.x, low)}"
        parts += "highest ${number.format(own[high])} at ${valueText(layer.x, plot.x, high)}"
        if (layer.spec.mark == MarkKind.Line || layer.spec.mark == MarkKind.Area) parts += "last ${number.format(own[last])}"
        return "${plain(layer.spec.name).replaceFirstChar { it.uppercase() }}: ${parts.joinToString(", ")}."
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
