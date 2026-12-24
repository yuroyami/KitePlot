/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot

import io.github.yuroyami.kiteplot.color.Colormap
import io.github.yuroyami.kiteplot.color.PlotColor
import io.github.yuroyami.kiteplot.data.DataTable
import io.github.yuroyami.kiteplot.format.NumberFormat
import io.github.yuroyami.kiteplot.format.PlotLocale
import io.github.yuroyami.kiteplot.format.ValueUnit
import io.github.yuroyami.kiteplot.pipeline.ColorScales
import io.github.yuroyami.kiteplot.scale.Interval
import io.github.yuroyami.kiteplot.scale.ScaleTransform
import io.github.yuroyami.kiteplot.scale.TradingCalendar
import io.github.yuroyami.kiteplot.scene.MarkerShape
import io.github.yuroyami.kiteplot.stat.BinRule
import io.github.yuroyami.kiteplot.theme.Theme
import kotlin.math.sqrt
import kotlin.reflect.KClass
import kotlin.time.Duration
import kotlin.time.ExperimentalTime
import kotlin.time.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone

/** The trained scales of point markers: the levels that get a shape each, and the range of the values that set sizes. */
internal data class MarkerScales(val levels: List<String> = emptyList(), val sizes: Interval? = null, val sizeUnit: ValueUnit? = null) {
    fun shapeOf(level: String, theme: Theme): MarkerShape =
        levels.indexOf(level).let { if (it < 0 || theme.shapes.isEmpty()) MarkerShape.Circle else theme.shapes[it % theme.shapes.size] }

    /** The dash of the lines of [level]. The first level has a solid line. */
    fun dashOf(level: String): FloatArray? = DASHES[levels.indexOf(level).coerceAtLeast(0) % DASHES.size]

    /** The size of a point whose value is [value]. The area grows evenly with the value. */
    fun sizeOf(value: Double, theme: Theme): Float {
        val d = sizes
        val least = (theme.pointSize * 0.6).let { it * it }
        val most = (theme.pointSize * 3.0).let { it * it }
        val t = if (d != null && d.high > d.low && value.isFinite()) (value - d.low) / (d.high - d.low) else 0.5
        return sqrt(least + (most - least) * t).toFloat()
    }

    private companion object {
        // Solid, dashed, dotted, dash and dot, long dashes, two dots and a dash.
        val DASHES = listOf(null, floatArrayOf(6f, 4f), floatArrayOf(1f, 4f), floatArrayOf(8f, 4f, 1f, 4f), floatArrayOf(14f, 5f), floatArrayOf(8f, 4f, 1f, 4f, 1f, 4f))
    }
}

/** The kind of scale a channel needs. It comes from the type that the accessor returns. */
public enum class ScaleKind {
    /** Numbers, and `Duration` as a number of seconds. */
    Continuous,

    /** `Instant`, `LocalDate` and `LocalDateTime`. */
    Time,

    /** Anything else: strings, enums, booleans. */
    Category,
}

/** Picks the scale kind of a type. Inline mark functions call it with their reified type. */
@OptIn(ExperimentalTime::class)
@PublishedApi
internal fun scaleKindOf(type: KClass<*>): ScaleKind = when (type) {
    Double::class, Float::class, Int::class, Long::class, Short::class, Byte::class, Number::class, Duration::class -> ScaleKind.Continuous
    Instant::class, LocalDate::class, LocalDateTime::class -> ScaleKind.Time
    else -> ScaleKind.Category
}

/** The channels a layer can map data to. */
@PublishedApi
internal enum class Aes { X, Y, YMin, YMax, Open, XEnd, YEnd, Color, Size, Shape, Alpha, Label, Group, Key, Text }

/** How a layer reads one channel. */
@PublishedApi
internal sealed class ChannelSpec {
    /** One value for every row. */
    class Constant(val value: Any) : ChannelSpec() {
        override fun equals(other: Any?): Boolean = other is Constant && other.value == value
        override fun hashCode(): Int = value.hashCode()
    }

    /** A value per row, used as it is, with no scale and no legend. */
    class Literal(val read: (Any?) -> Any?, val formula: Formula? = null) : ChannelSpec() {
        constructor(formula: Formula) : this(formula::of, formula)

        override fun equals(other: Any?): Boolean = other is Literal && other.formula == formula && (formula != null || other.read == read)
        override fun hashCode(): Int = formula?.hashCode() ?: read.hashCode()
    }

    /** A value per row that goes through a scale of [kind]. [column] names the column in the table form. */
    class Scaled(val read: ((Any?) -> Any?)?, val column: String?, val kind: ScaleKind?, val formula: Formula? = null) : ChannelSpec() {
        constructor(formula: Formula, kind: ScaleKind) : this(formula::of, null, kind, formula)

