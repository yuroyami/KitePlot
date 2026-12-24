/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot

import io.github.yuroyami.kiteplot.color.PlotColor
import io.github.yuroyami.kiteplot.data.DataTable
import io.github.yuroyami.kiteplot.scene.MarkerShape
import io.github.yuroyami.kiteplot.stat.BinRule

// Each family of marks has its own scope, so a setting that a mark cannot use does not compile.

/** The settings that every layer has. A mark whose colors come from its values, such as a heatmap, has only these. */
@KitePlotDsl
public open class LayerScope<T> @PublishedApi internal constructor(private val table: DataTable? = null) {
    /** The name of the layer, which is the key of its series. The legend shows a named layer. */
    public var name: String? = null

    /** What the legend shows in place of [name]: a string, or a [Label] with math. */
    public var legendLabel: CharSequence? = null

    /** False keeps the layer out of the legend, with its categories, shapes and sizes. A color bar still shows. */
    public var showInLegend: Boolean = true

    internal val channels = LinkedHashMap<Aes, ChannelSpec>()
    internal var customStat: Stat? = null
    internal var position: PositionSpec = PositionSpec.Identity
    internal var curve: Curve = Curve.Linear
    internal var dash: FloatArray? = null
    internal var cornerRadius: Float = 0f
    internal var lineLabels: Boolean = false
    internal var fade: Float? = null

    internal var sharesColor: Boolean = false
    internal var densityNorm: ColorNorm = ColorNorm.Log

    @PublishedApi
    internal var lineWidth: Float? = null

    @PublishedApi
    internal var arrow: Boolean = false

    @PublishedApi
    internal var pieLabels: PieLabels = PieLabels.None

    @PublishedApi
    internal var ohlc: Boolean = false

    @PublishedApi
    internal var link: LinkShape? = null

    @PublishedApi
    internal var capWidth: Float = 5f

    /** The opacity of every row, from 0 to 1. */
    public fun alpha(alpha: Float) {
        channels[Aes.Alpha] = ChannelSpec.Constant(alpha.coerceIn(0f, 1f))
    }

    /** The opacity of each row, from 0 to 1. A line or an area takes the one of its first row. An image has only [alpha] for all of it. */
    public fun alpha(read: (T) -> Float) {
        setLiteral(Aes.Alpha, read)
    }

    /**
     * An id for each row, such as a database id. A selection, a tooltip and an animation then follow the row when
     * its position in the data changes. Without it the id is the row number. A mark that computes its rows, such as
     * a histogram, ignores it.
     */
    public fun key(read: (T) -> Any) {
        setLiteral(Aes.Key, read)
    }

    /**
     * The text of each row for tooltips and screen readers. Without it the text lists the values of the row. A mark that
     * computes its rows, such as a histogram, ignores it.
     */
    public fun describe(text: (T) -> String) {
        setLiteral(Aes.Text, text)
    }

    @PublishedApi
    internal fun setScaled(aes: Aes, read: (T) -> Any?, kind: ScaleKind) {
        channels[aes] = rowChannel(read, kind)
    }

    @PublishedApi
    internal fun setLiteral(aes: Aes, read: (T) -> Any?) {
        @Suppress("UNCHECKED_CAST")
        channels[aes] = ChannelSpec.Literal(read as (Any?) -> Any?)
    }

    internal fun setColumn(aes: Aes, column: String, kind: ScaleKind? = null) {
        channels[aes] = columnChannel(table ?: throw PlotSpecException("column '$column' needs a layer with a table"), column, kind)
    }
}

/** The settings of a layer with a color per series: one color, a color per row, or a color scale. */
public open class SeriesScope<T> @PublishedApi internal constructor(table: DataTable? = null) : LayerScope<T>(table) {
    /** One color for every row. */
    public fun color(color: PlotColor) {
        channels[Aes.Color] = ChannelSpec.Constant(color)
    }

    /** A color for each row, used as it is. There is no legend for it. */
    public fun color(read: (T) -> PlotColor) {
        setLiteral(Aes.Color, read)
    }

    /**
     * The color of the layer before this one, for two layers that belong together: a band and its line, or points and their fit.
     * With categories, a group takes the color that it has in that layer. The opacity stays the one of this layer, and a color
     * that this layer sets wins.
     */
    public fun sharesColor() {
        sharesColor = true
    }

