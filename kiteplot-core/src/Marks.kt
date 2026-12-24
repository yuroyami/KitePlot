/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot

import io.github.yuroyami.kiteplot.color.PlotColor
import io.github.yuroyami.kiteplot.data.DataTable
import io.github.yuroyami.kiteplot.data.DoubleColumn
import io.github.yuroyami.kiteplot.data.Signal
import io.github.yuroyami.kiteplot.data.stream.TimeSeriesRing
import io.github.yuroyami.kiteplot.stat.Aggregate
import io.github.yuroyami.kiteplot.stat.TimeStep
import kotlin.time.Duration
import kotlin.time.DurationUnit
import kotlin.time.ExperimentalTime
import kotlin.time.Instant
import kotlinx.datetime.LocalDate

// Each inline function only captures the types of its accessors and passes them on, so the inline bodies hold
// no logic.

/** A point for each row. */
public inline fun <T, reified X, reified Y> CartesianScope.point(
    data: List<T>, noinline x: (T) -> X, noinline y: (T) -> Y, noinline style: PointScope<T>.() -> Unit = {},
) {
    addLayer(MarkKind.Point, data, null, rowChannel(x, scaleKindOf(X::class)), rowChannel(y, scaleKindOf(Y::class)), PointScope<T>().apply(style))
}

/** A line through the rows in x order. A missing y value breaks the line. */
public inline fun <T, reified X, reified Y> CartesianScope.line(
    data: List<T>, noinline x: (T) -> X, noinline y: (T) -> Y, noinline style: LineScope<T>.() -> Unit = {},
) {
    addLayer(MarkKind.Line, data, null, rowChannel(x, scaleKindOf(X::class)), rowChannel(y, scaleKindOf(Y::class)), LineScope<T>().apply(style))
}

/** A filled area from zero, or from [LayerScope.yMin], up to y. */
public inline fun <T, reified X, reified Y> CartesianScope.area(
    data: List<T>, noinline x: (T) -> X, noinline y: (T) -> Y, noinline style: AreaScope<T>.() -> Unit = {},
) {
    addLayer(MarkKind.Area, data, null, rowChannel(x, scaleKindOf(X::class)), rowChannel(y, scaleKindOf(Y::class)), AreaScope<T>().apply(style))
}

/** A bar for each row, from zero to y. Use [LayerScope.stack] or [LayerScope.dodge] for groups. */
public inline fun <T, reified X, reified Y> CartesianScope.bar(
    data: List<T>, noinline x: (T) -> X, noinline y: (T) -> Y, noinline style: BarScope<T>.() -> Unit = {},
) {
    addLayer(MarkKind.Bar, data, null, rowChannel(x, scaleKindOf(X::class)), rowChannel(y, scaleKindOf(Y::class)), BarScope<T>().apply(style))
}

/** One row of [data] for each item, drawn by a [CustomMark] made with [markOf]. */
public inline fun <T, reified X, reified Y> CartesianScope.mark(
    mark: CustomMark<T>, data: List<T>, noinline x: (T) -> X, noinline y: (T) -> Y, noinline style: SeriesScope<T>.() -> Unit = {},
) {
    addLayer(MarkKind.Custom, data, null, rowChannel(x, scaleKindOf(X::class)), rowChannel(y, scaleKindOf(Y::class)), SeriesScope<T>().apply(style), custom = mark)
}

/** A text label for each row. Set the text with [LayerScope.label]. */
public inline fun <T, reified X, reified Y> CartesianScope.text(
    data: List<T>, noinline x: (T) -> X, noinline y: (T) -> Y, noinline style: TextScope<T>.() -> Unit = {},
) {
    addLayer(MarkKind.Text, data, null, rowChannel(x, scaleKindOf(X::class)), rowChannel(y, scaleKindOf(Y::class)), TextScope<T>().apply(style))
}

/**
 * A histogram of x. [bins] null picks the count by the Freedman-Diaconis rule. With colorBy or group, the groups
 * share their bins and stack. Use `dodge()` to put them side by side. The [style] block can also set the width or
 * the edges of the bins.
 */
public inline fun <T, reified X : Number> CartesianScope.histogram(
    data: List<T>,
    noinline x: (T) -> X,
    bins: Int? = null,
    output: BinOutput = BinOutput.Count,
    noinline style: HistogramScope<T>.() -> Unit = {},
) {
    val scope = HistogramScope<T>().apply(style)
    addLayer(MarkKind.Bar, data, null, rowChannel(x, ScaleKind.Continuous), null, scope, scope.stat(bins, output))
}

/** A [histogram] of durations. The axis has its ticks on whole seconds, minutes, hours and days. A bin width is in seconds. */
public fun <T> CartesianScope.durationHistogram(
    data: List<T>,
    x: (T) -> Duration,
    bins: Int? = null,
    output: BinOutput = BinOutput.Count,
    style: HistogramScope<T>.() -> Unit = {},
) {
    val scope = HistogramScope<T>().apply(style)
    addLayer(MarkKind.Bar, data, null, rowChannel(x, ScaleKind.Continuous), null, scope, scope.stat(bins, output))
}

/**
 * A smooth density curve of x: a Gaussian kernel density estimate, with the area under it equal to 1. With
 * colorBy or group, each group gets its own curve. A null [bandwidth] uses the rule of Scott, as SciPy does.
 */
public inline fun <T, reified X : Number> CartesianScope.density(
    data: List<T>, noinline x: (T) -> X, bandwidth: Double? = null, noinline style: CurveScope<T>.() -> Unit = {},
) {
    addLayer(MarkKind.Line, data, null, rowChannel(x, ScaleKind.Continuous), null, CurveScope<T>().apply(style), densityStat(bandwidth))
}