        override fun equals(other: Any?): Boolean =
            other is Scaled && other.formula == formula && (formula != null || other.read == read) && other.column == column && other.kind == kind

        override fun hashCode(): Int = (formula?.hashCode() ?: read?.hashCode() ?: 0) * 31 + (column?.hashCode() ?: 0)
    }
}

/** A value that a mark computes from a row. It is data and not a lambda, so two plots can compare it and [io.github.yuroyami.kiteplot.json.PlotJson] can write it. */
internal sealed class Formula {
    abstract fun of(row: Any?): Any?

    /** The row of the layer, for a layer that holds its own texts. */
    data object Itself : Formula() {
        override fun of(row: Any?): Any? = row
    }

    /** [column] plus [scale] times [plus]. */
    data class Plus(val column: String, val plus: String, val scale: Double) : Formula() {
        override fun of(row: Any?): Any = (row as TableRow).let { it.number(column) + it.number(plus) * scale }
    }

    /** [up] when [close] is at [open] or above it, and [down] when not. */
    data class Rising(val open: String, val close: String, val up: PlotColor, val down: PlotColor) : Formula() {
        override fun of(row: Any?): Any = (row as TableRow).let { if (it.number(close) >= it.number(open)) up else down }
    }
}

/** The data of a layer: a list of rows or a [DataTable]. */
internal sealed class LayerData {
    abstract val size: Int

    class Rows(val rows: List<Any?>) : LayerData() {
        override val size: Int get() = rows.size
        override fun equals(other: Any?): Boolean = other is Rows && other.rows == rows
        // The size only: a hash of every row would read all the data each time.
        override fun hashCode(): Int = rows.size
    }

    class Table(val table: DataTable) : LayerData() {
        override val size: Int get() = table.rowCount
        override fun equals(other: Any?): Boolean = other is Table && other.table === table
        override fun hashCode(): Int = table.hashCode()
    }

    /** No rows: the mark computes its own, for example a function or a reference line. */
    object None : LayerData() {
        override val size: Int get() = 0
    }
}

/** The geometry a layer draws. */
@PublishedApi
internal enum class MarkKind { Point, Line, Area, Bar, HRule, VRule, SlopeRule, HBand, VBand, Text, Function, Tile, Raster, Stream, StreamRaster, Signal, Box, Violin, Range, Hex, Mesh, Polygon, Candle, Segment, Trail, Shape, Custom }

/** How a line goes from one point to the next. */
public enum class Curve {
    Linear,

    /** A smooth curve that never overshoots the data (Fritsch and Carlson). */
    Monotone,

    /** A smooth curve through points in any direction, such as a path. It stays close to the straight lines (centripetal Catmull-Rom). */
    CatmullRom,

    /**
     * The smoothest curve through the points (a natural cubic spline). It can go past the highest and the lowest point.
     * The axis covers the data only, so the edge of the plot can cut such a part.
     */
    Natural,

    /** Steps that change at each point. */
    StepAfter,

    /** Steps that change halfway between points. */
    StepMiddle,

    /** Steps that change just before each point. */
    StepBefore,
}

/** How bars or areas of different groups share space. */
internal sealed class PositionSpec {
    object Identity : PositionSpec()
    class Stack(val normalize: Boolean, val centered: Boolean = false) : PositionSpec() {
        override fun equals(other: Any?): Boolean = other is Stack && other.normalize == normalize && other.centered == centered
        override fun hashCode(): Int = normalize.hashCode() * 31 + centered.hashCode()
    }
    class Dodge(val padding: Float) : PositionSpec() {
        override fun equals(other: Any?): Boolean = other is Dodge && other.padding == padding
        override fun hashCode(): Int = padding.hashCode()
    }
    /** Texts away from their places, in scene units. */
    data class Nudge(val right: Float, val up: Float) : PositionSpec()
    class Swarm(val gap: Float) : PositionSpec() {
        override fun equals(other: Any?): Boolean = other is Swarm && other.gap == gap
        override fun hashCode(): Int = gap.hashCode()
    }
    class Jitter(val width: Float, val height: Float, val seed: Int) : PositionSpec() {
        override fun equals(other: Any?): Boolean = other is Jitter && other.width == width && other.height == height && other.seed == seed
        override fun hashCode(): Int = (width.hashCode() * 31 + height.hashCode()) * 31 + seed
    }
}

/** How a histogram cuts its range into bins. */
internal sealed class BinCut {
    /** One bin for each integer when all values are integers, and the Freedman-Diaconis rule for other numbers. */
    data object Auto : BinCut()
    data class Count(val bins: Int) : BinCut()
    data class Width(val width: Double) : BinCut()
    data class Edges(val edges: List<Double>) : BinCut()
    data class Rule(val rule: BinRule) : BinCut()
}

