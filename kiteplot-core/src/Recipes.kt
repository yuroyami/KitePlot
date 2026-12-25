/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot

import io.github.yuroyami.kiteplot.color.PlotColor
import io.github.yuroyami.kiteplot.scale.ScaleTransform
import io.github.yuroyami.kiteplot.scene.MarkerShape
import io.github.yuroyami.kiteplot.stat.BoxStats
import io.github.yuroyami.kiteplot.stat.Distribution
import io.github.yuroyami.kiteplot.stat.Kde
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
    data: List<T>, x: (T) -> Any?, y: (T) -> Number, style: StrokeScope<T>.() -> Unit = {},
) {
    addLayer(MarkKind.Range, data, null, rowChannel(x, ScaleKind.Category), rowChannel<T>({ y(it).toDouble() }, ScaleKind.Continuous), StrokeScope<T>().apply {
        setScaled(Aes.YMin, { 0.0 }, ScaleKind.Continuous)
        setScaled(Aes.YMax, { y(it).toDouble() }, ScaleKind.Continuous)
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
    addLayer(MarkKind.Range, data, null, rowChannel(x, ScaleKind.Category), rowChannel<T>({ Double.NaN }, ScaleKind.Continuous), StrokeScope<T>().apply {
        setScaled(Aes.YMin, { from(it).toDouble() }, ScaleKind.Continuous)
        setScaled(Aes.YMax, { to(it).toDouble() }, ScaleKind.Continuous)
        capWidth = 0f
        lineWidth = 3f
        color(PlotColor.rgb(0xBDBDBD))
        showInLegend = false
    })
    addLayer(MarkKind.Point, data, null, rowChannel(x, ScaleKind.Category), rowChannel<T>({ from(it).toDouble() }, ScaleKind.Continuous), PointScope<T>().apply { name = fromLabel })
    addLayer(MarkKind.Point, data, null, rowChannel(x, ScaleKind.Category), rowChannel<T>({ to(it).toDouble() }, ScaleKind.Continuous), PointScope<T>().apply { name = toLabel })
}

/** A slope chart: for each [series], a line with dots from one category of [x] to the next, such as two years. */
public fun <T> CartesianScope.slope(data: List<T>, x: (T) -> Any?, y: (T) -> Number, series: (T) -> Any?) {
    addLayer(MarkKind.Line, data, null, rowChannel(x, ScaleKind.Category), rowChannel<T>({ y(it).toDouble() }, ScaleKind.Continuous), LineScope<T>().apply {
        colorBy { row -> series(row)?.let { levelKey(it) } }
    })
    addLayer(MarkKind.Point, data, null, rowChannel(x, ScaleKind.Category), rowChannel<T>({ y(it).toDouble() }, ScaleKind.Continuous), PointScope<T>().apply {
        colorBy { row -> series(row)?.let { levelKey(it) } }
    })
}

/**
 * A bump chart: the [rank] of each [series] over [x], with rank 1 at the top. It reverses the y axis on top of
 * any yAxis settings.
 */
public inline fun <T, reified X> CartesianScope.bump(data: List<T>, noinline x: (T) -> X, noinline rank: (T) -> Int, noinline series: (T) -> Any?) {
    addLayer(MarkKind.Line, data, null, rowChannel(x, scaleKindOf(X::class)), rowChannel(rank, ScaleKind.Continuous), LineScope<T>().apply {
        colorBy { row -> series(row)?.let { levelKey(it) } }
        lineWidth = 3f
    })
    addLayer(MarkKind.Point, data, null, rowChannel(x, scaleKindOf(X::class)), rowChannel(rank, ScaleKind.Continuous), PointScope<T>().apply {
        colorBy { row -> series(row)?.let { levelKey(it) } }
        size(9f)
    })
    yAxisForRecipe = { it.reversed() }
}

/** A strip chart: every value of [y] as a dot in its category of [x], spread sideways so equal values stay apart. */
public fun <T> CartesianScope.strip(data: List<T>, x: (T) -> Any?, y: (T) -> Number, style: PointScope<T>.() -> Unit = {}) {
    addLayer(MarkKind.Point, data, null, rowChannel(x, ScaleKind.Category), rowChannel<T>({ y(it).toDouble() }, ScaleKind.Continuous), PointScope<T>().apply {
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
    addLayer(MarkKind.Bar, steps, null, rowChannel<WaterfallStep>({ it.label }, ScaleKind.Category), rowChannel<WaterfallStep>({ it.end }, ScaleKind.Continuous), BarScope<WaterfallStep>().apply {
        setScaled(Aes.YMin, { it.start }, ScaleKind.Continuous)
        color { when (it.kind) { 0 -> up; 1 -> down; else -> totalColor } }
        showInLegend = false
    })
}

/**
 * A funnel chart: one centered bar per [stage], as wide as its [value], from the first stage at the top. It
 * flips the plot and hides the value axis, on top of any axis settings.
 */
public fun <T> CartesianScope.funnel(data: List<T>, stage: (T) -> Any?, value: (T) -> Number, style: BinScope<T>.() -> Unit = {}) {
    addLayer(MarkKind.Bar, data, null, rowChannel(stage, ScaleKind.Category), rowChannel<T>({ value(it).toDouble() / 2 }, ScaleKind.Continuous), BinScope<T>().apply {
        setScaled(Aes.YMin, { -value(it).toDouble() / 2 }, ScaleKind.Continuous)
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
    data: List<T>, noinline task: (T) -> Any?, noinline start: (T) -> S, noinline end: (T) -> S, noinline style: BinScope<T>.() -> Unit = {},
) {
    addLayer(MarkKind.Bar, data, null, rowChannel(task, ScaleKind.Category), rowChannel(end, scaleKindOf(S::class)), BinScope<T>().apply {
        setScaled(Aes.YMin, start, scaleKindOf(S::class))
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
    style: SegmentScope<DoubleArray>.() -> Unit = {}, slope: (Double, Double) -> Double,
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
    addLayer(MarkKind.Segment, rows, null, rowChannel<DoubleArray>({ it[0] }, ScaleKind.Continuous), rowChannel<DoubleArray>({ it[1] }, ScaleKind.Continuous), SegmentScope<DoubleArray>().apply {
        setScaled(Aes.XEnd, { it[2] }, ScaleKind.Continuous)
        setScaled(Aes.YEnd, { it[3] }, ScaleKind.Continuous)
        showInLegend = false
        style()
    })
}

/** A parametric curve: the points ([x] (t), [y] (t)) for [points] values of t from [from] to [to], in order. */
public fun CartesianScope.parametric(
    from: Double, to: Double, points: Int = 400, style: CurveScope<DoubleArray>.() -> Unit = {}, x: (Double) -> Double, y: (Double) -> Double,
) {
    require(points >= 2) { "points must be 2 or more, got $points" }
    val rows = List(points) { val t = from + (to - from) * it / (points - 1); doubleArrayOf(x(t), y(t)) }
    addLayer(MarkKind.Line, rows, null, rowChannel<DoubleArray>({ it[0] }, ScaleKind.Continuous), rowChannel<DoubleArray>({ it[1] }, ScaleKind.Continuous), CurveScope<DoubleArray>().apply {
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
    style: SegmentScope<TableRow>.() -> Unit = {}, f: (Double, Double) -> Double,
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
        rowChannel<Triple<String, Double, Double>>({ it.third }, ScaleKind.Continuous), StrokeScope<Triple<String, Double, Double>>().apply {
            if (group != null) colorBy { it.first } else this.group { it.first }
        })
}

/**
 * A calendar heatmap: one tile per day of [date], in a column per week and a row per weekday, Monday at the
 * top, colored by [value]. It reverses the weekday axis on top of any axis settings.
 */
public fun <T> CartesianScope.calendarHeatmap(data: List<T>, date: (T) -> LocalDate, value: (T) -> Number, style: LayerScope<T>.() -> Unit = {}) {
    tileLayer(data, null,
        rowChannel<T>({ val d = date(it); d.minus(d.dayOfWeek.ordinal - DayOfWeek.MONDAY.ordinal, DateTimeUnit.DAY) }, ScaleKind.Time),
        rowChannel<T>({ Weekday.entries[date(it).dayOfWeek.ordinal] }, ScaleKind.Category),
        rowChannel<T>({ value(it).toDouble() }, ScaleKind.Continuous), style)
    yAxisForRecipe = { it.reversed() }
}

// An enum keeps its order on a category axis, so the weekdays run from Monday whatever the first date is.
internal enum class Weekday { Mon, Tue, Wed, Thu, Fri, Sat, Sun }

@PublishedApi
internal class Ridge(val name: String, val x: Double, val base: Double, val top: Double)

// The density of each group on one grid, scaled so the highest peak of all groups is [height] rows tall.
// The first group gets the top row. A group with fewer than 2 finite values is left out.
private fun <T> ridges(data: List<T>, group: (T) -> Any?, value: (T) -> Number, height: Double, lift: Double, bandwidth: Double?): List<Ridge> {
    val groups = LinkedHashMap<String, MutableList<Double>>()
    for (row in data) {
        val v = value(row).toDouble()
        if (v.isFinite()) groups.getOrPut(group(row).toString()) { ArrayList() } += v
    }
    val kept = groups.filter { it.value.size >= 2 }
    if (kept.isEmpty()) return emptyList()
    val kdes = kept.mapValues { Kde(it.value.toDoubleArray(), bandwidth) }
    val lo = kdes.values.minOf { it.min - 3 * it.bandwidth }
    val hi = kdes.values.maxOf { it.max + 3 * it.bandwidth }
    val curves = kdes.mapValues { it.value.sample(lo, hi, 200) }
    val peak = curves.values.maxOf { c -> c.second.max() }
    val out = ArrayList<Ridge>()
    for ((g, name) in curves.keys.withIndex()) {
        val (px, py) = curves.getValue(name)
        val base = (curves.size - 1 - g).toDouble() + lift
        for (k in px.indices) out += Ridge(name, px[k], base, base + py[k] / peak * height)
    }
    return out
}

/**
 * A ridgeline chart: the density of [value] for each [group], one above the other, the first group at the top.
 * The tallest peak is [overlap] rows tall, so ridges above 1 overlap. The legend names the groups, and the y
 * axis is hidden on top of any axis settings.
 */
public fun <T> CartesianScope.ridgeline(
    data: List<T>, group: (T) -> Any?, value: (T) -> Number, overlap: Double = 1.6, bandwidth: Double? = null,
) {
    require(overlap > 0) { "overlap must be above 0, got $overlap" }
    val rows = ridges(data, group, value, overlap, 0.0, bandwidth)
    addLayer(MarkKind.Area, rows, null, rowChannel<Ridge>({ it.x }, ScaleKind.Continuous), rowChannel<Ridge>({ it.top }, ScaleKind.Continuous), AreaScope<Ridge>().apply {
        setScaled(Aes.YMin, { it.base }, ScaleKind.Continuous)
        colorBy { it.name }
        alpha(0.85f)
    })
    yAxisForRecipe = { it.hidden() }
}

/**
 * A raincloud chart: for each [group], a half density (the cloud), a box plot and the values as dots below it
 * (the rain), the first group at the top. The legend names the groups, and the y axis is hidden on top of any
 * axis settings.
 */
public fun <T> CartesianScope.raincloud(data: List<T>, group: (T) -> Any?, value: (T) -> Number, bandwidth: Double? = null, seed: Int = 1) {
    val clouds = ridges(data, group, value, 0.6, 0.12, bandwidth)
    val names = clouds.map { it.name }.distinct()
    val rowOf = names.withIndex().associate { it.value to (names.size - 1 - it.index).toDouble() }
    addLayer(MarkKind.Area, clouds, null, rowChannel<Ridge>({ it.x }, ScaleKind.Continuous), rowChannel<Ridge>({ it.top }, ScaleKind.Continuous), AreaScope<Ridge>().apply {
        setScaled(Aes.YMin, { it.base }, ScaleKind.Continuous)
        colorBy { it.name }
        alpha(0.8f)
    })
    val values = data.mapNotNull { row -> val v = value(row).toDouble(); val n = group(row).toString(); if (v.isFinite() && n in rowOf) n to v else null }
    val boxes = names.map { n -> n to Distribution.box(values.filter { it.first == n }.map { it.second }.toDoubleArray()) }
    // Readable on a light and on a dark background, at 3:1 or more.
    val ink = PlotColor.rgb(0x808080)
    // The whiskers, then the box as a thick line over them, then the median as a white tick.
    addLayer(MarkKind.Segment, boxes, null, rowChannel<Pair<String, BoxStats>>({ it.second.low }, ScaleKind.Continuous),
        rowChannel<Pair<String, BoxStats>>({ rowOf.getValue(it.first) }, ScaleKind.Continuous), SegmentScope<Pair<String, BoxStats>>().apply {
            setScaled(Aes.XEnd, { it.second.high }, ScaleKind.Continuous); setScaled(Aes.YEnd, { rowOf.getValue(it.first) }, ScaleKind.Continuous); color(ink); showInLegend = false
        })
    addLayer(MarkKind.Segment, boxes, null, rowChannel<Pair<String, BoxStats>>({ it.second.q1 }, ScaleKind.Continuous),
        rowChannel<Pair<String, BoxStats>>({ rowOf.getValue(it.first) }, ScaleKind.Continuous), SegmentScope<Pair<String, BoxStats>>().apply {
            setScaled(Aes.XEnd, { it.second.q3 }, ScaleKind.Continuous); setScaled(Aes.YEnd, { rowOf.getValue(it.first) }, ScaleKind.Continuous); color(ink); lineWidth = 7f; showInLegend = false
        })
    addLayer(MarkKind.Point, boxes, null, rowChannel<Pair<String, BoxStats>>({ it.second.median }, ScaleKind.Continuous),
        rowChannel<Pair<String, BoxStats>>({ rowOf.getValue(it.first) }, ScaleKind.Continuous), PointScope<Pair<String, BoxStats>>().apply {
            color(PlotColor.rgb(0xFFFFFF)); shape(MarkerShape.Tick); size(7f); showInLegend = false
        })
    val rnd = kotlin.random.Random(seed)
    val rain = values.map { Triple(it.first, it.second, rowOf.getValue(it.first) - 0.12 - rnd.nextDouble() * 0.14) }
    addLayer(MarkKind.Point, rain, null, rowChannel<Triple<String, Double, Double>>({ it.second }, ScaleKind.Continuous),
        rowChannel<Triple<String, Double, Double>>({ it.third }, ScaleKind.Continuous), PointScope<Triple<String, Double, Double>>().apply {
            colorBy { it.first }; size(2.5f); alpha(0.7f); showInLegend = false
        })
    yAxisForRecipe = { it.hidden() }
}

@PublishedApi
internal class BulletBand(val measure: String, val end: Double, val shade: Int)

/**
 * A bullet chart: for each [measure], gray bands that end at each of [ranges] (such as poor, fair and good), a
 * dark bar up to [value] and a tick at [target]. The bars run sideways with the first measure at the top: it
 * flips the plot and reverses the measure axis, on top of any axis settings.
 */
public fun <T> CartesianScope.bullet(
    data: List<T>, measure: (T) -> Any?, value: (T) -> Number, target: (T) -> Number, ranges: (T) -> List<Number>,
) {
    val shades = intArrayOf(0xBDBDBD, 0xD6D6D6, 0xE8E8E8, 0xF2F2F2)
    val bands = data.flatMap { row ->
        val ends = ranges(row).map { it.toDouble() }.filter { it.isFinite() }.sortedDescending()
        // The widest band first, so each narrower one draws over it in a darker gray.
        ends.mapIndexed { k, e -> BulletBand(measure(row).toString(), e, shades[(ends.size - 1 - k).coerceAtMost(shades.size - 1)]) }
    }
    addLayer(MarkKind.Bar, bands, null, rowChannel<BulletBand>({ it.measure }, ScaleKind.Category), rowChannel<BulletBand>({ it.end }, ScaleKind.Continuous), BarScope<BulletBand>().apply {
        color { PlotColor.rgb(it.shade) }
        showInLegend = false
    })
    addLayer(MarkKind.Range, data, null, rowChannel(measure, ScaleKind.Category), rowChannel<T>({ Double.NaN }, ScaleKind.Continuous), StrokeScope<T>().apply {
        setScaled(Aes.YMin, { 0.0 }, ScaleKind.Continuous); setScaled(Aes.YMax, { value(it).toDouble() }, ScaleKind.Continuous); capWidth = 0f; lineWidth = 8f
        color(PlotColor.rgb(0x37474F)); showInLegend = false
    })
    addLayer(MarkKind.Point, data, null, rowChannel(measure, ScaleKind.Category), rowChannel<T>({ target(it).toDouble() }, ScaleKind.Continuous), PointScope<T>().apply {
        shape(MarkerShape.Tick); size(20f); color(PlotColor.rgb(0x000000)); showInLegend = false
    })
    flip()
    xAxisForRecipe = { it.reversed() }
}

/**
 * A gauge: an arc of 240 degrees from [min] to [max], filled up to [value], with the value as text in the
 * middle. It hides both axes and keeps the aspect equal, on top of any axis settings.
 */
public fun CartesianScope.gauge(value: Double, min: Double = 0.0, max: Double = 100.0, label: String? = null, track: PlotColor = PlotColor.rgb(0xE0E0E0)) {
    require(max > min) { "max must be above min, got $min and $max" }
    val f = ((value - min) / (max - min)).coerceIn(0.0, 1.0)
    // Angles in degrees, counterclockwise from 3 o'clock: the arc starts at 210 and runs clockwise to -30.
    fun arc(from: Double, to: Double): List<DoubleArray> {
        val steps = maxOf(2, ((from - to) / 2).toInt())
        val outer = List(steps + 1) { val a = Math2.rad(from + (to - from) * it / steps); doubleArrayOf(cos(a), sin(a)) }
        val inner = outer.reversed().map { doubleArrayOf(it[0] * 0.72, it[1] * 0.72) }
        return outer + inner
    }
    addLayer(MarkKind.Polygon, arc(210.0, -30.0), null, rowChannel<DoubleArray>({ it[0] }, ScaleKind.Continuous), rowChannel<DoubleArray>({ it[1] }, ScaleKind.Continuous), StrokeScope<DoubleArray>().apply {
        color(track); alpha(1f); showInLegend = false
    })
    if (f > 0) addLayer(MarkKind.Polygon, arc(210.0, 210.0 - 240 * f), null, rowChannel<DoubleArray>({ it[0] }, ScaleKind.Continuous),
        rowChannel<DoubleArray>({ it[1] }, ScaleKind.Continuous), StrokeScope<DoubleArray>().apply { alpha(1f); showInLegend = false })
    val text = label ?: io.github.yuroyami.kiteplot.format.NumberFormat.compact().format(value)
    addLayer(MarkKind.Text, listOf(text), null, rowChannel<String>({ 0.0 }, ScaleKind.Continuous), rowChannel<String>({ 0.0 }, ScaleKind.Continuous), TextScope<String>().apply {
        label { it }; size(28f); showInLegend = false
    })
    equalAspect()
    xAxisForRecipe = { it.hidden() }
    yAxisForRecipe = { it.hidden() }
}

private object Math2 {
    fun rad(deg: Double): Double = deg * kotlin.math.PI / 180
}

/**
 * A rose chart (a Nightingale chart): a wedge per [direction], with the area, not the radius, in proportion to
 * [value]. With [group], the wedges stack by group. It puts a square root on the radius axis.
 */
public fun <T> PolarScope.rose(data: List<T>, direction: (T) -> Any?, value: (T) -> Number, group: ((T) -> Any?)? = null) {
    addLayer(MarkKind.Bar, data, null, rowChannel(direction, ScaleKind.Category), rowChannel<T>({ value(it).toDouble() }, ScaleKind.Continuous), BarScope<T>().apply {
        if (group != null) { colorBy { group(it)?.toString() }; stack() }
    })
    yAxisForRecipe = { it.withTransform(ScaleTransform.Sqrt) }
}