/**
 * A Tukey box plot of y for each category of x: the box spans the quartiles, a line marks the median, and the
 * whiskers reach the last values within [whisker] times the box height. Values past the whiskers show as
 * points. With [notch], the box narrows around the median over median ± 1.58 IQR / sqrt(n), as in R, cut at
 * the box ends.
 * With colorBy or group, the boxes of the groups go side by side in each category.
 */
public inline fun <T, reified X, reified Y : Number> CartesianScope.boxplot(
    data: List<T>, noinline x: (T) -> X, noinline y: (T) -> Y, whisker: Double = 1.5, notch: Boolean = false,
    noinline style: BandScope<T>.() -> Unit = {},
) {
    addLayer(MarkKind.Box, data, null, rowChannel(x, ScaleKind.Category), rowChannel(y, ScaleKind.Continuous), BandScope<T>().apply(style), boxStat(whisker, notch))
}

/**
 * A fitted curve of y on x. By default it is a least squares line with a shaded confidence band for the mean
 * at [level]. Set [level] to null for the line alone. [SmoothMethod.Loess] fits a LOESS curve over windows of
 * [span] times the rows, with a band up to 600 rows per group. [SmoothMethod.Polynomial] fits a polynomial of [degree], with a band.
 * With colorBy or group, each group gets its own curve. A group needs at
 * least 3 rows with two different x values.
 */
public inline fun <T, reified X : Number, reified Y : Number> CartesianScope.smooth(
    data: List<T>, noinline x: (T) -> X, noinline y: (T) -> Y, level: Double? = 0.95, method: SmoothMethod = SmoothMethod.Linear,
    span: Double = 0.75, degree: Int = 2, noinline style: CurveScope<T>.() -> Unit = {},
) {
    addLayer(MarkKind.Line, data, null, rowChannel(x, ScaleKind.Continuous), rowChannel(y, ScaleKind.Continuous), CurveScope<T>().apply(style), smoothStat(level, method, span, degree))
}

/**
 * The empirical cumulative distribution of x: a step line that rises from 0 to 1, with a step of 1/n at each
 * value. With colorBy or group, each group gets its own line.
 */
public inline fun <T, reified X : Number> CartesianScope.ecdf(
    data: List<T>, noinline x: (T) -> X, noinline style: CurveScope<T>.() -> Unit = {},
) {
    addLayer(MarkKind.Line, data, null, rowChannel(x, ScaleKind.Continuous), null, CurveScope<T>().apply { curve(Curve.StepAfter); style() }, ecdfStat())
}

/**
 * A violin for each category of x: the density of y, mirrored on both sides and cut to the range of the
 * data. A bar marks the quartiles and a white dot marks the median. A null [bandwidth] uses the rule of Scott.
 * With colorBy or group, the violins of the groups go side by side in each category.
 */
public inline fun <T, reified X, reified Y : Number> CartesianScope.violin(
    data: List<T>, noinline x: (T) -> X, noinline y: (T) -> Y, bandwidth: Double? = null, noinline style: BandScope<T>.() -> Unit = {},
) {
    addLayer(MarkKind.Violin, data, null, rowChannel(x, ScaleKind.Category), rowChannel(y, ScaleKind.Continuous), BandScope<T>().apply(style), violinStat(bandwidth))
}

/**
 * A 2D histogram: the x and y range is cut into a grid of equal cells, and each cell with rows in it gets the
 * color of its count, with a colorbar. Use it for a scatter with too many points to read one by one.
 */
public inline fun <T, reified X : Number, reified Y : Number> CartesianScope.bin2d(
    data: List<T>, noinline x: (T) -> X, noinline y: (T) -> Y, bins: Int = 30, binsY: Int = bins,
    noinline style: LayerScope<T>.() -> Unit = {},
) {
    addLayer(MarkKind.Tile, data, null, rowChannel(x, ScaleKind.Continuous), rowChannel(y, ScaleKind.Continuous), LayerScope<T>().apply(style), bin2dStat(bins, binsY))
}

/**
 * A normal Q-Q plot: the sorted values of y against the quantiles of a standard normal distribution. Values
 * from a normal distribution fall on a straight line. With [line], a reference line runs through the first and
 * third quartiles, as R `qqline` draws it. The plotting positions follow R `ppoints`.
 */
public inline fun <T, reified Y : Number> CartesianScope.qq(
    data: List<T>, noinline y: (T) -> Y, line: Boolean = true, noinline style: PointScope<T>.() -> Unit = {},
) {
    val points = PointScope<T>().apply(style)
    addLayer(MarkKind.Point, data, null, null, rowChannel(y, ScaleKind.Continuous), points, qqStat(false))
    if (line) qqLine(data, null, rowChannel(y, ScaleKind.Continuous), points)
}

/** A point at y with a vertical error bar from [low] to [high], for each row. */
public inline fun <T, reified X, reified Y : Number, reified L : Number, reified H : Number> CartesianScope.errorbar(
    data: List<T>, noinline x: (T) -> X, noinline y: (T) -> Y, noinline low: (T) -> L, noinline high: (T) -> H,
    noinline style: BandScope<T>.() -> Unit = {},
) {
    addLayer(MarkKind.Range, data, null, rowChannel(x, scaleKindOf(X::class)), rowChannel(y, ScaleKind.Continuous), BandScope<T>().apply {
        setScaled(Aes.YMin, low, ScaleKind.Continuous)
        setScaled(Aes.YMax, high, ScaleKind.Continuous)
        style()
    })
}