/** How a layer changes its rows before it draws them. */
@PublishedApi
internal sealed class StatSpec {
    object Identity : StatSpec()

    /** The rows as they are, drawn in row order instead of x order, as for a parametric curve. */
    object InOrder : StatSpec()

    /** Bins x into a histogram. */
    data class Bin(val cut: BinCut, val output: BinOutput, val cumulative: Boolean) : StatSpec()

    /** Counts the rows of each x category. */
    object Count : StatSpec()

    /** A Gaussian kernel density of x, one curve per group. Null bandwidth uses the rule of Scott. */
    class Density(val bandwidth: Double?, val points: Int) : StatSpec() {
        override fun equals(other: Any?): Boolean = other is Density && other.bandwidth == bandwidth && other.points == points
        override fun hashCode(): Int = (bandwidth?.hashCode() ?: 0) * 31 + points
    }

    /** The box of y for each x category, with a Gaussian kernel density of y. */
    class Violin(val bandwidth: Double?) : StatSpec() {
        override fun equals(other: Any?): Boolean = other is Violin && other.bandwidth == bandwidth
        override fun hashCode(): Int = bandwidth?.hashCode() ?: 0
    }

    /** A fit of y on x per group. A linear fit has a confidence band at [level], or none when null. */
    class Smooth(
        val level: Double?, val points: Int, val method: SmoothMethod = SmoothMethod.Linear, val span: Double = 0.75, val degree: Int = 2,
    ) : StatSpec() {
        override fun equals(other: Any?): Boolean = other is Smooth && other.level == level && other.points == points &&
            other.method == method && other.span == span && other.degree == degree
        override fun hashCode(): Int = ((level?.hashCode() ?: 0) * 31 + points) * 31 + method.hashCode()
    }

    /** Contour lines of [grid] at [levels], or at [count] even levels when [levels] is null. */
    class Contour(
        val grid: ValueGrid, val x0: Double, val x1: Double, val y0: Double, val y1: Double, val levels: DoubleArray?, val count: Int,
        val filled: Boolean = false,
    ) : StatSpec() {
        override fun equals(other: Any?): Boolean = other is Contour && other.grid == grid && other.x0 == x0 && other.x1 == x1 &&
            other.y0 == y0 && other.y1 == y1 && other.levels.contentEquals(levels) && other.count == count && other.filled == filled
        override fun hashCode(): Int = grid.hashCode() * 31 + count
    }

    /** Counts the rows in a grid of [binsX] × [binsY] equal cells over the x and y range. */
    class Bin2D(val binsX: Int, val binsY: Int) : StatSpec() {
        override fun equals(other: Any?): Boolean = other is Bin2D && other.binsX == binsX && other.binsY == binsY
        override fun hashCode(): Int = binsX * 31 + binsY
    }

    /**
     * Sums y by color category. With more than [max] categories, the biggest max - 1 stay and the rest merge
     * into one category named [other], placed last.
     */
    class TopN(val max: Int, val other: String) : StatSpec() {
        override fun equals(other: Any?): Boolean = other is TopN && other.max == max && other.other == this.other
        override fun hashCode(): Int = max * 31 + other.hashCode()
    }

    /** Normal quantiles against the sorted y values per group, or the line through their quartiles when [line]. */
    class Qq(val line: Boolean) : StatSpec() {
        override fun equals(other: Any?): Boolean = other is Qq && other.line == line
        override fun hashCode(): Int = line.hashCode()
    }

    /** The center and the interval of y for each x category. */
    class Summary(val interval: SummaryInterval) : StatSpec() {
        override fun equals(other: Any?): Boolean = other is Summary && other.interval == interval
        override fun hashCode(): Int = interval.hashCode()
    }

    /** Counts the rows in hexagons, [bins] across the x range. */
    class Hex(val bins: Int) : StatSpec() {
        override fun equals(other: Any?): Boolean = other is Hex && other.bins == bins
        override fun hashCode(): Int = bins
    }

    /** One row per time bucket of [step] and group, with the [how] of its y values. */
    class Resample(val step: io.github.yuroyami.kiteplot.stat.TimeStep, val how: io.github.yuroyami.kiteplot.stat.Aggregate) : StatSpec() {
        override fun equals(other: Any?): Boolean = other is Resample && other.step == step && other.how == how
        override fun hashCode(): Int = step.hashCode() * 31 + how.hashCode()
    }

    /** A 2D kernel density of x and y on a grid of [size] cells per side, drawn as contours. */
    class Density2d(val count: Int, val filled: Boolean, val size: Int) : StatSpec() {
        override fun equals(other: Any?): Boolean = other is Density2d && other.count == count && other.filled == filled && other.size == size
        override fun hashCode(): Int = (count * 31 + size) * 2 + (if (filled) 1 else 0)
    }

