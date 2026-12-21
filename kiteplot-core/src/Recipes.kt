/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot

import io.github.yuroyami.kiteplot.color.PlotColor
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.sin
import kotlin.math.sqrt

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

/**
 * A Gantt chart: one bar per [task] from [start] to [end], with the first task at the top. [start] and [end]
 * are times, dates or numbers. It flips the plot and reverses the task axis, on top of any axis settings.
 */
public inline fun <T, reified S> CartesianScope.gantt(
    data: List<T>, noinline task: (T) -> Any?, noinline start: (T) -> S, noinline end: (T) -> S, noinline style: LayerScope<T>.() -> Unit = {},
) {
    addLayer(MarkKind.Bar, data, null, rowChannel(task, ScaleKind.Category), rowChannel(end, scaleKindOf(S::class)), {
        yMin(start)
        style()
    })
    flip()
    xAxisForRecipe = { it.reversed() }
}

/**
 * A slope field of dy/dx = [slope] (x, y): a short line at each point of a [count] by [count] grid over [x] and
 * [y], in the direction of the slope there.
 */
public fun CartesianScope.slopeField(
    x: ClosedFloatingPointRange<Double>, y: ClosedFloatingPointRange<Double>, count: Int = 20,
    style: LayerScope<DoubleArray>.() -> Unit = {}, slope: (Double, Double) -> Double,
) {
    require(count >= 2) { "count must be 2 or more, got $count" }
    val sx = (x.endInclusive - x.start) / count
    val sy = (y.endInclusive - y.start) / count
    val rows = ArrayList<DoubleArray>(count * count)
    for (j in 0 until count) for (i in 0 until count) {
        val cx = x.start + (i + 0.5) * sx
        val cy = y.start + (j + 0.5) * sy
        val m = slope(cx, cy)
        if (!m.isFinite()) continue
        // The direction in cell units, so every line is 70% of a cell long whatever the aspect of the cells.
        val ux = 1.0; val uy = m * sx / sy
        val len = sqrt(ux * ux + uy * uy)
        val hx = 0.35 * ux / len * sx; val hy = 0.35 * uy / len * sy
        rows += doubleArrayOf(cx - hx, cy - hy, cx + hx, cy + hy)
    }
    addLayer(MarkKind.Segment, rows, null, rowChannel<DoubleArray>({ it[0] }, ScaleKind.Continuous), rowChannel<DoubleArray>({ it[1] }, ScaleKind.Continuous), {
        xEnd { it[2] }
        yEnd { it[3] }
        showInLegend = false
        style()
    })
}

/** A parametric curve: the points ([x] (t), [y] (t)) for [points] values of t from [from] to [to], in order. */
public fun CartesianScope.parametric(
    from: Double, to: Double, points: Int = 400, style: LayerScope<DoubleArray>.() -> Unit = {}, x: (Double) -> Double, y: (Double) -> Double,
) {
    require(points >= 2) { "points must be 2 or more, got $points" }
    val rows = List(points) { val t = from + (to - from) * it / (points - 1); doubleArrayOf(x(t), y(t)) }
    addLayer(MarkKind.Line, rows, null, rowChannel<DoubleArray>({ it[0] }, ScaleKind.Continuous), rowChannel<DoubleArray>({ it[1] }, ScaleKind.Continuous), {
        showInLegend = false
        style()
    }, StatSpec.InOrder)
}

/**
 * An implicit curve: the points where [f] (x, y) equals [level], over [x] and [y]. [f] is sampled on a grid of
 * [gridSize] cells per side, so a detail smaller than a cell can be lost.
 */
