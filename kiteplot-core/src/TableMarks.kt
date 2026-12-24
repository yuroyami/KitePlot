/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot

import io.github.yuroyami.kiteplot.color.PlotColor
import io.github.yuroyami.kiteplot.data.DataTable
import io.github.yuroyami.kiteplot.stat.Aggregate
import io.github.yuroyami.kiteplot.stat.TimeStep

// The table form of each mark: columns are named, and the type of a column picks its scale. A spec built only
// from column names holds no code.

/** A point for each row of [table]. */
public fun CartesianScope.point(table: DataTable, x: String, y: String, style: PointScope<TableRow>.() -> Unit = {}) {
    addLayer(MarkKind.Point, null, table, columnChannel(table, x), columnChannel(table, y), PointScope<TableRow>(table).apply(style))
}

/** A line through the rows of [table] in x order. */
public fun CartesianScope.line(table: DataTable, x: String, y: String, style: LineScope<TableRow>.() -> Unit = {}) {
    addLayer(MarkKind.Line, null, table, columnChannel(table, x), columnChannel(table, y), LineScope<TableRow>(table).apply(style))
}

/** An area under the rows of [table]. */
public fun CartesianScope.area(table: DataTable, x: String, y: String, style: AreaScope<TableRow>.() -> Unit = {}) {
    addLayer(MarkKind.Area, null, table, columnChannel(table, x), columnChannel(table, y), AreaScope<TableRow>(table).apply(style))
}

/** A bar for each row of [table]. */
public fun CartesianScope.bar(table: DataTable, x: String, y: String, style: BarScope<TableRow>.() -> Unit = {}) {
    addLayer(MarkKind.Bar, null, table, columnChannel(table, x), columnChannel(table, y), BarScope<TableRow>(table).apply(style))
}

/** A text for each row of [table]. Set the text with `label`. */
public fun CartesianScope.text(table: DataTable, x: String, y: String, style: TextScope<TableRow>.() -> Unit = {}) {
    addLayer(MarkKind.Text, null, table, columnChannel(table, x), columnChannel(table, y), TextScope<TableRow>(table).apply(style))
}

/** A histogram of the column [x]. */
public fun CartesianScope.histogram(table: DataTable, x: String, bins: Int? = null, output: BinOutput = BinOutput.Count, style: HistogramScope<TableRow>.() -> Unit = {}) {
    val scope = HistogramScope<TableRow>(table).apply(style)
    addLayer(MarkKind.Bar, null, table, columnChannel(table, x, ScaleKind.Continuous), null, scope, scope.stat(bins, output))
}

/** A density curve of the column [x]. */
public fun CartesianScope.density(table: DataTable, x: String, bandwidth: Double? = null, style: CurveScope<TableRow>.() -> Unit = {}) {
    addLayer(MarkKind.Line, null, table, columnChannel(table, x, ScaleKind.Continuous), null, CurveScope<TableRow>(table).apply(style), densityStat(bandwidth))
}

/** A Tukey box plot of [y] for each category of [x]. */
public fun CartesianScope.boxplot(table: DataTable, x: String, y: String, whisker: Double = 1.5, notch: Boolean = false, style: BandScope<TableRow>.() -> Unit = {}) {
    addLayer(MarkKind.Box, null, table, columnChannel(table, x, ScaleKind.Category), columnChannel(table, y, ScaleKind.Continuous), BandScope<TableRow>(table).apply(style), boxStat(whisker, notch))
}

/** A fitted curve of [y] on [x], with a confidence band at [level]. */
public fun CartesianScope.smooth(table: DataTable, x: String, y: String, level: Double? = 0.95, method: SmoothMethod = SmoothMethod.Linear, span: Double = 0.75, degree: Int = 2, style: CurveScope<TableRow>.() -> Unit = {}) {
    addLayer(MarkKind.Line, null, table, columnChannel(table, x, ScaleKind.Continuous), columnChannel(table, y, ScaleKind.Continuous), CurveScope<TableRow>(table).apply(style), smoothStat(level, method, span, degree))
}

/** The empirical cumulative distribution of the column [x]. */
public fun CartesianScope.ecdf(table: DataTable, x: String, style: CurveScope<TableRow>.() -> Unit = {}) {
    addLayer(MarkKind.Line, null, table, columnChannel(table, x, ScaleKind.Continuous), null, CurveScope<TableRow>(table).apply { curve(Curve.StepAfter); style() }, ecdfStat())
}