    /** The running total of y in x order, per group. */
    object Cumulative : StatSpec()

    /** y divided by the first finite y in x order and times [base], per group. */
    class Rebase(val base: Double) : StatSpec() {
        override fun equals(other: Any?): Boolean = other is Rebase && other.base == base
        override fun hashCode(): Int = base.hashCode()
    }

    /** A stat written by a user, run once per group. */
    class Custom(val stat: io.github.yuroyami.kiteplot.Stat) : StatSpec() {
        override fun equals(other: Any?): Boolean = other is Custom && other.stat === stat
        override fun hashCode(): Int = stat.hashCode()
    }

    /** The mean of the last [window] values of y in x order, per group. */
    class Rolling(val window: Int) : StatSpec() {
        override fun equals(other: Any?): Boolean = other is Rolling && other.window == window
        override fun hashCode(): Int = window
    }

    /** The share of rows at or below each x value, per group. */
    object Ecdf : StatSpec()

    /** The Tukey box of y for each x category. */
    class Box(val whisker: Double, val notch: Boolean = false) : StatSpec() {
        override fun equals(other: Any?): Boolean = other is Box && other.whisker == whisker && other.notch == notch
        override fun hashCode(): Int = whisker.hashCode() * 31 + notch.hashCode()
    }

    /** Samples y = f(x) over the x range. */
    class Sample(val f: (Double) -> Double, val from: Double?, val to: Double?, val points: Int) : StatSpec() {
        override fun equals(other: Any?): Boolean = other is Sample && other.f == f && other.from == from && other.to == to && other.points == points
        override fun hashCode(): Int = f.hashCode()
    }
}

/** What a histogram bar measures. */
public enum class BinOutput {
    /** The number of values in the bin. */
    Count,

    /** Count divided by the total and the bin width, so the area is 1. */
    Density,

    /** Count divided by the total. */
    Probability,
}

/** One layer of a plot: data, a mark, channels, a stat and a position. */
public class LayerSpec internal constructor(
    /** The name of the layer. It is the key of the series, and the legend shows it when there is no other label. */
    public val name: String,
    internal val mark: MarkKind,
    internal val data: LayerData,
    internal val channels: Map<Aes, ChannelSpec>,
    internal val stat: StatSpec,
    internal val position: PositionSpec,
    internal val curve: Curve,
    internal val lineWidth: Float?,
    internal val dash: FloatArray?,
    internal val barRadius: Float,
    internal val showInLegend: Boolean,
    /** For a reference line or band: the value where it sits or starts. A number, a time or a date. */
    internal val ruleValue: Any?,
    /** For a raster: the grid and its norm. */
    internal val raster: RasterSpec? = null,
    /** For a stream: the ring, the channel, the window and the mode. */
    internal val stream: StreamSpec? = null,
    /** For a segment: true draws an arrowhead at the end. */
    internal val arrow: Boolean = false,
    /** For a pie: where the slices get their labels. */
    internal val pieLabels: PieLabels = PieLabels.None,
    /** For contour lines: true writes the level on each line. For shapes: true writes the label inside.
     *  For texts: true draws a line to the place. */
    internal val lineLabels: Boolean = false,
    /** For a candlestick: true draws OHLC ticks instead of bodies. */
    internal val ohlc: Boolean = false,
    /** For a segment: the curve of a link, or null for a straight line. */
    internal val link: LinkShape? = null,
    /** For an error bar: the half width of the caps in scene units. Zero draws no caps. */
    internal val capWidth: Float = 5f,
    /** True draws the layer against the second y scale, whose axis is on the right. */
    internal val secondaryY: Boolean = false,
    /** For a custom mark: the code that draws each row. */
    internal val custom: CustomMark<*>? = null,
    /** What the legend shows in place of the name. */
    internal val legendLabel: Label? = null,
    /** For an area: the share of its opacity that the fill keeps at the lower edge, or null for an even fill. */
    internal val fade: Float? = null,
    /** For a reference band: the value where it ends. */
    internal val ruleEnd: Any? = null,
    /** For shapes: the shape of each row. */
    internal val shapes: List<PlotShape>? = null,
    /** False keeps the categories, shapes and sizes of the layer out of the legend. [showInLegend] is about the entry of the layer itself. */
    internal val keysInLegend: Boolean = true,
    /** False when [name] comes from the mark, such as "line 2". A tooltip leaves such a name out. */
    internal val named: Boolean = true,
    /** True gives the layer the color of the layer before it. */
    internal val sharesColor: Boolean = false,
    /** For evenly spaced samples: the samples, and the colors of their density image. */
    internal val signal: SignalSpec? = null,
    /** For points: how the counts of a density image map to colors. */
    internal val densityNorm: ColorNorm = ColorNorm.Log,
) {
    override fun equals(other: Any?): Boolean = other is LayerSpec && other.name == name && other.mark == mark &&
        other.data == data && other.channels == channels && other.stat == stat && other.position == position &&
        other.curve == curve && other.lineWidth == lineWidth && (other.dash?.contentEquals(dash) ?: (dash == null)) &&
        other.barRadius == barRadius && other.showInLegend == showInLegend && other.ruleValue == ruleValue &&
        other.raster == raster && other.stream == stream && other.arrow == arrow &&
        other.pieLabels == pieLabels && other.lineLabels == lineLabels && other.ohlc == ohlc &&
        other.link == link && other.capWidth == capWidth && other.secondaryY == secondaryY && other.custom === custom &&
        other.legendLabel == legendLabel && other.fade == fade && other.ruleEnd == ruleEnd &&
        other.shapes == shapes && other.keysInLegend == keysInLegend && other.named == named && other.sharesColor == sharesColor &&
        other.signal == signal && other.densityNorm == densityNorm

    override fun hashCode(): Int = ((name.hashCode() * 31 + mark.hashCode()) * 31 + data.hashCode()) * 31 + channels.hashCode()
    override fun toString(): String = "LayerSpec($name, ${mark.name.lowercase()})"

    internal fun renamed(name: String): LayerSpec = LayerSpec(
        name, mark, data, channels, stat, position, curve, lineWidth, dash, barRadius, showInLegend, ruleValue, raster, stream,
        arrow, pieLabels, lineLabels, ohlc, link, capWidth, secondaryY, custom, legendLabel, fade, ruleEnd, shapes, keysInLegend, named,
        sharesColor, signal, densityNorm,
    )
}

