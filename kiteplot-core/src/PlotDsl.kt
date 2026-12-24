/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot

import io.github.yuroyami.kiteplot.coord.Cartesian
import io.github.yuroyami.kiteplot.coord.Coordinates
import io.github.yuroyami.kiteplot.coord.Polar
import io.github.yuroyami.kiteplot.color.Colormap
import io.github.yuroyami.kiteplot.color.PlotColor
import io.github.yuroyami.kiteplot.data.DataTable
import io.github.yuroyami.kiteplot.data.DateColumn
import io.github.yuroyami.kiteplot.data.InstantColumn
import io.github.yuroyami.kiteplot.data.NumericColumn
import io.github.yuroyami.kiteplot.format.NumberFormat
import io.github.yuroyami.kiteplot.format.PlotLocale
import io.github.yuroyami.kiteplot.format.ValueUnit
import io.github.yuroyami.kiteplot.scale.ScaleTransform
import io.github.yuroyami.kiteplot.scale.TradingCalendar
import io.github.yuroyami.kiteplot.theme.Theme
import kotlinx.datetime.TimeZone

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

    /** The title: a string, or a [Label] with math. */
    public var title: CharSequence? = null
    public var subtitle: CharSequence? = null
    public var caption: CharSequence? = null

    /** The theme, or null to follow the light or dark mode of the host. */
    public var theme: Theme? = null

    /** How the labels write numbers and dates, or null to follow the host: the language of the device in an app, and English elsewhere. */
    public var locale: PlotLocale? = null
    public var legend: LegendPosition = LegendPosition.Auto

    /** The colormap of continuous color scales, or null for the one of the theme. */
    public var colormap: Colormap? = null

    private var colorRange: ColorRange? = null

    /**
     * Sets the values at the ends of the continuous color scale. A null end follows the data. A value outside takes the
     * color of the nearest end, or the under and over color of the colormap. [center] puts the middle of the colormap at a
     * value, such as 0 for a colormap with two sides. The ends then have the same distance from it, unless you set them.
     */
    public fun colorRange(min: Double? = null, max: Double? = null, center: Double? = null) {
        require(listOfNotNull(min, max, center).all { it.isFinite() }) { "a color range needs finite numbers, got $min, $max and $center" }
        require(min == null || max == null || min < max) { "the color range runs from $min to $max" }
        require(center == null || ((min == null || min < center) && (max == null || center < max))) { "the center $center is not between $min and $max" }
        colorRange = ColorRange(min, max, center)
    }

    private var colorSteps: ColorSteps? = null

    /**
     * Shows the continuous color scale in about [count] flat colors with round values between them, so a reader can tell the class of
     * each value. With both ends of [colorRange] set, or a center, there are exactly [count] steps of one size.
     */
    public fun colorSteps(count: Int) {
        require(count >= 1) { "a color scale needs one step or more, got $count" }
        colorSteps = ColorSteps.Equal(count)
    }

    /** Shows one flat color between each two of [edges], such as the limits of an air quality index. A value outside takes the color of the nearest end. */
    public fun colorSteps(edges: List<Double>) {
        require(edges.size >= 2 && edges.all { it.isFinite() } && edges.zipWithNext().all { (a, b) -> a < b }) { "the edges of color steps must be two or more rising numbers, got $edges" }
        colorSteps = ColorSteps.Edges(edges.toList())
    }

    /** Shows [count] flat colors that each hold about the same number of values. It fits data with a few very large values, as on a map of regions. */
    public fun colorQuantiles(count: Int) {
        require(count >= 1) { "a color scale needs one step or more, got $count" }
        colorSteps = ColorSteps.Quantiles(count)
    }

    private var fixedColors: Map<String, PlotColor> = emptyMap()

    /** Gives categories of `colorBy` a color of their own, such as a red for "Error". The others keep the color that the palette has for them. */
    public fun categoryColors(colors: Map<out Any, PlotColor>) {
        fixedColors = colors.entries.associate { levelKey(it.key) to it.value }
    }

    private var colorUnit: ValueUnit? = null
    private var sizeUnit: ValueUnit? = null

    /**
     * Names the unit of the values behind `colorBy`: the color bar and the tooltips then say `40 km`. With [prefix], they use the SI
     * multiple that fits, so data in m can show in km. Without this call, the unit of the column counts, from `DataTable.withUnit`.
     */
    public fun colorUnit(symbol: String, prefix: Boolean = false) {
        colorUnit = ValueUnit(symbol, prefix)
    }

    /** Names the unit of the values behind `sizeBy` in the legend, in the same way as [colorUnit]. */
    public fun sizeUnit(symbol: String, prefix: Boolean = false) {
        sizeUnit = ValueUnit(symbol, prefix)
    }

    /** A text for screen readers. Null makes one from the data. */
    public var description: String? = null

    internal val layers = ArrayList<LayerSpec>()
    // One scope for each axis, so a second axis block adds to the first.
    private val xScope = AxisScope()
    private val yScope = AxisScope()
    private val y2Scope = AxisScope()
    internal val xAxis: AxisSpec get() = xScope.build()
    internal val yAxis: AxisSpec get() = yScope.build()
    internal fun editX(block: AxisScope.() -> Unit) { xScope.block() }
    internal fun editY(block: AxisScope.() -> Unit) { yScope.block() }
    internal fun y2Axis(block: AxisScope.() -> Unit): AxisSpec = y2Scope.apply(block).build()

    internal abstract fun coord(): CoordSpec

    @PublishedApi
    internal fun <T> addLayer(
        mark: MarkKind,
        data: List<T>?,
        table: DataTable?,
        x: ChannelSpec?,
        y: ChannelSpec?,
        scope: LayerScope<T>,
        stat: StatSpec = StatSpec.Identity,
        ruleValue: Any? = null,
        raster: RasterSpec? = null,
        stream: StreamSpec? = null,
        custom: CustomMark<*>? = null,
        ruleEnd: Any? = null,
        shapes: List<PlotShape>? = null,
        signal: SignalSpec? = null,
    ) {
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
        val clash = layers.indexOfFirst { it.name == name }
        if (clash >= 0) {
            // An automatic name gives way to a name that the user picked.
            if (!autoNames.remove(name)) throw PlotSpecException("two layers are named '$name'. Give each layer its own name.")
            layers[clash] = layers[clash].renamed(freeName(layers[clash].mark, taken = name))
        }
        if (scope.name == null) autoNames += name
        layers += LayerSpec(
            name, mark, layerData, channels, scope.customStat?.let { StatSpec.Custom(it) } ?: stat, scope.position, scope.curve, scope.lineWidth, scope.dash,
            scope.cornerRadius, scope.showInLegend && (scope.name != null || scope.legendLabel != null) && mark != MarkKind.Raster && mark != MarkKind.StreamRaster &&
                mark != MarkKind.Tile,
            ruleValue, raster, stream, scope.arrow, scope.pieLabels, scope.lineLabels, scope.ohlc, scope.link, scope.capWidth,
            secondaryY = addingSecondaryY, custom = custom, legendLabel = scope.legendLabel?.let { labelOf(it) }, fade = scope.fade, ruleEnd = ruleEnd, shapes = shapes, keysInLegend = scope.showInLegend,
            named = scope.name != null, sharesColor = scope.sharesColor, signal = signal, densityNorm = scope.densityNorm,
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
        title?.let { labelOf(it) }, subtitle?.let { labelOf(it) }, caption?.let { labelOf(it) }, theme, layers.toList(), xAxisForRecipe(xAxis), yAxisForRecipe(yAxis),
        legend, coord(), colormap, description, null, y2Axis?.let { y2 -> if (layers.any { it.secondaryY }) y2 else null },
        hooks.toList(), colorRange = colorSteps?.let { (colorRange ?: ColorRange(null, null, null)).copy(steps = it) } ?: colorRange, locale = locale, colorUnit = colorUnit, sizeUnit = sizeUnit, fixedColors = fixedColors,
    )
}

