/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot

import io.github.yuroyami.kiteplot.color.PlotColor

// Recipes: common chart types built from the marks. Each one is a plain function that adds layers, so it
// combines with other layers and styles like any mark.

/** A lollipop chart: for each category of [x], a stem from zero up to [y] with a dot at the end. */
public fun <T> CartesianScope.lollipop(
    data: List<T>, x: (T) -> Any?, y: (T) -> Number, style: LayerScope<T>.() -> Unit = {},
) {
    addLayer(MarkKind.Range, data, null, rowChannel(x, ScaleKind.Category), rowChannel<T>({ y(it).toDouble() }, ScaleKind.Continuous), {
        yMin { 0.0 }
        yMax { y(it).toDouble() }
        capWidth = 0f
        style()
    })
}

/**
 * A dumbbell chart: for each category of [x], a dot at [from], a dot at [to] and a gray bar between them. The
 * legend names the two dots [fromLabel] and [toLabel]. Call `flip()` to run the categories down the side.
 */
public fun <T> CartesianScope.dumbbell(
    data: List<T>, x: (T) -> Any?, from: (T) -> Number, to: (T) -> Number, fromLabel: String = "Before", toLabel: String = "After",
) {
    addLayer(MarkKind.Range, data, null, rowChannel(x, ScaleKind.Category), rowChannel<T>({ Double.NaN }, ScaleKind.Continuous), {
        yMin { from(it).toDouble() }
        yMax { to(it).toDouble() }
        capWidth = 0f
        lineWidth = 3f
        color(PlotColor.rgb(0xBDBDBD))
        showInLegend = false
    })
    addLayer(MarkKind.Point, data, null, rowChannel(x, ScaleKind.Category), rowChannel<T>({ from(it).toDouble() }, ScaleKind.Continuous), { name = fromLabel })
    addLayer(MarkKind.Point, data, null, rowChannel(x, ScaleKind.Category), rowChannel<T>({ to(it).toDouble() }, ScaleKind.Continuous), { name = toLabel })
}

/** A slope chart: for each [series], a line with dots from one category of [x] to the next, such as two years. */
public fun <T> CartesianScope.slope(data: List<T>, x: (T) -> Any?, y: (T) -> Number, series: (T) -> Any?) {
    addLayer(MarkKind.Line, data, null, rowChannel(x, ScaleKind.Category), rowChannel<T>({ y(it).toDouble() }, ScaleKind.Continuous), {
        colorBy { series(it)?.toString() }
    })
    addLayer(MarkKind.Point, data, null, rowChannel(x, ScaleKind.Category), rowChannel<T>({ y(it).toDouble() }, ScaleKind.Continuous), {
        colorBy { series(it)?.toString() }
    })
}

/**
 * A bump chart: the [rank] of each [series] over [x], with rank 1 at the top. It reverses the y axis on top of
 * any yAxis settings.
 */
public inline fun <T, reified X> CartesianScope.bump(data: List<T>, noinline x: (T) -> X, noinline rank: (T) -> Int, noinline series: (T) -> Any?) {
    addLayer(MarkKind.Line, data, null, rowChannel(x, scaleKindOf(X::class)), rowChannel<T>({ rank(it).toDouble() }, ScaleKind.Continuous), {
        colorBy { series(it)?.toString() }
        lineWidth = 3f
    })
    addLayer(MarkKind.Point, data, null, rowChannel(x, scaleKindOf(X::class)), rowChannel<T>({ rank(it).toDouble() }, ScaleKind.Continuous), {
        colorBy { series(it)?.toString() }
        size(9f)
    })
    yAxisForRecipe = { it.reversed() }
}

/** A strip chart: every value of [y] as a dot in its category of [x], spread sideways so equal values stay apart. */
public fun <T> CartesianScope.strip(data: List<T>, x: (T) -> Any?, y: (T) -> Number, style: LayerScope<T>.() -> Unit = {}) {
    addLayer(MarkKind.Point, data, null, rowChannel(x, ScaleKind.Category), rowChannel<T>({ y(it).toDouble() }, ScaleKind.Continuous), {
        jitter(width = 0.5f)
        alpha(0.7f)
        style()
    })
}

@PublishedApi
internal class WaterfallStep(val label: String, val start: Double, val end: Double, val kind: Int)

/**
 * A waterfall chart: each row of [delta] is a bar that starts where the one before it ended, [up] when it
 * adds and [down] when it takes away. With [total], a last bar of that name shows the end value in [totalColor].
 */
public fun <T> CartesianScope.waterfall(
    data: List<T>, x: (T) -> Any?, delta: (T) -> Number, total: String? = "Total",
    up: PlotColor = PlotColor.rgb(0x26A69A), down: PlotColor = PlotColor.rgb(0xEF5350), totalColor: PlotColor = PlotColor.rgb(0x5C6BC0),
) {
    var level = 0.0
    val steps = ArrayList<WaterfallStep>()
    for (row in data) {
        val d = delta(row).toDouble()
        if (!d.isFinite()) continue
        steps += WaterfallStep(x(row).toString(), level, level + d, if (d >= 0) 0 else 1)
        level += d
    }
    if (total != null) steps += WaterfallStep(total, 0.0, level, 2)
    addLayer(MarkKind.Bar, steps, null, rowChannel<WaterfallStep>({ it.label }, ScaleKind.Category), rowChannel<WaterfallStep>({ it.end }, ScaleKind.Continuous), {
        yMin { it.start }
        color { when (it.kind) { 0 -> up; 1 -> down; else -> totalColor } }
        showInLegend = false
    })
}

/**
 * A funnel chart: one centered bar per [stage], as wide as its [value], from the first stage at the top. It
 * flips the plot and hides the value axis, on top of any axis settings.
 */
public fun <T> CartesianScope.funnel(data: List<T>, stage: (T) -> Any?, value: (T) -> Number, style: LayerScope<T>.() -> Unit = {}) {
    addLayer(MarkKind.Bar, data, null, rowChannel(stage, ScaleKind.Category), rowChannel<T>({ value(it).toDouble() / 2 }, ScaleKind.Continuous), {
        yMin { -value(it).toDouble() / 2 }
        style()
    })
    flip()
    xAxisForRecipe = { it.reversed() }
    yAxisForRecipe = { it.hidden() }
}
