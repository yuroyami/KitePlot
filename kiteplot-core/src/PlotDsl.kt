/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot

import io.github.yuroyami.kiteplot.color.Colormap
import io.github.yuroyami.kiteplot.color.PlotColor
import io.github.yuroyami.kiteplot.data.DataTable
import io.github.yuroyami.kiteplot.scale.ScaleTransform
import io.github.yuroyami.kiteplot.scene.MarkerShape
import io.github.yuroyami.kiteplot.theme.Theme

/**
 * Builds a plot in cartesian coordinates.
 *
 * ```kotlin
 * val spec = plot {
 *     title = "Steps per day"
 *     line(days, x = { it.date }, y = { it.steps })
 * }
 * ```
 *
 * The builder is not a composable, so a view model, a test or a server can build a spec.
 */
public fun plot(block: CartesianScope.() -> Unit): PlotSpec = CartesianScope().apply(block).build()

/**
 * Builds a plot in polar coordinates: x maps to the angle and y to the radius. Bars become wedges and lines
 * become spirals or radar shapes.
 */
public fun polarPlot(block: PolarScope.() -> Unit): PlotSpec = PolarScope().apply(block).build()

/** The settings that every plot has. */
@KitePlotDsl
public abstract class PlotScope internal constructor() {
    internal val hooks = ArrayList<DrawHook>()

    /** Draws behind the marks and above the grid, inside the plot area. What it draws shows on screen and in every export. */
    public fun drawBehindPanel(block: PanelDrawScope.() -> Unit) {
        hooks += DrawHook(above = false, block)
    }

    /** Draws above the marks, inside the plot area. What it draws shows on screen and in every export. */
    public fun drawAbovePanel(block: PanelDrawScope.() -> Unit) {
        hooks += DrawHook(above = true, block)
    }

    public var title: String? = null
    public var subtitle: String? = null
    public var caption: String? = null

    /** The theme, or null to follow the light or dark mode of the host. */
    public var theme: Theme? = null
    public var legend: LegendPosition = LegendPosition.Auto

    /** The colormap of continuous color scales, or null for the one of the theme. */
    public var colormap: Colormap? = null

    /** A text for screen readers. Null makes one from the data. */
    public var description: String? = null

    internal val layers = ArrayList<LayerSpec>()
    internal var xAxis = AxisSpec.Default
    internal var yAxis = AxisSpec.Default

    internal abstract fun coord(): CoordSpec

    @PublishedApi
    internal fun <T> addLayer(
        mark: MarkKind,
        data: List<T>?,
        table: DataTable?,
        x: ChannelSpec?,
        y: ChannelSpec?,
        style: LayerScope<T>.() -> Unit,
        stat: StatSpec = StatSpec.Identity,
        ruleValue: Double? = null,
        raster: RasterSpec? = null,
        stream: StreamSpec? = null,
        custom: CustomMark<*>? = null,
    ) {
        val scope = LayerScope<T>(table).apply(style)
        val channels = LinkedHashMap<Aes, ChannelSpec>()
        x?.let { channels[Aes.X] = it }
        y?.let { channels[Aes.Y] = it }
        channels.putAll(scope.channels)
        val layerData = when {
            table != null -> LayerData.Table(table)
            // A copy, so a list that changes later does not change this spec.
            data != null -> LayerData.Rows(data.toList())
            else -> LayerData.None
        }
        val name = scope.name ?: freeName(mark)
        val used = scope.customStat?.let { open ->
            if (stat != StatSpec.Identity) throw PlotSpecException("the layer '$name' already has a stat, so it cannot take '${open.name}' too.")
            if (custom != null) throw PlotSpecException("the custom mark '$name' draws its own rows, so it cannot take the stat '${open.name}'.")
            StatSpec.Custom(open)
        } ?: stat
        val clash = layers.indexOfFirst { it.name == name }
        if (clash >= 0) {
            // An automatic name gives way to a name that the user picked.
            if (!autoNames.remove(name)) throw PlotSpecException("two layers are named '$name'. Give each layer its own name.")
            layers[clash] = layers[clash].renamed(freeName(layers[clash].mark, taken = name))
        }
        if (scope.name == null) autoNames += name
        layers += LayerSpec(
            name, mark, layerData, channels, used, scope.position, scope.curve, scope.lineWidth, scope.dash,
            scope.cornerRadius, scope.showInLegend && (scope.name != null || Aes.Color in scope.channels) && mark != MarkKind.Raster &&
                mark != MarkKind.Tile,
            ruleValue, raster, stream, scope.arrow, scope.pieLabels, scope.lineLabels, scope.ohlc, scope.link, scope.capWidth,
            secondaryY = addingSecondaryY, custom = custom,
        )
    }