    /**
     * A color for each row that goes through a scale, with a legend. Categories get palette colors that stay
     * with their key. Numbers go through the colormap.
     */
    public inline fun <reified K> colorBy(noinline read: (T) -> K) {
        setScaled(Aes.Color, read, scaleKindOf(K::class))
    }

    /** Splits the rows into groups, for example one line per group, with no legend. */
    public fun group(read: (T) -> Any?) {
        setScaled(Aes.Group, read, ScaleKind.Category)
    }
}

/** The settings of points. */
public class PointScope<T> @PublishedApi internal constructor(table: DataTable? = null) : SeriesScope<T>(table) {
    /** One size for every point. */
    public fun size(size: Float) {
        channels[Aes.Size] = ChannelSpec.Constant(size)
    }

    /**
     * A size for each row that goes through a scale, with a legend. The area of a point grows with its value, and all
     * layers of the plot share the scale.
     */
    public inline fun <reified K : Number> sizeBy(noinline read: (T) -> K) {
        setScaled(Aes.Size, read, ScaleKind.Continuous)
    }

    /**
     * How the colors of the density image grow with the count of points. A plot draws that image in place of the points
     * when it shows very many of them. [ColorNorm.Log] is the default.
     */
    public fun density(norm: ColorNorm) {
        densityNorm = norm
    }

    /** One marker shape for every point. */
    public fun shape(shape: MarkerShape) {
        channels[Aes.Shape] = ChannelSpec.Constant(shape)
    }

    /**
     * A marker shape for each category, from the shapes of the theme, with a legend. With `colorBy` on the same
     * categories, one legend shows both. Readers tell about six shapes apart, so keep the categories few.
     */
    public fun shapeBy(read: (T) -> Any?) {
        setScaled(Aes.Shape, read, ScaleKind.Category)
    }

    /**
     * Spreads the points of each category sideways so that no two overlap, nearest to the center first. This
     * makes a beeswarm plot. [gap] is the space between points, in pixels.
     */
    public fun swarm(gap: Float = 1f) {
        require(gap >= 0f) { "gap must be zero or more, got $gap" }
        position = PositionSpec.Swarm(gap)
    }

    /** Puts the points of each group side by side at each x, as dodged bars do. [padding] is the free share of each place. */
    public fun dodge(padding: Float = 0.1f) {
        position = PositionSpec.Dodge(checkedPadding(padding))
    }

    /** Moves each point by a small random amount, the same for the same [seed], to show overlap. */
    public fun jitter(width: Float = 0.4f, height: Float = 0f, seed: Int = 1) {
        position = PositionSpec.Jitter(width, height, seed)
    }

    /** Runs [stat] on the rows of each group before the layer draws. */
    public fun stat(stat: Stat) {
        customStat = stat
    }
}

/** The settings of text marks. */
public class TextScope<T> @PublishedApi internal constructor(table: DataTable? = null) : SeriesScope<T>(table) {
    /** The text of each row: a string, a [Label] with math, or any value. */
    public fun label(read: (T) -> Any?) {
        setLiteral(Aes.Label, read)
    }

    /**
     * Moves each text away from its place on the screen, in the unit of a text size: [right] to the right and [up] upward. A
     * negative number goes the other way.
     */
    public fun nudge(right: Float = 0f, up: Float = 0f) {
        require(right.isFinite() && up.isFinite()) { "a nudge needs finite numbers, got $right and $up" }
        position = PositionSpec.Nudge(right, up)
    }

    /** Draws a thin line from each text to its place, when [nudge] moves the text far enough away. */
    public fun leader() {
        lineLabels = true
    }

    /** One text size for every row. */
    public fun size(size: Float) {
        channels[Aes.Size] = ChannelSpec.Constant(size)
    }
}

/** The settings of marks that draw an outline or a plain line, such as boxes, error bars and polygons. */
public open class StrokeScope<T> @PublishedApi internal constructor(table: DataTable? = null) : SeriesScope<T>(table) {
    public fun lineWidth(width: Float) {
        require(width >= 0f && width.isFinite()) { "a line width must be zero or more, got $width" }
        lineWidth = width
    }
}

/** The settings of filled shapes. The line width is the width of the border, and 0 draws none. */
public class ShapeScope<T> @PublishedApi internal constructor(table: DataTable? = null) : StrokeScope<T>(table) {
    /** The name of each row, for tooltips and screen readers. See also [showLabels]. */
    public fun label(read: (T) -> Any?) {
        setLiteral(Aes.Label, read)
    }