/** The curve of a [link]. */
public enum class LinkShape {
    /** A curve that leaves and arrives flat, for trees and flows that run left to right. */
    Horizontal,

    /** A curve that leaves and arrives upright, for trees that run top to bottom. */
    Vertical,

    /** A half circle on the left side of the way from start to end, for arc diagrams. */
    Arc,
}

/** Where a pie labels its slices. */
public enum class PieLabels {
    /** No labels on the slices. The legend names them. */
    None,

    /** The percent of each slice inside it, where the text fits. The legend names the slices. */
    Inside,

    /** The name and percent of each slice outside the pie, joined to it by a leader line. There is no legend. */
    Outside,
}

/** The ticks that a user asks for: about [count] of them, or one at each of [values] with its label in [labels]. [minors] small ones sit between two. */
internal data class TickRule(val count: Int?, val values: List<Any>?, val labels: List<String>?, val minors: Int? = null)

/** Overrides for one position scale: the transform, the domain and the axis title. */
public class AxisSpec internal constructor(
    public val title: Label?,
    internal val transform: ScaleTransform?,
    internal val min: Double?,
    internal val max: Double?,
    internal val includeZero: Boolean?,
    internal val reversed: Boolean,
    internal val visible: Boolean,
    /** Category levels that come first, in this order, as when the panels of a figure share an axis. */
    internal val levels: List<String>? = null,
    /** True hides the tick labels and the title but keeps the ticks, as for an inner panel of a figure. */
    internal val labelsHidden: Boolean = false,
    /** The time zone that the user gave a time axis, or null. */
    internal val ownZone: TimeZone? = null,
    /** Writes the labels of a number axis. Null picks the format that fits the ticks. */
    internal val format: NumberFormat? = null,
    /** The ticks that the user asks for. Null leaves them to the scale. */
    internal val ticks: TickRule? = null,
    /** The hours that a time axis shows. Null shows all. */
    internal val calendar: TradingCalendar? = null,
    /** False draws no grid lines at the ticks of this axis. */
    internal val hasGrid: Boolean = true,
    /** The unit of the values. Null takes the one of the column, if it has one. */
    internal val unit: ValueUnit? = null,
    /** True sorts the categories that [levels] does not name, with their numbers in order. */
    internal val isNatural: Boolean = false,
    /** True writes large values with a small range as the distance from a number in the title. */
    internal val hasOffset: Boolean = false,
) {
    /** The time zone of a time axis. */
    internal val zone: TimeZone get() = ownZone ?: TimeZone.UTC

    override fun equals(other: Any?): Boolean = other is AxisSpec && other.title == title && other.transform == transform &&
        other.min == min && other.max == max && other.includeZero == includeZero && other.reversed == reversed && other.visible == visible &&
        other.levels == levels && other.labelsHidden == labelsHidden && other.ownZone == ownZone && other.isNatural == isNatural && other.format == format && other.ticks == ticks && other.calendar == calendar &&
        other.hasGrid == hasGrid && other.unit == unit && other.hasOffset == hasOffset

    override fun hashCode(): Int = (title?.hashCode() ?: 0) * 31 + (transform?.hashCode() ?: 0)

    private fun copy(
        title: Label? = this.title, transform: ScaleTransform? = this.transform, min: Double? = this.min, max: Double? = this.max,
        reversed: Boolean = this.reversed, visible: Boolean = this.visible, levels: List<String>? = this.levels, labelsHidden: Boolean = this.labelsHidden, zone: TimeZone? = this.ownZone,
    ): AxisSpec = AxisSpec(title, transform, min, max, includeZero, reversed, visible, levels, labelsHidden, zone, format, ticks, calendar, hasGrid, unit, isNatural, hasOffset)

    @PublishedApi
    internal fun reversed(): AxisSpec = copy(reversed = true)
    internal fun withTransform(t: ScaleTransform): AxisSpec = copy(transform = t)
    // The hours of a trading calendar belong to a market, so they never follow the host.
    internal fun inTimeZone(zone: TimeZone): AxisSpec = if (ownZone != null || calendar != null) this else copy(zone = zone)
    internal fun hidden(): AxisSpec = copy(visible = false)
    internal fun shared(min: Double?, max: Double?, levels: List<String>?): AxisSpec =
        copy(min = min ?: this.min, max = max ?: this.max, levels = levels ?: this.levels)
    internal fun withLabelsHidden(): AxisSpec = copy(title = null, labelsHidden = true)

    internal companion object {
        val Default = AxisSpec(null, null, null, null, null, reversed = false, visible = true)
    }
}