/**
 * A point with an error bar for each category of x: by default the mean of y with its 95% confidence interval.
 * [interval] picks another center and interval, such as the median with the quartiles.
 * With colorBy or group, each group gets its own mark, side by side in each category.
 */
public inline fun <T, reified X, reified Y : Number> CartesianScope.summary(
    data: List<T>, noinline x: (T) -> X, noinline y: (T) -> Y, interval: SummaryInterval = SummaryInterval.ConfidenceInterval,
    noinline style: BandScope<T>.() -> Unit = {},
) {
    addLayer(MarkKind.Range, data, null, rowChannel(x, ScaleKind.Category), rowChannel(y, ScaleKind.Continuous), BandScope<T>().apply(style), summaryStat(interval))
}

/**
 * A hexagon histogram: the plane is cut into hexagons, [bins] across the x range, and each hexagon with rows
 * gets the color of its count, with a colorbar. It assigns rows to hexagons as matplotlib `hexbin` does.
 */
public inline fun <T, reified X : Number, reified Y : Number> CartesianScope.hexbin(
    data: List<T>, noinline x: (T) -> X, noinline y: (T) -> Y, bins: Int = 30, noinline style: LayerScope<T>.() -> Unit = {},
) {
    addLayer(MarkKind.Hex, data, null, rowChannel(x, ScaleKind.Continuous), rowChannel(y, ScaleKind.Continuous), LayerScope<T>().apply(style), hexStat(bins))
}

/**
 * A rolling mean: at each row, the mean of y over the last [window] rows in x order. The first window - 1 rows
 * have no value, as in pandas `rolling(window).mean()`. A missing y breaks no window: it is left out and the
 * window holds fewer values. With colorBy or group, each group rolls on its own.
 */
public inline fun <T, reified X, reified Y : Number> CartesianScope.rolling(
    data: List<T>, noinline x: (T) -> X, noinline y: (T) -> Y, window: Int, noinline style: CurveScope<T>.() -> Unit = {},
) {
    addLayer(MarkKind.Line, data, null, rowChannel(x, scaleKindOf(X::class)), rowChannel(y, ScaleKind.Continuous), CurveScope<T>().apply(style), rollingStat(window))
}

/** A filled shape through the rows of each group, in row order, closed back to its first row. */
public inline fun <T, reified X : Number, reified Y : Number> CartesianScope.polygon(
    data: List<T>, noinline x: (T) -> X, noinline y: (T) -> Y, noinline style: StrokeScope<T>.() -> Unit = {},
) {
    addLayer(MarkKind.Polygon, data, null, rowChannel(x, ScaleKind.Continuous), rowChannel(y, ScaleKind.Continuous), StrokeScope<T>().apply(style))
}

/**
 * A filled shape for each row, such as a region of a map or a room of a floor plan. A pointer finds a shape when it is
 * inside of it. Call [CartesianScope.equalAspect] when both axes have the same unit.
 */
public fun <T> CartesianScope.shape(data: List<T>, outline: (T) -> PlotShape, style: ShapeScope<T>.() -> Unit = {}) {
    val rows = data.toList()
    addLayer(MarkKind.Shape, rows, null, null, null, ShapeScope<T>().apply(style), shapes = rows.map(outline))
}

/**
 * A candlestick for each row: a thin wick from [low] to [high], and a body from [open] to [close]. The body
 * takes [up] when close is at or above open, and [down] when it is below.
 */
public inline fun <T, reified X, reified V : Number> CartesianScope.candlestick(
    data: List<T>, noinline x: (T) -> X, noinline open: (T) -> V, noinline high: (T) -> V, noinline low: (T) -> V, noinline close: (T) -> V,
    up: PlotColor = PlotColor.rgb(0x26A69A), down: PlotColor = PlotColor.rgb(0xEF5350),
    noinline style: SeriesScope<T>.() -> Unit = {},
) {
    val rising = { row: T -> close(row).toDouble() >= open(row).toDouble() }
    candleLayer(data, null, rowChannel(x, scaleKindOf(X::class)), rowChannel(open, ScaleKind.Continuous), rowChannel(high, ScaleKind.Continuous),
        rowChannel(low, ScaleKind.Continuous), rowChannel(close, ScaleKind.Continuous), rising, up, down, SeriesScope<T>(), style)
}

@PublishedApi
@Suppress("UNCHECKED_CAST")
internal fun <T, S : SeriesScope<T>> CartesianScope.candleLayer(
    data: List<T>?, table: DataTable?, x: ChannelSpec, open: ChannelSpec, high: ChannelSpec, low: ChannelSpec, close: ChannelSpec,
    rising: (T) -> Boolean, up: PlotColor, down: PlotColor, scope: S, style: S.() -> Unit,
) {
    candles(data, table, x, open, high, low, close, ChannelSpec.Literal({ if (rising(it as T)) up else down }), scope, style)
}

internal fun <T, S : SeriesScope<T>> CartesianScope.candles(
    data: List<T>?, table: DataTable?, x: ChannelSpec, open: ChannelSpec, high: ChannelSpec, low: ChannelSpec, close: ChannelSpec,
    color: ChannelSpec, scope: S, style: S.() -> Unit,
) {
    scope.channels[Aes.Open] = open
    scope.channels[Aes.YMin] = low
    scope.channels[Aes.YMax] = high
    scope.channels[Aes.Color] = color
    scope.showInLegend = false
    scope.style()
    addLayer(MarkKind.Candle, data, table, x, close, scope)
}