/** The scope of [plot]. Marks for cartesian coordinates are extension functions on it. */
public class CartesianScope internal constructor() : PlotScope() {
    private var flip = false
    private var equalAspect = false
    private var system: Coordinates? = null

    /** Sets the x axis. */
    public fun xAxis(block: AxisScope.() -> Unit) {
        editX(block)
    }

    /** Sets the y axis. */
    public fun yAxis(block: AxisScope.() -> Unit) {
        editY(block)
    }

    /**
     * Draws the layers of [block] against a second y scale, with its axis on the right, as `twinx` does in
     * matplotlib. [axis] sets that axis, for example its title. The x scale stays shared. A flipped or polar plot
     * draws no second axis.
     */
    public fun secondaryY(axis: AxisScope.() -> Unit = {}, block: CartesianScope.() -> Unit) {
        y2Axis = y2Axis(axis)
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

    /**
     * Places the marks with a coordinate [system] of your own. The grid follows its curves, and the labels stand along the lines
     * where x and y are lowest. A box plot, a violin, a heatmap, a mesh and a stream need straight axes, so they do not draw in it.
     *
     * Keep one object for the system, or give it an `equals`: a plot with another system is another plot.
     */
    public fun coordinates(system: Coordinates) {
        this.system = system
    }

    override fun coord(): CoordSpec = when (val s = system) {
        null -> CoordSpec.Cartesian(flip, equalAspect)
        is Cartesian -> CoordSpec.Cartesian(s.flip != flip, equalAspect)
        is Polar -> CoordSpec.Polar(s.startDegrees, s.clockwise, s.innerRadius, s.thetaFromV)
        else -> CoordSpec.Custom(s)
    }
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
        editX(block)
    }