    /** Writes the [label] of each row inside its shape, in black or white. A label that does not fit is left out. */
    public fun showLabels() {
        lineLabels = true
    }
}

/** The settings of marks that take a place in a band, such as boxes, violins and error bars. */
public class BandScope<T> @PublishedApi internal constructor(table: DataTable? = null) : StrokeScope<T>(table) {
    /**
     * Puts the groups of `colorBy` or `group` side by side at each x. [padding] is the free share of each place.
     * Boxes, violins and summaries do this by default when one x holds more than one group.
     */
    public fun dodge(padding: Float = 0.1f) {
        position = PositionSpec.Dodge(checkedPadding(padding))
    }
}

internal fun checkedPadding(padding: Float): Float {
    require(padding >= 0f && padding < 1f) { "the padding must be from 0 to below 1, got $padding" }
    return padding
}

/** The settings of straight lines, such as reference lines, segments and contours. */
public open class SegmentScope<T> @PublishedApi internal constructor(table: DataTable? = null) : StrokeScope<T>(table) {
    /** A dashed line: on and off lengths. An odd number of lengths repeats, so `dash(6f)` is 6 on and 6 off. */
    public fun dash(vararg lengths: Float) {
        require(lengths.isNotEmpty() && lengths.all { it >= 0f && it.isFinite() } && lengths.any { it > 0f }) {
            "a dash needs lengths of 0 or more, and at least one above 0, got ${lengths.toList()}"
        }
        dash = lengths
    }
}

/** The settings of marks that draw one line for each row: segments, links and arrows. */
public class LinkScope<T> @PublishedApi internal constructor(table: DataTable? = null) : SegmentScope<T>(table) {
    /** A dash for each category, with a legend. It works as `dashBy` of a line does. */
    public fun dashBy(read: (T) -> Any?) {
        setScaled(Aes.Shape, read, ScaleKind.Category)
    }
}

/** The settings of a line through computed points, such as a density or a fit. */
public open class CurveScope<T> @PublishedApi internal constructor(table: DataTable? = null) : SegmentScope<T>(table) {
    /** How the line goes from one point to the next. */
    public fun curve(curve: Curve) {
        this.curve = curve
    }

    /**
     * A line for each category, each with a dash of its own and a legend. With `colorBy` on the same categories, one legend shows
     * both, so the lines stay apart in print and for readers who see few colors. There are six dashes, and more categories repeat them.
     */
    public fun dashBy(read: (T) -> Any?) {
        setScaled(Aes.Shape, read, ScaleKind.Category)
    }
}

/** The settings of a line through rows. */
public class LineScope<T> @PublishedApi internal constructor(table: DataTable? = null) : CurveScope<T>(table) {
    /** Runs [stat] on the rows of each group before the layer draws. */
    public fun stat(stat: Stat) {
        customStat = stat
    }
}

/** The settings of areas. */
public class AreaScope<T> @PublishedApi internal constructor(table: DataTable? = null) : StrokeScope<T>(table) {
    /** How the edges go from one point to the next. */
    public fun curve(curve: Curve) {
        this.curve = curve
    }

    /**
     * Fades the fill from the line to the lower edge, where it has [to] times its opacity. The fade follows the
     * highest and the lowest point of the area. An area in a polar plot stays even.
     */
    public fun fade(to: Float = 0f) {
        require(to in 0f..1f) { "a fade needs a share from 0 to 1, got $to" }
        fade = to
    }

    /** The lower edge, per row. By default it is zero. */
    public inline fun <reified K> yMin(noinline read: (T) -> K) {
        setScaled(Aes.YMin, read, scaleKindOf(K::class))
    }

    /**
     * Stacks groups on each other. [normalize] scales each stack to 1. [centered] puts the middle of each stack at zero, as in a
     * stream graph. The numbers on the axis then say nothing about a single group, so hide the axis.
     */
    public fun stack(normalize: Boolean = false, centered: Boolean = false) {
        position = PositionSpec.Stack(normalize, centered)
    }

    /** Runs [stat] on the rows of each group before the layer draws. */
    public fun stat(stat: Stat) {
        customStat = stat
    }
}

/** The settings of bars whose height or ends the mark sets, such as a histogram. */
public open class BinScope<T> @PublishedApi internal constructor(table: DataTable? = null) : SeriesScope<T>(table) {
    /** Rounds the corners of bars at their far end. */
    public fun cornerRadius(radius: Float) {
        cornerRadius = radius
    }