/** A straight line from (x, y) to ([xEnd], [yEnd]) for each row, with an arrowhead at the end when [arrow] is true. */
public inline fun <T, reified X : Number, reified Y : Number> CartesianScope.segment(
    data: List<T>, noinline x: (T) -> X, noinline y: (T) -> Y, noinline xEnd: (T) -> X, noinline yEnd: (T) -> Y,
    arrow: Boolean = false, noinline style: SegmentScope<T>.() -> Unit = {},
) {
    addLayer(MarkKind.Segment, data, null, rowChannel(x, ScaleKind.Continuous), rowChannel(y, ScaleKind.Continuous), SegmentScope<T>().apply {
        setScaled(Aes.XEnd, xEnd, ScaleKind.Continuous)
        setScaled(Aes.YEnd, yEnd, ScaleKind.Continuous)
        this.arrow = arrow
        style()
    })
}

/**
 * A curve for each row from (x, y) to ([xEnd], [yEnd]), in the [shape] of a tree, flow or arc diagram. An
 * [LinkShape.Arc] rises half its length on screen and can reach past the y range: widen the y axis to show it whole.
 */
public inline fun <T, reified X : Number, reified Y : Number> CartesianScope.link(
    data: List<T>, noinline x: (T) -> X, noinline y: (T) -> Y, noinline xEnd: (T) -> X, noinline yEnd: (T) -> Y,
    shape: LinkShape = LinkShape.Horizontal, noinline style: SegmentScope<T>.() -> Unit = {},
) {
    segment(data, x, y, xEnd, yEnd) {
        link = shape
        style()
    }
}

/**
 * An arrow for each row from (x, y) along ([dx], [dy]) times [scale]: a quiver plot of a vector field. Pick
 * [scale] so the longest arrows do not cross their neighbors.
 */
public inline fun <T, reified X : Number, reified Y : Number> CartesianScope.vector(
    data: List<T>, noinline x: (T) -> X, noinline y: (T) -> Y, noinline dx: (T) -> Double, noinline dy: (T) -> Double,
    scale: Double = 1.0, noinline style: SegmentScope<T>.() -> Unit = {},
) {
    segment(data, x = { x(it).toDouble() }, y = { y(it).toDouble() }, xEnd = { x(it).toDouble() + dx(it) * scale },
        yEnd = { y(it).toDouble() + dy(it) * scale }, arrow = true, style = style)
}

/**
 * An OHLC bar for each row: a line from [low] to [high], a tick to the left at [open] and a tick to the right
 * at [close]. The bar takes [up] when close is at or above open, and [down] when it is below.
 */
public inline fun <T, reified X, reified V : Number> CartesianScope.ohlc(
    data: List<T>, noinline x: (T) -> X, noinline open: (T) -> V, noinline high: (T) -> V, noinline low: (T) -> V, noinline close: (T) -> V,
    up: PlotColor = PlotColor.rgb(0x26A69A), down: PlotColor = PlotColor.rgb(0xEF5350),
    noinline style: StrokeScope<T>.() -> Unit = {},
) {
    val rising = { row: T -> close(row).toDouble() >= open(row).toDouble() }
    candleLayer(data, null, rowChannel(x, scaleKindOf(X::class)), rowChannel(open, ScaleKind.Continuous), rowChannel(high, ScaleKind.Continuous),
        rowChannel(low, ScaleKind.Continuous), rowChannel(close, ScaleKind.Continuous), rising, up, down, StrokeScope<T>().also { it.ohlc = true }, style)
}

/**
 * A line through the rows in row order whose width follows [width]: zero draws no width, and the largest
 * value draws [maxWidth] scene units. Use it for a path with a changing amount, such as a route with its speed.
 */
public inline fun <T, reified X, reified Y : Number, reified W : Number> CartesianScope.trail(
    data: List<T>, noinline x: (T) -> X, noinline y: (T) -> Y, noinline width: (T) -> W, maxWidth: Float = 12f,
    noinline style: SeriesScope<T>.() -> Unit = {},
) {
    require(maxWidth > 0f) { "maxWidth must be positive, got $maxWidth" }
    addLayer(MarkKind.Trail, data, null, rowChannel(x, scaleKindOf(X::class)), rowChannel(y, ScaleKind.Continuous), SeriesScope<T>().apply {
        setScaled(Aes.Size, width, ScaleKind.Continuous)
        lineWidth = maxWidth
        style()
    })
}

/**
 * A line of y resampled into time buckets of [every]: one point per bucket that has rows, at the bucket start,
 * with the [using] of its y values. x must be a time. Fixed steps start on multiples of the step from
 * 1970-01-01 UTC. Month steps start on the first of a month in UTC, so `TimeStep.months(3)` gives quarters.
 * With colorBy or group, each group resamples on its own.
 */
public inline fun <T, reified X, reified Y : Number> CartesianScope.resample(
    data: List<T>, noinline x: (T) -> X, noinline y: (T) -> Y, every: TimeStep,
    using: Aggregate = Aggregate.Mean,
    noinline style: CurveScope<T>.() -> Unit = {},
) {
    require(scaleKindOf(X::class) == ScaleKind.Time) { "resample needs a time x, such as Instant or LocalDate, got ${X::class.simpleName}" }
    addLayer(MarkKind.Line, data, null, rowChannel(x, ScaleKind.Time), rowChannel(y, ScaleKind.Continuous), CurveScope<T>().apply(style), StatSpec.Resample(every, using))
}

/**
 * The 2D density of the points as contour lines, or filled bands with [filled]: a Gaussian kernel density with
 * the bandwidth that SciPy `gaussian_kde` picks. [count] sets about how many levels. The density is computed
 * on a grid of [gridSize] cells per side that reaches three bandwidths past the data. The time grows with the
 * rows times the grid cells.
 */