/** A violin of [y] for each category of [x]. */
public fun CartesianScope.violin(table: DataTable, x: String, y: String, bandwidth: Double? = null, style: BandScope<TableRow>.() -> Unit = {}) {
    addLayer(MarkKind.Violin, null, table, columnChannel(table, x, ScaleKind.Category), columnChannel(table, y, ScaleKind.Continuous), BandScope<TableRow>(table).apply(style), violinStat(bandwidth))
}

/** A 2D histogram of [x] and [y] in equal cells. */
public fun CartesianScope.bin2d(table: DataTable, x: String, y: String, bins: Int = 30, binsY: Int = bins, style: LayerScope<TableRow>.() -> Unit = {}) {
    addLayer(MarkKind.Tile, null, table, columnChannel(table, x, ScaleKind.Continuous), columnChannel(table, y, ScaleKind.Continuous), LayerScope<TableRow>(table).apply(style), bin2dStat(bins, binsY))
}

/** A hexagon histogram of [x] and [y]. */
public fun CartesianScope.hexbin(table: DataTable, x: String, y: String, bins: Int = 30, style: LayerScope<TableRow>.() -> Unit = {}) {
    addLayer(MarkKind.Hex, null, table, columnChannel(table, x, ScaleKind.Continuous), columnChannel(table, y, ScaleKind.Continuous), LayerScope<TableRow>(table).apply(style), hexStat(bins))
}

/** A normal Q-Q plot of the column [y], with a line through its quartiles when [line] is true. */
public fun CartesianScope.qq(table: DataTable, y: String, line: Boolean = true, style: PointScope<TableRow>.() -> Unit = {}) {
    val values = columnChannel(table, y, ScaleKind.Continuous)
    val points = PointScope<TableRow>(table).apply(style)
    addLayer(MarkKind.Point, null, table, null, values, points, qqStat(false))
    if (line) qqLine(null, table, values, points)
}

/** A point at [y] with a vertical error bar from [low] to [high], for each row of [table]. */
public fun CartesianScope.errorbar(table: DataTable, x: String, y: String, low: String, high: String, style: BandScope<TableRow>.() -> Unit = {}) {
    addLayer(MarkKind.Range, null, table, columnChannel(table, x), columnChannel(table, y, ScaleKind.Continuous), BandScope<TableRow>(table).apply {
        setColumn(Aes.YMin, low, ScaleKind.Continuous)
        setColumn(Aes.YMax, high, ScaleKind.Continuous)
        style()
    })
}

/** The center of [y] with its [interval] for each category of [x]. */
public fun CartesianScope.summary(table: DataTable, x: String, y: String, interval: SummaryInterval = SummaryInterval.ConfidenceInterval, style: BandScope<TableRow>.() -> Unit = {}) {
    addLayer(MarkKind.Range, null, table, columnChannel(table, x, ScaleKind.Category), columnChannel(table, y, ScaleKind.Continuous), BandScope<TableRow>(table).apply(style), summaryStat(interval))
}

/** The mean of [y] over the last [window] rows in x order. */
public fun CartesianScope.rolling(table: DataTable, x: String, y: String, window: Int, style: CurveScope<TableRow>.() -> Unit = {}) {
    addLayer(MarkKind.Line, null, table, columnChannel(table, x), columnChannel(table, y, ScaleKind.Continuous), CurveScope<TableRow>(table).apply(style), rollingStat(window))
}

/** A filled shape through the rows of [table], in row order. */
public fun CartesianScope.polygon(table: DataTable, x: String, y: String, style: StrokeScope<TableRow>.() -> Unit = {}) {
    addLayer(MarkKind.Polygon, null, table, columnChannel(table, x, ScaleKind.Continuous), columnChannel(table, y, ScaleKind.Continuous), StrokeScope<TableRow>(table).apply(style))
}

/** A candlestick for each row of [table]. */
public fun CartesianScope.candlestick(
    table: DataTable, x: String, open: String, high: String, low: String, close: String,
    up: PlotColor = PlotColor.rgb(0x26A69A), down: PlotColor = PlotColor.rgb(0xEF5350), style: SeriesScope<TableRow>.() -> Unit = {},
) {
    candles(null, table, columnChannel(table, x), columnChannel(table, open, ScaleKind.Continuous), columnChannel(table, high, ScaleKind.Continuous),
        columnChannel(table, low, ScaleKind.Continuous), columnChannel(table, close, ScaleKind.Continuous),
        ChannelSpec.Literal(Formula.Rising(open, close, up, down)), SeriesScope<TableRow>(table), style)
}