    /**
     * Stacks groups on each other. [normalize] scales each stack to 1. [centered] puts the middle of each stack at zero, as in a
     * stream graph. The numbers on the axis then say nothing about a single group, so hide the axis.
     */
    public fun stack(normalize: Boolean = false, centered: Boolean = false) {
        position = PositionSpec.Stack(normalize, centered)
    }

    /** Puts groups side by side in each band. */
    public fun dodge(padding: Float = 0.1f) {
        position = PositionSpec.Dodge(checkedPadding(padding))
    }
}

/** The settings of a histogram. Without a rule, a width or edges, the `bins` of the mark sets the number of bins. */
public class HistogramScope<T> @PublishedApi internal constructor(table: DataTable? = null) : BinScope<T>(table) {
    private var cut: BinCut? = null
    private var isCumulative = false

    /** Picks the number of bins by [rule]. */
    public fun rule(rule: BinRule) {
        cut = BinCut.Rule(rule)
    }

    /** Makes every bin [width] wide. The edges are multiples of [width], so they sit on round values. */
    public fun binWidth(width: Double) {
        require(width > 0.0 && width.isFinite()) { "a bin width must be positive, got $width" }
        cut = BinCut.Width(width)
    }

    /**
     * Sets the edges of the bins, in rising order. The bins can have different widths. Use `BinOutput.Density`
     * then, so the area of a bar shows its share. A value outside the edges is not counted.
     */
    public fun edges(edges: List<Double>) {
        require(edges.size >= 2 && edges.all { it.isFinite() } && edges.zipWithNext().all { (a, b) -> a < b }) { "bins need 2 or more edges in rising order, got $edges" }
        cut = BinCut.Edges(edges.toList())
    }

    /** Adds each bin to the ones before it, so the last bar holds the total. */
    public fun cumulative() {
        isCumulative = true
    }

    @PublishedApi
    internal fun stat(bins: Int?, output: BinOutput): StatSpec {
        require(bins == null || bins >= 1) { "a histogram needs 1 bin or more, got $bins" }
        if (bins != null && cut != null) throw PlotSpecException("the histogram has bins = $bins and also a rule, a width or edges. Keep one of them.")
        return StatSpec.Bin(cut ?: bins?.let { BinCut.Count(it) } ?: BinCut.Auto, output, isCumulative)
    }
}

/** The settings of bars. */
public class BarScope<T> @PublishedApi internal constructor(table: DataTable? = null) : BinScope<T>(table) {
    /** The lower edge, per row. By default it is zero. */
    public inline fun <reified K> yMin(noinline read: (T) -> K) {
        setScaled(Aes.YMin, read, scaleKindOf(K::class))
    }

    /** Runs [stat] on the rows of each group before the layer draws. */
    public fun stat(stat: Stat) {
        customStat = stat
    }
}

/** Colors the rows of a table layer by [column], through a scale, with a legend. */
public fun SeriesScope<TableRow>.colorBy(column: String) {
    setColumn(Aes.Color, column)
}

/** Splits the rows of a table layer into groups by [column], with no legend. */
public fun SeriesScope<TableRow>.group(column: String) {
    setColumn(Aes.Group, column, ScaleKind.Category)
}

/** Sizes the points of a table layer by [column]. */
public fun PointScope<TableRow>.sizeBy(column: String) {
    setColumn(Aes.Size, column, ScaleKind.Continuous)
}

/** Gives the points of a table layer a marker shape for each category of [column]. */
public fun PointScope<TableRow>.shapeBy(column: String) {
    setColumn(Aes.Shape, column, ScaleKind.Category)
}

/** Gives the lines of a table layer a dash for each category of [column]. */
public fun CurveScope<TableRow>.dashBy(column: String) {
    setColumn(Aes.Shape, column, ScaleKind.Category)
}

/** Gives the segments, links or arrows of a table layer a dash for each category of [column]. */
public fun LinkScope<TableRow>.dashBy(column: String) {
    setColumn(Aes.Shape, column, ScaleKind.Category)
}

/** Reads the text of each row of a table layer from [column]. */
public fun TextScope<TableRow>.label(column: String) {
    setColumn(Aes.Label, column)
}

/** Reads the lower edge of a table layer from [column]. */
public fun AreaScope<TableRow>.yMin(column: String) {
    setColumn(Aes.YMin, column)
}

/** Reads the lower edge of a table layer from [column]. */
public fun BarScope<TableRow>.yMin(column: String) {
    setColumn(Aes.YMin, column)
}