    /** Sets the radius axis, which shows y. */
    public fun radiusAxis(block: AxisScope.() -> Unit) {
        editY(block)
    }

    override fun coord(): CoordSpec = CoordSpec.Polar(startAngle, clockwise, innerRadius.coerceIn(0.0, 0.9), thetaFromY)
}

/** The settings of one axis and its scale. */
@KitePlotDsl
public class AxisScope internal constructor() {
    /** The title of the axis: a string, or a [Label] with math. */
    public var title: CharSequence? = null

    /** Null decides by the mark: bars and areas include zero. */
    public var includeZero: Boolean? = null
    private var transform: ScaleTransform? = null
    private var min: Double? = null
    private var max: Double? = null
    private var reversed = false
    private var visible = true
    private var hasGrid = true
    private var hasOffset = false
    private var zone: TimeZone? = null
    private var levels: List<String>? = null
    private var isNatural = false
    private var format: NumberFormat? = null
    private var unit: ValueUnit? = null
    private var ticks: TickRule? = null
    private var calendar: TradingCalendar? = null

    /**
     * Writes the numbers of this axis with [format], for example `NumberFormat.percent()` or
     * `NumberFormat.currency("EUR")`. Tooltips and screen readers use it too. Without it, the axis picks a format
     * that shows every tick exactly.
     */
    public fun format(format: NumberFormat) {
        this.format = format
    }

    /**
     * The unit of the values, such as `"km/h"`. The title names it, as in "Speed (km/h)", and so do tooltips and screen readers.
     *
     * With [prefix], large and small values show in the SI multiple that fits: an axis in `"m"` that ends at 40,000 counts
     * from 0 to 40 and its title says "km". A `format` then gets the smaller number. It has an effect only on a number axis.
     */
    public fun unit(symbol: String, prefix: Boolean = false) {
        unit = ValueUnit(symbol, prefix)
    }

    /**
     * The time zone of a time axis: an `Instant` shows at its local time in [zone], and ticks sit on local hours
     * and days. A `LocalDate` or a `LocalDateTime` keeps its own wall-clock time in every zone. The
     * default is the zone of the device for a plot in Compose, and UTC for a file.
     */
    public fun timeZone(zone: TimeZone) {
        this.zone = zone
    }