/** An OHLC bar for each row of [table]. */
public fun CartesianScope.ohlc(
    table: DataTable, x: String, open: String, high: String, low: String, close: String,
    up: PlotColor = PlotColor.rgb(0x26A69A), down: PlotColor = PlotColor.rgb(0xEF5350), style: StrokeScope<TableRow>.() -> Unit = {},
) {
    candles(null, table, columnChannel(table, x), columnChannel(table, open, ScaleKind.Continuous), columnChannel(table, high, ScaleKind.Continuous),
        columnChannel(table, low, ScaleKind.Continuous), columnChannel(table, close, ScaleKind.Continuous),
        ChannelSpec.Literal(Formula.Rising(open, close, up, down)), StrokeScope<TableRow>(table).also { it.ohlc = true }, style)
}

/** A straight line from ([x], [y]) to ([xEnd], [yEnd]) for each row of [table]. */
public fun CartesianScope.segment(
    table: DataTable, x: String, y: String, xEnd: String, yEnd: String, arrow: Boolean = false, style: SegmentScope<TableRow>.() -> Unit = {},
) {
    addLayer(MarkKind.Segment, null, table, columnChannel(table, x, ScaleKind.Continuous), columnChannel(table, y, ScaleKind.Continuous), SegmentScope<TableRow>(table).apply {
        setColumn(Aes.XEnd, xEnd, ScaleKind.Continuous)
        setColumn(Aes.YEnd, yEnd, ScaleKind.Continuous)
        this.arrow = arrow
        style()
    })
}

/** A curve of the given [shape] from ([x], [y]) to ([xEnd], [yEnd]) for each row of [table]. */
public fun CartesianScope.link(
    table: DataTable, x: String, y: String, xEnd: String, yEnd: String, shape: LinkShape = LinkShape.Horizontal,
    style: SegmentScope<TableRow>.() -> Unit = {},
) {
    segment(table, x, y, xEnd, yEnd) {
        link = shape
        style()
    }
}

/** An arrow from ([x], [y]) along ([dx], [dy]) times [scale] for each row of [table]. */
public fun CartesianScope.vector(
    table: DataTable, x: String, y: String, dx: String, dy: String, scale: Double = 1.0, style: SegmentScope<TableRow>.() -> Unit = {},
) {
    // The check of the columns happens here, because the arrow ends are computed.
    for (column in listOf(dx, dy)) columnChannel(table, column, ScaleKind.Continuous)
    addLayer(MarkKind.Segment, null, table, columnChannel(table, x, ScaleKind.Continuous), columnChannel(table, y, ScaleKind.Continuous), SegmentScope<TableRow>(table).apply {
        channels[Aes.XEnd] = ChannelSpec.Scaled(Formula.Plus(x, dx, scale), ScaleKind.Continuous)
        channels[Aes.YEnd] = ChannelSpec.Scaled(Formula.Plus(y, dy, scale), ScaleKind.Continuous)
        arrow = true
        style()
    })
}

/** A line through the rows of [table] in row order whose width follows [width], up to [maxWidth] scene units. */
public fun CartesianScope.trail(
    table: DataTable, x: String, y: String, width: String, maxWidth: Float = 12f, style: SeriesScope<TableRow>.() -> Unit = {},
) {
    require(maxWidth > 0f) { "maxWidth must be positive, got $maxWidth" }
    addLayer(MarkKind.Trail, null, table, columnChannel(table, x), columnChannel(table, y, ScaleKind.Continuous), SeriesScope<TableRow>(table).apply {
        setColumn(Aes.Size, width, ScaleKind.Continuous)
        lineWidth = maxWidth
        style()
    })
}

/** A line of [y] resampled into time buckets of [every]. The column [x] must hold times. */
public fun CartesianScope.resample(
    table: DataTable, x: String, y: String, every: TimeStep, using: Aggregate = Aggregate.Mean, style: CurveScope<TableRow>.() -> Unit = {},
) {
    addLayer(MarkKind.Line, null, table, columnChannel(table, x, ScaleKind.Time), columnChannel(table, y, ScaleKind.Continuous),
        CurveScope<TableRow>(table).apply(style), StatSpec.Resample(every, using))
}