    // The names that layers got from their mark, such as "line 2".
    private val autoNames = HashSet<String>()

    private fun freeName(mark: MarkKind, taken: String? = null): String {
        var k = layers.size + 1
        while (true) {
            val name = "${mark.name.lowercase()} $k"
            if (name != taken && layers.none { it.name == name }) return name.also { if (taken != null) autoNames += it }
            k++
        }
    }

    // True while the block of secondaryY adds its layers.
    internal var addingSecondaryY = false
    internal var y2Axis: AxisSpec? = null

    // A recipe can change one thing of an axis, such as its direction. The change applies on top of the user's
    // own axis settings, so a later xAxis or yAxis call does not lose it.
    @PublishedApi
    internal var xAxisForRecipe: (AxisSpec) -> AxisSpec = { it }

    @PublishedApi
    internal var yAxisForRecipe: (AxisSpec) -> AxisSpec = { it }

    internal fun build(): PlotSpec = PlotSpec(
        title, subtitle, caption, theme, layers.toList(), xAxisForRecipe(xAxis), yAxisForRecipe(yAxis),
        legend, coord(), colormap, description, null, y2Axis?.let { y2 -> if (layers.any { it.secondaryY }) y2 else null },
        hooks.toList(),
    )
}

/** The scope of [plot]. Marks for cartesian coordinates are extension functions on it. */
public class CartesianScope internal constructor() : PlotScope() {
    private var flip = false
    private var equalAspect = false

    /** Sets the x axis. */
    public fun xAxis(block: AxisScope.() -> Unit) {
        xAxis = AxisScope().apply(block).build()
    }

    /** Sets the y axis. */
    public fun yAxis(block: AxisScope.() -> Unit) {
        yAxis = AxisScope().apply(block).build()
    }

    /**
     * Draws the layers of [block] against a second y scale, with its axis on the right, as `twinx` does in
     * matplotlib. [axis] sets that axis, for example its title. The x scale stays shared. A flipped or polar plot
     * draws no second axis.
     */
    public fun secondaryY(axis: AxisScope.() -> Unit = {}, block: CartesianScope.() -> Unit) {
        y2Axis = AxisScope().apply(axis).build()
        addingSecondaryY = true
        try { block() } finally { addingSecondaryY = false }
    }

    /** Swaps the axes: x runs up the side and y across, for horizontal bars. */
    public fun flip() {
        flip = true
    }

    /** One unit on x has the same length as one unit on y, for maps and circles. */
    public fun equalAspect() {
        equalAspect = true
    }

    override fun coord(): CoordSpec = CoordSpec.Cartesian(flip, equalAspect)
}

/** The scope of [polarPlot]. */
public class PolarScope internal constructor() : PlotScope() {
    /** The angle where x starts, in degrees clockwise from 12 o'clock. */
    public var startAngle: Double = 0.0
    public var clockwise: Boolean = true

    /** The empty center as a share of the radius, from 0 to 0.9. A donut uses about 0.5. */
    public var innerRadius: Double = 0.0

    internal var thetaFromY = false

    /** Sets the angle axis, which shows x. */
    public fun angleAxis(block: AxisScope.() -> Unit) {
        xAxis = AxisScope().apply(block).build()
    }

    /** Sets the radius axis, which shows y. */
    public fun radiusAxis(block: AxisScope.() -> Unit) {
        yAxis = AxisScope().apply(block).build()
    }

    override fun coord(): CoordSpec = CoordSpec.Polar(startAngle, clockwise, innerRadius.coerceIn(0.0, 0.9), thetaFromY)
}

/** The settings of one axis and its scale. */
@KitePlotDsl
public class AxisScope internal constructor() {
    public var title: String? = null