    /**
     * Shows only the hours when a market is open, so a price chart has no gaps at nights, weekends and holidays. A time
     * outside a session goes to the start of the next one, or to the end of a session that has just closed. The hours of
     * [calendar] are in the zone of [timeZone]. It has an effect only on a time axis.
     */
    public fun calendar(calendar: TradingCalendar) {
        this.calendar = calendar
    }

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

    /**
     * Shortens the labels of large values with a small range, such as 1000.001 to 1000.005: the title says "+1,000" once, and the
     * labels count from there. It has an effect only when the range is below a 10,000th of the values. Tooltips show the full number. A
     * [unit] keeps its name, and its prefix has no effect.
     */
    public fun offset() {
        hasOffset = true
    }

    /** Asks for about [count] ticks. The axis still picks round values, and it shows fewer when the labels have no room. */
    public fun tickCount(count: Int) {
        require(count >= 2) { "an axis needs 2 ticks or more, got $count" }
        ticks = TickRule(count, null, null)
    }

    /**
     * Puts a tick at each of [values]: numbers, times, dates, or categories, as the axis has. [labels] gives the text
     * of each one. A value outside the axis has no tick, and a crowded axis leaves out some of them.
     */
    public fun ticks(values: List<Any>, labels: List<String>? = null) {
        require(labels == null || labels.size == values.size) { "ticks need one label for each value, got ${values.size} values and ${labels?.size} labels" }
        ticks = TickRule(null, values.toList(), labels?.toList())
    }

    private var minors: Int? = null

    /**
     * Puts [count] small ticks without a label between each two ticks, or none for 0. By default only a log axis and other uneven
     * axes have small ticks. A category axis never has them.
     */
    public fun minorTicks(count: Int) {
        require(count in 0..20) { "an axis takes 0 to 20 minor ticks between two ticks, got $count" }
        minors = count
    }

    /**
     * Puts the categories in the order of [levels]. Others come after them. A level that no row has still gets a place. Without
     * this, enums keep the order of their declaration, numbers are sorted, and texts keep the order of their first rows.
     */
    public fun order(levels: List<Any>) {
        this.levels = levels.map { levelKey(it) }.distinct()
    }

    /** Sorts text categories with the numbers in them in order, so "item 9" comes before "item 10". */
    public fun naturalOrder() {
        isNatural = true
    }

    /** Runs the axis from high to low. */
    public fun reverse() {
        reversed = true
    }

    /** Hides the axis line, ticks and labels. The scale still works. */
    public fun hide() {
        visible = false
    }

    /** Draws no grid lines at the ticks of this axis. */
    public fun hideGrid() {
        hasGrid = false
    }

    internal fun build(): AxisSpec = AxisSpec(title?.let { labelOf(it) }, transform, min, max, includeZero, reversed, visible, levels = levels, ownZone = zone, format = format, ticks = minors?.let { (ticks ?: TickRule(null, null, null)).copy(minors = it) } ?: ticks, calendar = calendar, hasGrid = hasGrid, unit = unit, isNatural = isNatural, hasOffset = hasOffset)
}

@PublishedApi
internal fun <T> rowChannel(read: (T) -> Any?, kind: ScaleKind): ChannelSpec {
    @Suppress("UNCHECKED_CAST")
    return ChannelSpec.Scaled(read as (Any?) -> Any?, null, kind)
}

/**
 * The channel that reads [column]. With a null [kind] the type of the column picks the scale. A mark that needs
 * categories takes any column. A mark that needs numbers takes only a number column.
 */
internal fun columnChannel(table: DataTable, column: String, kind: ScaleKind? = null): ChannelSpec {
    if (column !in table) throw PlotSpecException("the table has no column '$column'. It has ${table.names}.")
    if (kind == ScaleKind.Continuous && table[column] !is NumericColumn) {
        throw PlotSpecException("the column '$column' must hold numbers for this mark.")
    }
    if (kind == ScaleKind.Time && table[column] !is InstantColumn && table[column] !is DateColumn) {
        throw PlotSpecException("the column '$column' must hold times or dates for this mark.")
    }
    return ChannelSpec.Scaled(null, column, kind)
}