/** Where the legend goes. [Auto][LegendPosition.Auto] picks the side that the text ends on, or the bottom of a small plot. */
public enum class LegendPosition { Auto, Right, Left, Bottom, Top, Inside, None }

/** The coordinate system of a plot. */
internal sealed class CoordSpec {
    class Cartesian(val flip: Boolean, val equalAspect: Boolean) : CoordSpec() {
        override fun equals(other: Any?): Boolean = other is Cartesian && other.flip == flip && other.equalAspect == equalAspect
        override fun hashCode(): Int = flip.hashCode() * 31 + equalAspect.hashCode()
    }

    /** x maps to the angle and y to the radius, or the other way round when [thetaFromY], as in a pie. */
    class Polar(val startDegrees: Double, val clockwise: Boolean, val innerRadius: Double, val thetaFromY: Boolean) : CoordSpec() {
        override fun equals(other: Any?): Boolean = other is Polar && other.startDegrees == startDegrees &&
            other.clockwise == clockwise && other.innerRadius == innerRadius && other.thetaFromY == thetaFromY
        override fun hashCode(): Int = startDegrees.hashCode()
    }

    /** A system that a user wrote. */
    data class Custom(val system: io.github.yuroyami.kiteplot.coord.Coordinates) : CoordSpec()
}

/**
 * A plot as an immutable value. Build one with [plot] or [polarPlot] on any thread, then draw it with a
 * renderer or a composable.
 */