    /** Null decides by the mark: bars and areas include zero. */
    public var includeZero: Boolean? = null
    private var transform: ScaleTransform? = null
    private var min: Double? = null
    private var max: Double? = null
    private var reversed = false
    private var visible = true

    /** A log scale. Zero and negative values are dropped and reported. */
    public fun log(base: Double = 10.0) {
        transform = ScaleTransform.log(base)
    }

    public fun sqrt() {
        transform = ScaleTransform.Sqrt
    }

    /** Any transform, for example [ScaleTransform.symlog]. */
    public fun transform(transform: ScaleTransform) {
        this.transform = transform
    }

    /** Fixes the ends of the scale. A null end follows the data. */
    public fun limits(min: Double?, max: Double?) {
        this.min = min
        this.max = max
    }

    /** Runs the axis from high to low. */
    public fun reverse() {
        reversed = true
    }

    /** Hides the axis line, ticks and labels. The scale still works. */
    public fun hide() {
        visible = false
    }

    internal fun build(): AxisSpec = AxisSpec(title, transform, min, max, includeZero, reversed, visible)
}

/** The settings of one layer: its name, constant styles and the channels beyond x and y. */
@KitePlotDsl
public class LayerScope<T> @PublishedApi internal constructor(private val table: DataTable?) {
    /** The name of the layer. The legend shows a named layer. */
    public var name: String? = null

    /** False keeps the layer out of the legend. */
    public var showInLegend: Boolean = true

    internal var customStat: Stat? = null

    /** Runs [stat] on the rows of each group before the layer draws. A mark that has a stat of its own refuses it. */
    public fun stat(stat: Stat) {
        customStat = stat
    }

    internal val channels = LinkedHashMap<Aes, ChannelSpec>()
    internal var position: PositionSpec = PositionSpec.Identity
    internal var curve: Curve = Curve.Linear
    @PublishedApi
    internal var lineWidth: Float? = null
    internal var dash: FloatArray? = null
    internal var cornerRadius: Float = 0f

    /** One color for every row. */
    public fun color(color: PlotColor) {
        channels[Aes.Color] = ChannelSpec.Constant(color)
    }

    /** A color for each row, used as it is. There is no legend for it. */
    public fun color(read: (T) -> PlotColor) {
        @Suppress("UNCHECKED_CAST")
        channels[Aes.Color] = ChannelSpec.Literal(read as (Any?) -> Any?)
    }

    /**
     * A color for each row that goes through a scale, with a legend. Categories get palette colors that stay
     * with their key. Numbers go through the colormap.
     */
    public inline fun <reified K> colorBy(noinline read: (T) -> K) {
        setScaled(Aes.Color, read, scaleKindOf(K::class))
    }

    /** One point size or text size for every row. */
    public fun size(size: Float) {
        channels[Aes.Size] = ChannelSpec.Constant(size)
    }

    /** A size for each row that goes through a scale. */
    public inline fun <reified K : Number> sizeBy(noinline read: (T) -> K) {
        setScaled(Aes.Size, read, ScaleKind.Continuous)
    }

    /** The opacity of every row, from 0 to 1. */
    public fun alpha(alpha: Float) {
        channels[Aes.Alpha] = ChannelSpec.Constant(alpha.coerceIn(0f, 1f))
    }

    /** One marker shape for every point. */
    public fun shape(shape: MarkerShape) {
        channels[Aes.Shape] = ChannelSpec.Constant(shape)
    }

    /** A text for each row, for a text mark or a data label. */
    public fun label(read: (T) -> Any?) {
        @Suppress("UNCHECKED_CAST")
        channels[Aes.Label] = ChannelSpec.Literal(read as (Any?) -> Any?)
    }

    /** Splits the rows into groups, for example one line per group, with no legend. */
    public fun group(read: (T) -> Any?) {
        @Suppress("UNCHECKED_CAST")
        channels[Aes.Group] = ChannelSpec.Scaled(read as (Any?) -> Any?, null, ScaleKind.Category)
    }

    /** The lower edge of an area or a bar, per row. By default it is zero. */
    public inline fun <reified K> yMin(noinline read: (T) -> K) {
        setScaled(Aes.YMin, read, scaleKindOf(K::class))
    }