public inline fun <T, reified X : Number, reified Y : Number> CartesianScope.density2d(
    data: List<T>, noinline x: (T) -> X, noinline y: (T) -> Y, filled: Boolean = false, count: Int = 8, gridSize: Int = 80,
    noinline style: SegmentScope<T>.() -> Unit = {},
) {
    require(count >= 1) { "count must be 1 or more, got $count" }
    require(gridSize >= 8) { "gridSize must be 8 or more, got $gridSize" }
    addLayer(if (filled) MarkKind.Mesh else MarkKind.Line, data, null, rowChannel(x, ScaleKind.Continuous), rowChannel(y, ScaleKind.Continuous),
        SegmentScope<T>().apply(style), StatSpec.Density2d(count, filled, gridSize))
}

/** A running total: at each row, the sum of y over this row and all rows before it in x order, per group. A missing y adds nothing. */
public inline fun <T, reified X, reified Y : Number> CartesianScope.cumulative(
    data: List<T>, noinline x: (T) -> X, noinline y: (T) -> Y, noinline style: CurveScope<T>.() -> Unit = {},
) {
    addLayer(MarkKind.Line, data, null, rowChannel(x, scaleKindOf(X::class)), rowChannel(y, ScaleKind.Continuous), CurveScope<T>().apply(style), StatSpec.Cumulative)
}

/**
 * Each group rebased to [base] at its first row in x order: y divided by that first y, times [base]. Use it
 * to compare the growth of series on different scales, such as two prices. A group whose first y is zero
 * draws nothing.
 */
public inline fun <T, reified X, reified Y : Number> CartesianScope.normalized(
    data: List<T>, noinline x: (T) -> X, noinline y: (T) -> Y, base: Double = 100.0, noinline style: CurveScope<T>.() -> Unit = {},
) {
    addLayer(MarkKind.Line, data, null, rowChannel(x, scaleKindOf(X::class)), rowChannel(y, ScaleKind.Continuous), CurveScope<T>().apply(style), StatSpec.Rebase(base))
}

/** A bar for each category of x, as high as the number of rows in it. With colorBy or group, the groups stack. */
public inline fun <T, reified X> CartesianScope.countBar(
    data: List<T>, noinline x: (T) -> X, noinline style: BinScope<T>.() -> Unit = {},
) {
    addLayer(MarkKind.Bar, data, null, rowChannel(x, scaleKindOf(X::class)), null, BinScope<T>().apply(style), countStat())
}

/** The curve y = [f] (x), sampled where it bends. With no [from] and [to], it spans the x range of the plot. */
public fun CartesianScope.function(
    from: Double? = null, to: Double? = null, points: Int = 400, style: CurveScope<Double>.() -> Unit = {}, f: (Double) -> Double,
) {
    addLayer(MarkKind.Function, null, null, null, null, CurveScope<Double>().apply(style), StatSpec.Sample(f, from, to, points))
}

/**
 * One [text] about the place ([x], [y]), with a line that leads to it. The text stands [right] and [up] from the place, in the unit of
 * a text size, and stays inside the panel. The place is a value of each axis: a number, a duration, a time, a date or a category.
 */
public fun CartesianScope.callout(x: Any, y: Any, text: CharSequence, right: Float = 36f, up: Float = 28f, style: TextScope<CharSequence>.() -> Unit = {}) {
    addLayer(MarkKind.Text, listOf<CharSequence>(labelOf(text)), null, ChannelSpec.Constant(x), ChannelSpec.Constant(y), TextScope<CharSequence>().apply {
        channels[Aes.Label] = ChannelSpec.Literal(Formula.Itself)
        nudge(right, up)
        leader()
        style()
    })
}

/** A horizontal reference line at [y]. */
public fun CartesianScope.hline(y: Double, style: SegmentScope<Nothing>.() -> Unit = {}) {
    addLayer(MarkKind.HRule, null, null, null, null, SegmentScope<Nothing>().apply(style), ruleValue = y)
}

/** A horizontal reference line at the duration [y]. */
public fun CartesianScope.hline(y: Duration, style: SegmentScope<Nothing>.() -> Unit = {}) {
    hline(y.toDouble(DurationUnit.SECONDS), style)
}

/** A vertical reference line at the duration [x]. */
public fun CartesianScope.vline(x: Duration, style: SegmentScope<Nothing>.() -> Unit = {}) {
    vline(x.toDouble(DurationUnit.SECONDS), style)
}

/** A vertical reference line at [x]. */
public fun CartesianScope.vline(x: Double, style: SegmentScope<Nothing>.() -> Unit = {}) {
    rule(x, style)
}

/** A vertical reference line at the time [x]. */
@OptIn(ExperimentalTime::class)
public fun CartesianScope.vline(x: Instant, style: SegmentScope<Nothing>.() -> Unit = {}) {
    rule(x, style)
}

/** A vertical reference line at the start of the day [x]. */
public fun CartesianScope.vline(x: LocalDate, style: SegmentScope<Nothing>.() -> Unit = {}) {
    rule(x, style)
}

/**
 * A straight reference line, y = [slope] * x + [intercept], across the whole panel. The axes do not grow to hold it. On a log
 * or another scale that is not linear, the line bends as the values ask. Both axes must hold numbers.
 */
public fun CartesianScope.abline(slope: Double, intercept: Double = 0.0, style: SegmentScope<Nothing>.() -> Unit = {}) {
    require(slope.isFinite() && intercept.isFinite()) { "a line needs a finite slope and intercept, got $slope and $intercept" }
    addLayer(MarkKind.SlopeRule, null, null, null, null, SegmentScope<Nothing>().apply(style), ruleValue = slope, ruleEnd = intercept)
}