public class PlotSpec internal constructor(
    public val title: Label?,
    public val subtitle: Label?,
    public val caption: Label?,
    /** The theme, or null to follow the light or dark mode of the host. */
    public val theme: Theme?,
    public val layers: List<LayerSpec>,
    public val x: AxisSpec,
    public val y: AxisSpec,
    public val legend: LegendPosition,
    internal val coord: CoordSpec,
    internal val colormap: Colormap?,
    /** A text that describes the plot to screen readers. Null makes one from the data. */
    public val description: String?,
    /** Color levels that come first, in this order, so the panels of a figure color each level the same. */
    internal val colorLevels: List<String>? = null,
    /** The second y axis, for the layers of [CartesianScope.secondaryY]. Null when the plot has none. */
    public val y2: AxisSpec? = null,
    /** Code that draws behind or above the marks, from drawBehindPanel and drawAbovePanel. */
    internal val hooks: List<DrawHook> = emptyList(),
    /** In a figure: the series names of every panel, so a name gets one palette color in all of them. */
    internal val seriesNames: List<String>? = null,
    /** In a figure: the shape levels and the size range of every panel, so a marker means the same in all of them. */
    internal val markers: MarkerScales? = null,
    internal val colorRange: ColorRange? = null,
    /** How the labels write numbers and dates, or null to follow the host. */
    public val locale: PlotLocale? = null,
    internal val colorUnit: ValueUnit? = null,
    internal val sizeUnit: ValueUnit? = null,
    /** The colors that the user gave to categories, by the name of the level. */
    internal val fixedColors: Map<String, PlotColor> = emptyMap(),
    /** In a figure with one legend: the color scale of all panels, so a color means the same value in each of them. */
    internal val sharedColor: ColorScales.Continuous? = null,
) {
    internal fun copy(
        x: AxisSpec = this.x, y: AxisSpec = this.y, legend: LegendPosition = this.legend, colorLevels: List<String>? = this.colorLevels,
        title: Label? = this.title, subtitle: Label? = this.subtitle, theme: Theme? = this.theme, seriesNames: List<String>? = this.seriesNames,
        markers: MarkerScales? = this.markers, y2: AxisSpec? = this.y2, sharedColor: ColorScales.Continuous? = this.sharedColor,
    ): PlotSpec = PlotSpec(title, subtitle, caption, theme, layers, x, y, legend, coord, colormap, description, colorLevels, y2, hooks, seriesNames, markers, colorRange, locale, colorUnit, sizeUnit, fixedColors, sharedColor)

    /**
     * This spec with [zone] on each time axis that sets no zone of its own. A plot in Compose does this with the zone of the
     * device. An axis with a trading calendar keeps UTC until it sets a zone, because its hours are the ones of a market.
     */
    public fun inTimeZone(zone: TimeZone): PlotSpec = copy(x = x.inTimeZone(zone), y = y.inTimeZone(zone), y2 = y2?.inTimeZone(zone))

    /** The number of rows in all layers, before any stat. Each sample of a [signal] is a row. */
    public val rowCount: Int get() = layers.sumOf { (it.signal?.signal?.size ?: it.data.size).toLong() }.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()

    /** True when a layer is a [stream], so a host draws the plot again on each frame. */
    public val isLive: Boolean get() = layers.any { it.stream != null }

    /**
     * True when the plot has no rows to draw: it has no layers, or every data layer is empty. Function and rule
     * layers count as content.
     */
    public val isEmpty: Boolean
        get() = layers.all {
            it.mark != MarkKind.Function && it.ruleValue == null && it.stream == null && it.data.size == 0
        }

    override fun equals(other: Any?): Boolean = other is PlotSpec && other.title == title && other.subtitle == subtitle &&
        other.caption == caption && other.theme == theme && other.layers == layers && other.x == x && other.y == y &&
        other.legend == legend && other.coord == coord && other.colormap == colormap && other.description == description &&
        other.colorLevels == colorLevels && other.y2 == y2 && other.hooks == hooks && other.seriesNames == seriesNames && other.markers == markers &&
        other.colorRange == colorRange && other.locale == locale && other.colorUnit == colorUnit && other.sizeUnit == sizeUnit &&
        other.fixedColors == fixedColors && other.sharedColor === sharedColor

    override fun hashCode(): Int = ((title?.hashCode() ?: 0) * 31 + layers.hashCode()) * 31 + coord.hashCode()
    override fun toString(): String = "PlotSpec(${title ?: "untitled"}, ${layers.size} layers)"
}

/** The values at the ends and in the middle of the color scale. A null one follows the data. */
internal data class ColorRange(val min: Double?, val max: Double?, val center: Double?, val steps: ColorSteps? = null)

/** How a color scale with flat steps picks the values between its colors. */
internal sealed class ColorSteps {
    /** The number of colors that the user asks for. */
    abstract val count: Int

    data class Equal(override val count: Int) : ColorSteps()
    data class Quantiles(override val count: Int) : ColorSteps()
    data class Edges(val values: List<Double>) : ColorSteps() {
        override val count: Int get() = values.size - 1
    }
}

/** Thrown when a spec can not be built, for example when two layers need different kinds of x scale. */
public class PlotSpecException(message: String) : IllegalArgumentException(message)

/** Marks the DSL scopes of KitePlot, so an inner block can not call an outer scope by mistake. */
@DslMarker
public annotation class KitePlotDsl

/** One row of a [DataTable], for the lambda form of a table layer. */
public class TableRow internal constructor(private val table: DataTable, public val index: Int) {
    /** The value of [column] in this row, or null when it is missing. */
    public operator fun get(column: String): Any? = io.github.yuroyami.kiteplot.data.cellValue(table[column], index)
}


/**
 * A grid of values for [raster], stored by row. Row 0 is the lowest y and column 0 the lowest x, so the grid
 * shows the way its axes read. NaN is a missing value and shows the bad color of the colormap.
 */
public class ValueGrid(public val columns: Int, public val rows: Int, internal val values: FloatArray) {
    init {
        require(columns > 0 && rows > 0) { "a grid needs at least one column and one row, got $columns × $rows" }
        require(values.size == columns * rows) { "values must hold $columns × $rows numbers, got ${values.size}" }
    }

    /** The value at [column] and [row]. */
    public operator fun get(column: Int, row: Int): Float = values[row * columns + column]

    override fun equals(other: Any?): Boolean =
        other === this || (other is ValueGrid && other.columns == columns && other.rows == rows && other.values.contentEquals(values))