    @PublishedApi
    internal inline fun <reified K> open(noinline read: (T) -> K) {
        setScaled(Aes.Open, read, scaleKindOf(K::class))
    }

    @PublishedApi
    internal inline fun <reified K> xEnd(noinline read: (T) -> K) {
        setScaled(Aes.XEnd, read, scaleKindOf(K::class))
    }

    @PublishedApi
    internal inline fun <reified K> yEnd(noinline read: (T) -> K) {
        setScaled(Aes.YEnd, read, scaleKindOf(K::class))
    }

    @PublishedApi
    internal var arrow: Boolean = false

    @PublishedApi
    internal var pieLabels: PieLabels = PieLabels.None

    internal var lineLabels: Boolean = false

    @PublishedApi
    internal var ohlc: Boolean = false

    @PublishedApi
    internal var link: LinkShape? = null

    @PublishedApi
    internal var capWidth: Float = 5f

    /** The upper edge of an error bar, per row. */
    public inline fun <reified K> yMax(noinline read: (T) -> K) {
        setScaled(Aes.YMax, read, scaleKindOf(K::class))
    }

    public fun lineWidth(width: Float) {
        lineWidth = width
    }

    /** A dashed line: on and off lengths. An odd number of lengths repeats, so `dash(6f)` is 6 on and 6 off. */
    public fun dash(vararg lengths: Float) {
        require(lengths.isNotEmpty() && lengths.all { it >= 0f && it.isFinite() } && lengths.any { it > 0f }) {
            "a dash needs lengths of 0 or more, and at least one above 0, got ${lengths.toList()}"
        }
        dash = lengths
    }

    public fun curve(curve: Curve) {
        this.curve = curve
    }

    /** Rounds the corners of bars at their far end. */
    public fun cornerRadius(radius: Float) {
        cornerRadius = radius
    }

    /** Stacks groups on each other. [normalize] scales each stack to 1. */
    public fun stack(normalize: Boolean = false) {
        position = PositionSpec.Stack(normalize)
    }

    /** Puts groups side by side in each band. */
    public fun dodge(padding: Float = 0.1f) {
        position = PositionSpec.Dodge(padding)
    }

    /**
     * Spreads the points of each category sideways so that no two overlap, nearest to the center first. This
     * makes a beeswarm plot. [gap] is the space between points, in pixels.
     */
    public fun swarm(gap: Float = 1f) {
        require(gap >= 0f) { "gap must be zero or more, got $gap" }
        position = PositionSpec.Swarm(gap)
    }

    /** Moves each point by a small random amount, the same for the same [seed], to show overlap. */
    public fun jitter(width: Float = 0.4f, height: Float = 0f, seed: Int = 1) {
        position = PositionSpec.Jitter(width, height, seed)
    }

    @PublishedApi
    internal fun setScaled(aes: Aes, read: (T) -> Any?, kind: ScaleKind) {
        @Suppress("UNCHECKED_CAST")
        channels[aes] = ChannelSpec.Scaled(read as (Any?) -> Any?, null, kind)
    }

    internal fun setColumn(aes: Aes, column: String) {
        val table = table ?: throw PlotSpecException("column '$column' needs a layer with a table")
        if (column !in table) throw PlotSpecException("the table has no column '$column'. It has ${table.names}.")
        channels[aes] = ChannelSpec.Scaled(null, column, null)
    }
}

/** Colors the rows of a table layer by [column], through a scale, with a legend. */
public fun LayerScope<TableRow>.colorBy(column: String) {
    setColumn(Aes.Color, column)
}

/** Sizes the points of a table layer by [column]. */
public fun LayerScope<TableRow>.sizeBy(column: String) {
    setColumn(Aes.Size, column)
}

@PublishedApi
internal fun <T> rowChannel(read: (T) -> Any?, kind: ScaleKind): ChannelSpec {
    @Suppress("UNCHECKED_CAST")
    return ChannelSpec.Scaled(read as (Any?) -> Any?, null, kind)
}

internal fun columnChannel(table: DataTable, column: String): ChannelSpec {
    if (column !in table) throw PlotSpecException("the table has no column '$column'. It has ${table.names}.")
    return ChannelSpec.Scaled(null, column, null)
}