private fun CartesianScope.rule(x: Any, style: SegmentScope<Nothing>.() -> Unit) {
    addLayer(MarkKind.VRule, null, null, null, null, SegmentScope<Nothing>().apply(style), ruleValue = x)
}

/**
 * A shaded band across the panel, from [from] to [to] on the y axis. An infinite end reaches the edge of the panel.
 * The layers draw in order, so put the band first to have it behind the data.
 */
public fun CartesianScope.hband(from: Double, to: Double, style: SeriesScope<Nothing>.() -> Unit = {}) {
    band(MarkKind.HBand, from, to, style)
}

/** A shaded band up the panel, from [from] to [to] on the x axis. An infinite end reaches the edge of the panel. */
public fun CartesianScope.vband(from: Double, to: Double, style: SeriesScope<Nothing>.() -> Unit = {}) {
    band(MarkKind.VBand, from, to, style)
}

/** A shaded band up the panel, from the time [from] to the time [to]. */
@OptIn(ExperimentalTime::class)
public fun CartesianScope.vband(from: Instant, to: Instant, style: SeriesScope<Nothing>.() -> Unit = {}) {
    band(MarkKind.VBand, from, to, style)
}

/** A shaded band up the panel, from the start of the day [from] to the start of the day [to]. */
public fun CartesianScope.vband(from: LocalDate, to: LocalDate, style: SeriesScope<Nothing>.() -> Unit = {}) {
    band(MarkKind.VBand, from, to, style)
}

private fun CartesianScope.band(mark: MarkKind, from: Any, to: Any, style: SeriesScope<Nothing>.() -> Unit) {
    require((from as? Double)?.isNaN() != true && (to as? Double)?.isNaN() != true) { "a band needs two values, got $from and $to" }
    addLayer(mark, null, null, null, null, SeriesScope<Nothing>().apply(style), ruleValue = from, ruleEnd = to)
}

/**
 * A heatmap cell for each row: x and y pick the cell and [value] its color through the colormap. Cells fill
 * their band with no gap. A colorbar shows the scale.
 */
public inline fun <T, reified X, reified Y, reified V : Number> CartesianScope.tile(
    data: List<T>, noinline x: (T) -> X, noinline y: (T) -> Y, noinline value: (T) -> V, noinline style: LayerScope<T>.() -> Unit = {},
) {
    tileLayer(data, null, rowChannel(x, scaleKindOf(X::class)), rowChannel(y, scaleKindOf(Y::class)), rowChannel(value, ScaleKind.Continuous), style)
}

@PublishedApi
internal fun <T> CartesianScope.tileLayer(data: List<T>?, table: DataTable?, x: ChannelSpec, y: ChannelSpec, value: ChannelSpec, style: LayerScope<T>.() -> Unit) {
    addLayer(MarkKind.Tile, data, table, x, y, LayerScope<T>().apply {
        style()
        channels[Aes.Color] = value
    })
}

/**
 * Contour lines of a grid: each line joins the points where the grid has one level. The color of a line shows
 * its level, with a colorbar. With [filled], the bands between levels are filled instead, and the lowest and
 * highest band reach the smallest and largest value. [x] and [y] are the outer edges of the grid in data units, as for [raster], so
 * the two marks line up. Give [levels] to pick the levels, or [count] for that many nice levels. With [labels],
 * each line long enough for it gets its level written on a straight part, with a gap cut in the line.
 */
public fun CartesianScope.contour(
    grid: ValueGrid,
    x: ClosedFloatingPointRange<Double> = 0.0..grid.columns.toDouble(),
    y: ClosedFloatingPointRange<Double> = 0.0..grid.rows.toDouble(),
    levels: DoubleArray? = null,
    count: Int = 8,
    filled: Boolean = false,
    labels: Boolean = false,
    style: SegmentScope<TableRow>.() -> Unit = {},
) {
    require(count >= 1) { "count must be 1 or more, got $count" }
    val table = DataTable.of(
        "x" to DoubleColumn(doubleArrayOf(x.start, x.endInclusive)),
        "y" to DoubleColumn(doubleArrayOf(y.start, y.endInclusive)),
    )
    val stat = StatSpec.Contour(grid, x.start, x.endInclusive, y.start, y.endInclusive, levels?.copyOf(), count, filled)
    addLayer(if (filled) MarkKind.Mesh else MarkKind.Line, null, table, columnChannel(table, "x"), columnChannel(table, "y"), SegmentScope<TableRow>(table).apply {
        lineLabels = labels && !filled
        style()
    }, stat)
}

/**
 * A grid drawn as one image: each cell gets the color of its value. Use it for continuous grids such as a
 * spectrogram or a density, where a [tile] for each cell would be too slow. [x] and [y] are the outer edges of
 * the grid in data units. The axes must be linear.
 *
 * @param smooth blends between cells. Off, each cell is a sharp square.
 */
public fun CartesianScope.raster(
    grid: ValueGrid,
    x: ClosedFloatingPointRange<Double> = 0.0..grid.columns.toDouble(),
    y: ClosedFloatingPointRange<Double> = 0.0..grid.rows.toDouble(),
    norm: ColorNorm = ColorNorm.Linear,
    smooth: Boolean = false,
    style: LayerScope<TableRow>.() -> Unit = {},
) {
    val table = DataTable.of(
        "x" to DoubleColumn(doubleArrayOf(x.start, x.endInclusive)),
        "y" to DoubleColumn(doubleArrayOf(y.start, y.endInclusive)),
    )
    addLayer(MarkKind.Raster, null, table, columnChannel(table, "x"), columnChannel(table, "y"), LayerScope<TableRow>(table).apply(style), raster = RasterSpec(grid, norm, smooth))
}