    override fun hashCode(): Int = columns * 31 + rows
    override fun toString(): String = "ValueGrid($columns × $rows)"

    public companion object {
        /** A grid with the value [f] (column, row) in each cell. */
        public inline fun of(columns: Int, rows: Int, f: (column: Int, row: Int) -> Number): ValueGrid {
            val v = FloatArray(columns * rows)
            for (r in 0 until rows) for (c in 0 until columns) v[r * columns + c] = f(c, r).toFloat()
            return ValueGrid(columns, rows, v)
        }
    }
}

/** How the values of a heatmap map to colors. */
public enum class ColorNorm {
    Linear,

    /** For positive values that span orders of magnitude. Zero and negative values show the bad color. */
    Log,

    /** Each color gets about the same number of cells. For counts with a long tail, such as densities. */
    EqualHistogram,
}

/**
 * A grid drawn as one image. A value [grid] goes through the color scale. An [image] holds ARGB pixels as they
 * are, row 0 at the lowest y, and then [grid] is null.
 */
internal class RasterSpec(
    val grid: ValueGrid?, val norm: ColorNorm, val smooth: Boolean,
    val image: IntArray? = null, val imageColumns: Int = 0, val imageRows: Int = 0,
) {
    val columns: Int get() = grid?.columns ?: imageColumns
    val rows: Int get() = grid?.rows ?: imageRows

    override fun equals(other: Any?): Boolean = other is RasterSpec && other.grid == grid && other.norm == norm && other.smooth == smooth &&
        other.image.contentEquals(image) && other.imageColumns == imageColumns
    override fun hashCode(): Int = (grid?.hashCode() ?: (imageColumns * 31 + imageRows)) * 31 + norm.hashCode()
}

/** The curve that [smooth] fits. */
public enum class SmoothMethod {
    /** A least squares line, with a confidence band. */
    Linear,

    /** A LOESS curve: local quadratic fits with tricube weights. It has a band up to 600 rows per group. */
    Loess,

    /** A least squares polynomial of the degree that [smooth] gets, with a confidence band. */
    Polynomial,
}

/** The center and the interval that [summary] draws for each category. */
public enum class SummaryInterval {
    /** The mean, with a 95% confidence interval from the t distribution with n - 1 degrees of freedom. */
    ConfidenceInterval,

    /** The mean, plus and minus one standard error. */
    StandardError,

    /** The mean, plus and minus one sample standard deviation. */
    StandardDeviation,

    /** The median, from the first to the third quartile. */
    Quartiles,
}

/** How a [stream] moves when new samples arrive. */
public enum class StreamMode {
    /** The newest sample stays at the right edge, and older ones move left. */
    Scroll,

    /**
     * The x axis stays still for one window. New samples draw from left to right over the old ones, with a
     * gap in front of the newest sample, as on a heart monitor.
     */
    Sweep,
}

/**
 * Holds a [stream] still on a level crossing, as an oscilloscope does. The window centers on the last time
 * the values cross [level] upward, or downward when [rising] is false. Two triggers are at least [holdoff]
 * apart, in the time unit of the ring. With no new crossing, the view stays where it is.
 */
public class StreamTrigger(public val level: Float, public val rising: Boolean = true, public val holdoff: Long = 0) {
    override fun equals(other: Any?): Boolean =
        other is StreamTrigger && other.level == level && other.rising == rising && other.holdoff == holdoff

    override fun hashCode(): Int = (level.hashCode() * 31 + rising.hashCode()) * 31 + holdoff.hashCode()
}

/** The samples of a layer. With [density], many samples in view draw as an image of how many share each spot. */
internal class SignalSpec(val signal: io.github.yuroyami.kiteplot.data.Signal, val density: ColorNorm?) {
    override fun equals(other: Any?): Boolean = other is SignalSpec && other.signal === signal && other.density == density
    override fun hashCode(): Int = signal.hashCode() * 31 + density.hashCode()
}

/** For a live grid: the edges of its rows, the ends of its colors, and how values map to them. */
internal data class StreamRasterSpec(val y0: Double, val y1: Double, val lo: Double, val hi: Double, val norm: ColorNorm, val smooth: Boolean)

// The ring compares by identity: the same ring with new samples is the same spec.
internal class StreamSpec(
    val ring: io.github.yuroyami.kiteplot.data.stream.TimeSeriesRing,
    val channel: Int,
    val window: Long,
    val mode: StreamMode,
    val trigger: StreamTrigger? = null,
    val raster: StreamRasterSpec? = null,
) {
    override fun equals(other: Any?): Boolean = other is StreamSpec && other.ring === ring && other.channel == channel &&
        other.window == window && other.mode == mode && other.trigger == trigger && other.raster == raster

    override fun hashCode(): Int = (ring.hashCode() * 31 + channel) * 31 + window.hashCode()
}