/** The 2D density of [x] and [y] as contour lines, or as filled bands with [filled]. */
public fun CartesianScope.density2d(
    table: DataTable, x: String, y: String, filled: Boolean = false, count: Int = 8, gridSize: Int = 80, style: SegmentScope<TableRow>.() -> Unit = {},
) {
    require(count >= 1) { "count must be 1 or more, got $count" }
    require(gridSize >= 8) { "gridSize must be 8 or more, got $gridSize" }
    addLayer(if (filled) MarkKind.Mesh else MarkKind.Line, null, table, columnChannel(table, x, ScaleKind.Continuous),
        columnChannel(table, y, ScaleKind.Continuous), SegmentScope<TableRow>(table).apply(style), StatSpec.Density2d(count, filled, gridSize))
}

/** The running total of [y] in x order. */
public fun CartesianScope.cumulative(table: DataTable, x: String, y: String, style: CurveScope<TableRow>.() -> Unit = {}) {
    addLayer(MarkKind.Line, null, table, columnChannel(table, x), columnChannel(table, y, ScaleKind.Continuous), CurveScope<TableRow>(table).apply(style), StatSpec.Cumulative)
}

/** [y] rebased to [base] at the first row of each group in x order. */
public fun CartesianScope.normalized(table: DataTable, x: String, y: String, base: Double = 100.0, style: CurveScope<TableRow>.() -> Unit = {}) {
    addLayer(MarkKind.Line, null, table, columnChannel(table, x), columnChannel(table, y, ScaleKind.Continuous), CurveScope<TableRow>(table).apply(style), StatSpec.Rebase(base))
}

/** A bar for each category of [x], as high as its number of rows. */
public fun CartesianScope.countBar(table: DataTable, x: String, style: BinScope<TableRow>.() -> Unit = {}) {
    addLayer(MarkKind.Bar, null, table, columnChannel(table, x), null, BinScope<TableRow>(table).apply(style), countStat())
}

/** A heatmap cell for each row of [table], colored by [value]. */
public fun CartesianScope.tile(table: DataTable, x: String, y: String, value: String, style: LayerScope<TableRow>.() -> Unit = {}) {
    tileLayer(null, table, columnChannel(table, x), columnChannel(table, y), columnChannel(table, value, ScaleKind.Continuous), style)
}

/** One row of [table] for each item, drawn by a [CustomMark] of table rows. */
public fun CartesianScope.mark(mark: CustomMark<TableRow>, table: DataTable, x: String, y: String, style: SeriesScope<TableRow>.() -> Unit = {}) {
    addLayer(MarkKind.Custom, null, table, columnChannel(table, x), columnChannel(table, y), SeriesScope<TableRow>(table).apply(style), custom = mark)
}

/** A wedge for each row of [table]: [x] picks the angle band and [y] the radius. */
public fun PolarScope.bar(table: DataTable, x: String, y: String, style: BarScope<TableRow>.() -> Unit = {}) {
    addLayer(MarkKind.Bar, null, table, columnChannel(table, x), columnChannel(table, y), BarScope<TableRow>(table).apply(style))
}

/** A closed line around the center through the rows of [table]. */
public fun PolarScope.line(table: DataTable, x: String, y: String, style: LineScope<TableRow>.() -> Unit = {}) {
    addLayer(MarkKind.Line, null, table, columnChannel(table, x), columnChannel(table, y), LineScope<TableRow>(table).apply(style))
}

/** A point for each row of [table]. */
public fun PolarScope.point(table: DataTable, x: String, y: String, style: PointScope<TableRow>.() -> Unit = {}) {
    addLayer(MarkKind.Point, null, table, columnChannel(table, x), columnChannel(table, y), PointScope<TableRow>(table).apply(style))
}

/** A pie with one wedge per row of [table], sized by [value] and colored by [category]. */
public fun PolarScope.pie(
    table: DataTable, value: String, category: String, maxSlices: Int = 8, other: String = "Other", labels: PieLabels = PieLabels.None,
    style: LayerScope<TableRow>.() -> Unit = {},
) {
    pieLayer(null, table, columnChannel(table, value, ScaleKind.Continuous), columnChannel(table, category, ScaleKind.Category), maxSlices, other, labels, style)
}

internal fun TableRow.number(column: String): Double = (get(column) as? Number)?.toDouble() ?: Double.NaN
