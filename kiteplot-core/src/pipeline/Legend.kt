/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.pipeline

import io.github.yuroyami.kiteplot.color.PlotColor
import io.github.yuroyami.kiteplot.format.Decimal
import io.github.yuroyami.kiteplot.format.NumberFormat
import io.github.yuroyami.kiteplot.mark.LegendKey
import io.github.yuroyami.kiteplot.scene.MarkerShape

/** One row of a legend. */
internal class LegendEntry(
    val series: String, val color: PlotColor, val key: LegendKey, val shape: MarkerShape, val dash: FloatArray?, val lineWidth: Float,
    /** For a custom mark: the code that draws its legend key. */
    val custom: io.github.yuroyami.kiteplot.CustomMark<*>? = null,
    /** A note after the label, such as "density". */
    val note: String? = null,
    /** What the entry shows, with math marks. */
    val label: String = series,
) {
    /** A hidden series keeps its legend entry, dimmed, so it can be shown again. */
    var hidden: Boolean = false

    /** The text the legend shows. */
    val text: String get() = if (note == null) label else "$label ($note)"
}

internal class LegendModel(val entries: List<LegendEntry>, val colorbar: ColorScales.Continuous?) {
    val isEmpty: Boolean get() = entries.isEmpty() && colorbar == null
}

/** The low, middle and high label of a colorbar with their values. */
internal fun colorbarLabels(bar: ColorScales.Continuous): List<Pair<Double, String>> {
    val d = bar.domain
    // The middle label is the value at the middle color, found by bisection, so it fits any norm.
    var lo = d.low
    var hi = d.high
    repeat(48) {
        val m = (lo + hi) / 2
        if (bar.scale.norm.normalize(m) < 0.5) lo = m else hi = m
    }
    val values = listOf(d.low, (lo + hi) / 2, d.high)
    return values.zip(NumberFormat.significant(3).formatAll(values.map { Decimal.of(it) }))
}