/**
 * A picture placed over [x] and [y] in data units, such as a map under its points. [pixels] holds [width] times
 * [height] colors as 0xAARRGGBB, row by row from the top row of the picture. [smooth] blends neighbor pixels
 * when the picture is scaled up. The axes must be linear.
 */
public fun CartesianScope.image(
    pixels: IntArray, width: Int, height: Int,
    x: ClosedFloatingPointRange<Double> = 0.0..width.toDouble(),
    y: ClosedFloatingPointRange<Double> = 0.0..height.toDouble(),
    smooth: Boolean = true,
    style: LayerScope<TableRow>.() -> Unit = {},
) {
    require(width > 0 && height > 0) { "an image needs at least one pixel, got $width × $height" }
    require(pixels.size == width * height) { "pixels must hold $width × $height colors, got ${pixels.size}" }
    // The raster path keeps row 0 at the lowest y, so the rows turn over here, once.
    val bottomUp = IntArray(pixels.size) { pixels[(height - 1 - it / width) * width + it % width] }
    val table = DataTable.of(
        "x" to DoubleColumn(doubleArrayOf(x.start, x.endInclusive)),
        "y" to DoubleColumn(doubleArrayOf(y.start, y.endInclusive)),
    )
    addLayer(MarkKind.Raster, null, table, columnChannel(table, "x"), columnChannel(table, "y"), LayerScope<TableRow>(table).apply(style),
        raster = RasterSpec(null, ColorNorm.Linear, smooth, bottomUp, width, height))
}

/**
 * A line through the evenly spaced samples of [signal], for data from thousands to hundreds of millions of samples, such
 * as audio or a vibration log. It costs about the same at every size, and it draws the lowest and the highest sample of
 * each pixel, so no peak is lost. The mouse shows the range of the samples in its pixel.
 *
 * With [density], a view with very many samples draws as an image of how many samples share each spot, which shows
 * where a noisy signal spends its time. A zoom turns it back into the line. It needs linear axes.
 */
public fun CartesianScope.signal(signal: Signal, density: ColorNorm? = null, style: StrokeScope<TableRow>.() -> Unit = {}) {
    val table = signal.outline()
    addLayer(MarkKind.Signal, null, table, columnChannel(table, "x"), columnChannel(table, "y"), StrokeScope<TableRow>(table).apply(style), signal = SignalSpec(signal, density))
}

/**
 * A live line of one [channel] of [ring]. The x axis shows the last [window] of time, in the time unit of the
 * ring. The y axis grows at once when a value leaves it, and shrinks when the values stay under half of it for
 * two seconds. Each bin of two device pixels draws the min and max of its samples, so no peak is lost.
 * A [trigger] holds the window still on a level crossing, and then [mode] has no effect.
 */
public fun CartesianScope.stream(
    ring: TimeSeriesRing,
    window: Long,
    channel: Int = 0,
    mode: StreamMode = StreamMode.Scroll,
    trigger: StreamTrigger? = null,
    style: StrokeScope<Nothing>.() -> Unit = {},
) {
    require(window > 0) { "window must be positive, got $window" }
    require(channel in 0 until ring.channels) { "the ring has ${ring.channels} channels, got channel $channel" }
    addLayer(MarkKind.Stream, null, null, null, null, StrokeScope<Nothing>().apply(style), stream = StreamSpec(ring, channel, window, mode, trigger))
}

/**
 * A live grid of colors, such as a waterfall of spectra. Each sample of [ring] is one column of cells, and each channel of the ring
 * is one row, channel 0 at the lowest y. The x axis shows the last [window] of time, in the time unit of the ring.
 *
 * A column covers the time since the sample before it. A pause of more than four usual steps stays empty. When a pixel holds
 * several samples, it shows the highest one, so a short peak is not lost.
 *
 * ```
 * streamRaster(spectra, window = 10_000, values = -100.0..0.0, y = 0.0..24_000.0)
 * ```
 *
 * @param values the values at the two ends of the colors. They are fixed, so a color keeps its meaning while the plot moves.
 * @param y the outer edges of the rows in data units, for example the frequency range.
 * @param norm how values map to colors: [ColorNorm.Linear] or [ColorNorm.Log].
 * @param smooth blends between cells. Off, each cell is a sharp square.
 */
public fun CartesianScope.streamRaster(
    ring: TimeSeriesRing,
    window: Long,
    values: ClosedFloatingPointRange<Double>,
    y: ClosedFloatingPointRange<Double> = 0.0..ring.channels.toDouble(),
    norm: ColorNorm = ColorNorm.Linear,
    smooth: Boolean = false,
    style: LayerScope<Nothing>.() -> Unit = {},
) {
    require(window > 0) { "window must be positive, got $window" }
    require(values.start.isFinite() && values.endInclusive.isFinite() && values.start < values.endInclusive) { "values must go from a lower to a higher number, got $values" }
    require(y.start.isFinite() && y.endInclusive.isFinite() && y.start < y.endInclusive) { "y must go from a lower to a higher number, got $y" }
    require(norm != ColorNorm.EqualHistogram) { "a live grid has no fixed histogram: use ColorNorm.Linear or ColorNorm.Log" }
    require(norm != ColorNorm.Log || values.start > 0.0) { "a log norm needs positive values, got $values" }
    addLayer(
        MarkKind.StreamRaster, null, null, null, null, LayerScope<Nothing>().apply(style),
        stream = StreamSpec(ring, 0, window, StreamMode.Scroll, raster = StreamRasterSpec(y.start, y.endInclusive, values.start, values.endInclusive, norm, smooth)),
    )
}

