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
        val words = plot.locale.words
        val live = plot.layers.filter { it.spec.stream != null }
        if (live.isNotEmpty()) {
            return words.livePlot + (plot.spec.title?.let { ": $it." } ?: ".") + " ${words.series(live.size, live.map { it.spec.name })}."
        }
        val parts = ArrayList<String>()
        val series = plot.layers.filter { it.spec.shape.ruleAxis == null }
        val kinds = series.map { it.spec.custom?.name ?: if (it.spec.raster?.image != null) "image" else it.spec.shape.title }.distinct()
        parts += words.plotOf(kinds.singleOrNull()) + (plot.spec.title?.let { ": $it." } ?: ".")
        val count = series.sumOf { l -> l.colorKeys?.categories?.filterNotNull()?.distinct()?.size?.takeIf { it > 1 } ?: 1 }
        parts += "${words.series(count)}."
        axisRange("x", plot, plot.x, series, isX = true)?.let { parts += it }
        axisRange("y", plot, plot.y, series, isX = false)?.let { parts += it }
        for (layer in series) describe(plot, layer)?.let { parts += it }
        plot.diagnostics.summary(words)?.let { parts += "$it." }
        return parts.joinToString(" ")
    }

    // A listener hears the range of the data, not the padded range of the axis.
    private fun axisRange(name: String, plot: BuiltPlot, scale: PositionScale, series: List<BuiltLayer>, isX: Boolean): String? {
        val title = (if (isX) plot.spec.x.title ?: plot.defaultTitle(Aes.X) else plot.spec.y.title ?: plot.defaultTitle(Aes.Y))?.let { "$name ($it)" } ?: name
        val words = plot.locale.words
        return when (scale) {
            is PositionScale.Continuous -> {
                val values = series.flatMap { l -> (if (isX) l.x else l.y)?.numbers?.take(l.n).orEmpty() }.filter { it.isFinite() }
                if (values.isEmpty()) null else words.range(title, scale.text(values.min()), scale.text(values.max())) + "."
            }
            is PositionScale.Time -> {
                val values = series.flatMap { l -> listOfNotNull((if (isX) l.x else l.y)?.plainNumbers()?.copyOf(l.n), l.xStart.takeIf { isX }, l.xEnd.takeIf { isX }).flatMap { it.asIterable() } }.filter { it.isFinite() }
                fun text(v: Double) = timeText(timeOf(v, scale.scale.unit), scale.scale.unit, scale.scale.zone, scale.locale)
                when {
                    values.isEmpty() -> null
                    values.min() == values.max() -> "$title: ${text(values.min())}."
                    else -> words.range(title, text(values.min()), text(values.max())) + "."
                }
            }
            is PositionScale.Category -> {
                val levels = scale.band.levels
                if (levels.size <= 6) "$title: ${levels.joinToString(", ")}." else words.categories(title, levels.size, levels.first(), levels.last()) + "."
            }
        }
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
        val words = plot.locale.words
        val parts = ArrayList<String>()
        if (layer.spec.shape.hasTrend && ordered.size >= 3) parts += trend(plot, layer, ordered, own)
        parts += words.lowest(plot.y.text(own[low]), valueText(layer.x, plot.x, low))
        parts += words.highest(plot.y.text(own[high]), valueText(layer.x, plot.x, high))
        if (layer.spec.shape.hasLastValue) parts += words.last(plot.y.text(own[last]))
        return "${layer.spec.name.replaceFirstChar { it.uppercase() }}: ${parts.joinToString(", ")}."
    }

    // Rising or falling when the correlation with x is at least 0.5. Otherwise flat when the values stay within
    // 10% of their mean, and no clear trend when they do not.
    private fun trend(plot: BuiltPlot, layer: BuiltLayer, rows: List<Int>, ys: DoubleArray): String {
        val words = plot.locale.words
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
        if (sxx == 0.0 || syy == 0.0 || range == 0.0) return words.flat
        val r = sxy / kotlin.math.sqrt(sxx * syy)
        return when {
            r >= 0.5 -> words.rising
            r <= -0.5 -> words.falling
            my != 0.0 && range / abs(my) < 0.1 -> words.flat
            else -> words.noClearTrend
        }
    }
}