public fun CartesianScope.implicit(
    x: ClosedFloatingPointRange<Double>, y: ClosedFloatingPointRange<Double>, level: Double = 0.0, gridSize: Int = 200,
    style: LayerScope<TableRow>.() -> Unit = {}, f: (Double, Double) -> Double,
) {
    require(gridSize >= 8) { "gridSize must be 8 or more, got $gridSize" }
    val sx = (x.endInclusive - x.start) / gridSize
    val sy = (y.endInclusive - y.start) / gridSize
    val values = FloatArray(gridSize * gridSize) { f(x.start + (it % gridSize + 0.5) * sx, y.start + (it / gridSize + 0.5) * sy).toFloat() }
    contour(ValueGrid(gridSize, gridSize, values), x, y, levels = doubleArrayOf(level), style = { showInLegend = false; style() })
}

/**
 * The covariance ellipse of the points: the region that holds the share [level] of a 2D normal with the same
 * mean and covariance. With [group], one ellipse per group, in the group's color. A group needs 3 points.
 */
public fun <T> CartesianScope.errorEllipse(
    data: List<T>, x: (T) -> Number, y: (T) -> Number, level: Double = 0.95, group: ((T) -> Any?)? = null, points: Int = 120,
) {
    require(level > 0.0 && level < 1.0) { "level must be between 0 and 1, got $level" }
    // The squared radius of a 2D normal that holds the share [level]: the chi-squared quantile with 2 degrees of freedom.
    val r = sqrt(-2 * ln(1 - level))
    val rows = ArrayList<Triple<String, Double, Double>>()
    for ((key, members) in data.groupBy { group?.invoke(it)?.toString() ?: "" }) {
        val px = members.map { x(it).toDouble() }; val py = members.map { y(it).toDouble() }
        val keep = px.indices.filter { px[it].isFinite() && py[it].isFinite() }
        val n = keep.size
        if (n < 3) continue
        val mx = keep.sumOf { px[it] } / n; val my = keep.sumOf { py[it] } / n
        var a = 0.0; var b = 0.0; var d = 0.0
        for (i in keep) { a += (px[i] - mx) * (px[i] - mx); b += (px[i] - mx) * (py[i] - my); d += (py[i] - my) * (py[i] - my) }
        a /= n - 1; b /= n - 1; d /= n - 1
        // The Cholesky factor L of the covariance maps the unit circle onto the ellipse.
        if (a <= 0.0) continue
        val l11 = sqrt(a); val l21 = b / l11; val l22sq = d - l21 * l21
        if (l22sq <= 0.0) continue
        val l22 = sqrt(l22sq)
        for (k in 0..points) {
            val t = 2 * kotlin.math.PI * k / points
            val c = cos(t) * r; val s = sin(t) * r
            rows += Triple(key, mx + l11 * c, my + l21 * c + l22 * s)
        }
    }
    addLayer(MarkKind.Polygon, rows, null, rowChannel<Triple<String, Double, Double>>({ it.second }, ScaleKind.Continuous),
        rowChannel<Triple<String, Double, Double>>({ it.third }, ScaleKind.Continuous), {
            if (group != null) colorBy { it.first } else this.group { it.first }
            alpha(0.25f)
        })
}

/**
 * A calendar heatmap: one tile per day of [date], in a column per week and a row per weekday, Monday at the
 * top, colored by [value]. It reverses the weekday axis on top of any axis settings.
 */
public fun <T> CartesianScope.calendarHeatmap(data: List<T>, date: (T) -> LocalDate, value: (T) -> Number, style: LayerScope<T>.() -> Unit = {}) {
    tileLayer(data,
        rowChannel<T>({ val d = date(it); d.minus(d.dayOfWeek.ordinal - DayOfWeek.MONDAY.ordinal, DateTimeUnit.DAY) }, ScaleKind.Time),
        rowChannel<T>({ Weekday.entries[date(it).dayOfWeek.ordinal] }, ScaleKind.Category),
        rowChannel<T>({ value(it).toDouble() }, ScaleKind.Continuous), style)
    yAxisForRecipe = { it.reversed() }
}

// An enum keeps its order on a category axis, so the weekdays run from Monday whatever the first date is.
internal enum class Weekday { Mon, Tue, Wed, Thu, Fri, Sat, Sun }