// Polar marks.

/** A wedge for each row: x picks the angle band and y the radius. */
public inline fun <T, reified X, reified Y> PolarScope.bar(
    data: List<T>, noinline x: (T) -> X, noinline y: (T) -> Y, noinline style: BarScope<T>.() -> Unit = {},
) {
    addLayer(MarkKind.Bar, data, null, rowChannel(x, scaleKindOf(X::class)), rowChannel(y, scaleKindOf(Y::class)), BarScope<T>().apply(style))
}

/** A closed line around the center, as in a radar chart. */
public inline fun <T, reified X, reified Y> PolarScope.line(
    data: List<T>, noinline x: (T) -> X, noinline y: (T) -> Y, noinline style: LineScope<T>.() -> Unit = {},
) {
    addLayer(MarkKind.Line, data, null, rowChannel(x, scaleKindOf(X::class)), rowChannel(y, scaleKindOf(Y::class)), LineScope<T>().apply(style))
}

/** A point for each row. */
public inline fun <T, reified X, reified Y> PolarScope.point(
    data: List<T>, noinline x: (T) -> X, noinline y: (T) -> Y, noinline style: PointScope<T>.() -> Unit = {},
) {
    addLayer(MarkKind.Point, data, null, rowChannel(x, scaleKindOf(X::class)), rowChannel(y, scaleKindOf(Y::class)), PointScope<T>().apply(style))
}

/**
 * A pie: one wedge per row, sized by [value] and colored by [category]. Set [PolarScope.innerRadius] for a
 * donut. [labels] puts the percents inside the slices, or the names and percents outside with leader lines.
 */
public inline fun <T, reified V : Number, reified C> PolarScope.pie(
    data: List<T>, noinline value: (T) -> V, noinline category: (T) -> C, maxSlices: Int = 8, other: String = "Other",
    labels: PieLabels = PieLabels.None, noinline style: LayerScope<T>.() -> Unit = {},
) {
    pieLayer(data, null, rowChannel(value, ScaleKind.Continuous), rowChannel(category, scaleKindOf(C::class)), maxSlices, other, labels, style)
}

@PublishedApi
internal fun <T> PolarScope.pieLayer(
    data: List<T>?, table: DataTable?, value: ChannelSpec, category: ChannelSpec, maxSlices: Int, other: String, labels: PieLabels,
    style: LayerScope<T>.() -> Unit,
) {
    require(maxSlices >= 2) { "maxSlices must be 2 or more, got $maxSlices" }
    thetaFromY = true
    addLayer(MarkKind.Bar, data, table, ChannelSpec.Constant(""), value, LayerScope<T>().apply {
        style()
        channels[Aes.Color] = category
        pieLabels = labels
        position = PositionSpec.Stack(normalize = true)
    }, StatSpec.TopN(maxSlices, other))
}

// The line takes the colors and groups of its points.
@PublishedApi
internal fun <T> CartesianScope.qqLine(data: List<T>?, table: DataTable?, y: ChannelSpec, points: PointScope<T>) {
    val line = CurveScope<T>()
    for (aes in listOf(Aes.Color, Aes.Alpha, Aes.Group)) points.channels[aes]?.let { line.channels[aes] = it }
    line.name = points.name?.let { "$it line" }
    line.showInLegend = false
    line.sharesColor()
    addLayer(MarkKind.Line, data, table, null, y, line, qqStat(true))
}

@PublishedApi
internal fun countStat(): StatSpec = StatSpec.Count

@PublishedApi
internal fun densityStat(bandwidth: Double?): StatSpec {
    require(bandwidth == null || bandwidth > 0.0) { "bandwidth must be positive, got $bandwidth" }
    return StatSpec.Density(bandwidth, 256)
}

@PublishedApi
internal fun violinStat(bandwidth: Double?): StatSpec {
    require(bandwidth == null || bandwidth > 0.0) { "bandwidth must be positive, got $bandwidth" }
    return StatSpec.Violin(bandwidth)
}

@PublishedApi
internal fun smoothStat(level: Double?, method: SmoothMethod, span: Double, degree: Int): StatSpec {
    require(level == null || (level > 0.0 && level < 1.0)) { "level must be between 0 and 1, got $level" }
    require(span > 0.0 && span <= 1.0) { "span must be above 0 and at most 1, got $span" }
    require(degree >= 1) { "degree must be 1 or more, got $degree" }
    return StatSpec.Smooth(level, 100, method, span, degree)
}

@PublishedApi
internal fun bin2dStat(binsX: Int, binsY: Int): StatSpec {
    require(binsX >= 1 && binsY >= 1) { "bins must be 1 or more, got $binsX × $binsY" }
    return StatSpec.Bin2D(binsX, binsY)
}

@PublishedApi
internal fun qqStat(line: Boolean): StatSpec = StatSpec.Qq(line)

@PublishedApi
internal fun summaryStat(interval: SummaryInterval): StatSpec = StatSpec.Summary(interval)

@PublishedApi
internal fun hexStat(bins: Int): StatSpec {
    require(bins >= 1) { "bins must be 1 or more, got $bins" }
    return StatSpec.Hex(bins)
}

@PublishedApi
internal fun rollingStat(window: Int): StatSpec {
    require(window >= 1) { "window must be 1 or more, got $window" }
    return StatSpec.Rolling(window)
}

@PublishedApi
internal fun ecdfStat(): StatSpec = StatSpec.Ecdf

@PublishedApi
internal fun boxStat(whisker: Double, notch: Boolean = false): StatSpec {
    require(whisker >= 0.0) { "whisker must be zero or more, got $whisker" }
    return StatSpec.Box(whisker, notch)
}
