/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot

import io.github.yuroyami.kiteplot.color.PlotColor
import io.github.yuroyami.kiteplot.coord.Coordinates
import io.github.yuroyami.kiteplot.pipeline.BuiltPlot
import io.github.yuroyami.kiteplot.pipeline.PositionScale
import io.github.yuroyami.kiteplot.scene.Fill
import io.github.yuroyami.kiteplot.scene.LineCap
import io.github.yuroyami.kiteplot.scene.LineJoin
import io.github.yuroyami.kiteplot.scene.PathItem
import io.github.yuroyami.kiteplot.scene.PolylineBatch
import io.github.yuroyami.kiteplot.scene.SceneItem
import io.github.yuroyami.kiteplot.scene.ScenePath
import io.github.yuroyami.kiteplot.scene.SceneRect
import io.github.yuroyami.kiteplot.scene.Stroke
import io.github.yuroyami.kiteplot.scene.TextAnchor
import io.github.yuroyami.kiteplot.scene.TextStyle
import io.github.yuroyami.kiteplot.text.TextShaper
import io.github.yuroyami.kiteplot.text.place
import io.github.yuroyami.kiteplot.theme.Theme
import kotlin.time.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant

/** A point on the scene, in scene units from the top left. */
public class ScenePoint(public val x: Float, public val y: Float) {
    override fun toString(): String = "ScenePoint($x, $y)"
}

/**
 * Draws on a plot panel. What it draws becomes scene items, so it shows on screen and in every export.
 *
 * [at] maps data values to the scene through the scales of the plot, in any coordinate system.
 */
@KitePlotDsl
public class PanelDrawScope internal constructor(
    private val plot: BuiltPlot,
    private val coords: Coordinates,
    /** The plot area, in scene units. */
    public val panel: SceneRect,
    public val theme: Theme,
    private val shaper: TextShaper,
    internal val out: MutableList<SceneItem>,
) {
    private val buf = FloatArray(2)

    /** The color of the current row in a custom mark: its series color or its color level. Elsewhere the first series color. */
    public var color: PlotColor = theme.palette[0]
        internal set

    /**
     * The scene point of a data position, or null when a scale cannot place a value. A value is a number, an
     * `Instant`, a `LocalDate`, a `LocalDateTime` or a category, as the scale of that axis takes.
     */
    public fun at(x: Any?, y: Any?): ScenePoint? {
        val u = plot.x.positionOfAny(x) ?: return null
        val v = plot.y.positionOfAny(y) ?: return null
        coords.forward(u, v, panel, buf, 0)
        return ScenePoint(buf[0], buf[1])
    }

    public fun line(x0: Float, y0: Float, x1: Float, y1: Float, color: PlotColor = this.color, width: Float = theme.lineWidth, dash: FloatArray? = null) {
        out += PolylineBatch(floatArrayOf(x0, y0, x1, y1), intArrayOf(0), Stroke(color, width, LineCap.Round, LineJoin.Round, dash))
    }

    /** A line through [points], given as x, y pairs. */
    public fun polyline(points: FloatArray, color: PlotColor = this.color, width: Float = theme.lineWidth) {
        if (points.size >= 4) out += PolylineBatch(points, intArrayOf(0), Stroke(color, width, LineCap.Round, LineJoin.Round))
    }

    public fun rect(rect: SceneRect, fill: PlotColor? = this.color, stroke: Stroke? = null) {
        out += PathItem(ScenePath.Builder().rect(rect).build(), fill?.let { Fill.Solid(it) }, stroke)
    }

    public fun circle(cx: Float, cy: Float, radius: Float, fill: PlotColor? = this.color, stroke: Stroke? = null) {
        out += PathItem(ScenePath.Builder().circle(cx, cy, radius).build(), fill?.let { Fill.Solid(it) }, stroke)
    }

    public fun path(path: ScenePath, fill: PlotColor? = null, stroke: Stroke? = Stroke(color, theme.lineWidth)) {
        out += PathItem(path, fill?.let { Fill.Solid(it) }, stroke)
    }

    /**
     * Writes [text], a plain string or a [Label] with math, so that its point [anchor] sits at ([x], [y]). The text
     * turns by [rotation] degrees around that point.
     */
    public fun text(
        text: CharSequence, x: Float, y: Float, style: TextStyle = theme.typography.dataLabel, anchor: TextAnchor = TextAnchor.Center,
        rotation: Float = 0f,
    ) {
        out += shaper.place(markupOf(text), x, y, style, anchor, rotation)
    }

    /** The width that a [text] takes in [style], to keep a label inside of the [panel]. */
    public fun textWidth(text: CharSequence, style: TextStyle = theme.typography.dataLabel): Float = shaper.measure(markupOf(text), style).width

    /** Adds any scene item as it is. */
    public fun add(item: SceneItem) {
        out += item
    }
}

/** Code that draws behind or above the marks of a plot. */
internal class DrawHook(val above: Boolean, val block: PanelDrawScope.() -> Unit)

/**
 * A mark that draws each row with code of its own, made with [markOf]. The pipeline places each row with the x
 * and y channels, trains the scales from them, and gives the mark its color, its legend entry, its hit test and
 * its screen reader text.
 */
public class CustomMark<T> internal constructor(
    internal val name: String,
    internal val draw: (PanelDrawScope.(row: T, x: Float, y: Float) -> Unit)?,
    internal val legendKey: (PanelDrawScope.(box: SceneRect) -> Unit)?,
    internal val describe: ((T) -> String)?,
    internal val hitRadius: Float?,
    internal val drawAll: (BatchDrawScope.() -> Unit)? = null,
    internal val includesZero: Boolean = false,
) {
    @Suppress("UNCHECKED_CAST")
    internal fun drawAny(scope: PanelDrawScope, row: Any?, x: Float, y: Float) = draw?.invoke(scope, row as T, x, y)

    @Suppress("UNCHECKED_CAST")
    internal fun describeAny(row: Any?): String? = describe?.invoke(row as T)

    override fun toString(): String = "CustomMark($name)"
}

/** The scope of [markOf]. */
@KitePlotDsl
public class CustomMarkScope<T> internal constructor() {
    private var draw: (PanelDrawScope.(T, Float, Float) -> Unit)? = null
    private var legendKey: (PanelDrawScope.(SceneRect) -> Unit)? = null
    private var describe: ((T) -> String)? = null
    private var hitRadius: Float? = null
    private var drawAll: (BatchDrawScope.() -> Unit)? = null
    private var includesZero = false

    /** Draws one row at its scene point ([x], [y]). [PanelDrawScope.color] holds the color of the row. */
    public fun draw(block: PanelDrawScope.(row: T, x: Float, y: Float) -> Unit) {
        draw = block
    }

    /**
     * Draws all rows at once, in place of [draw]. For a mark with very many rows: the code runs once for each frame, and the
     * batches that it fills keep their memory.
     */
    public fun drawAll(block: BatchDrawScope.() -> Unit) {
        drawAll = block
    }

    /** Makes the y axis include zero, for a shape that grows from there. */
    public fun includeZero() {
        includesZero = true
    }

    /** Draws the legend key into [box](a 18 by 12 rectangle). Without it the key is a dot. */
    public fun legendKey(block: PanelDrawScope.(box: SceneRect) -> Unit) {
        legendKey = block
    }

    /** The text a screen reader and a tooltip give for one row. Without it they list the channel values. */
    public fun describe(block: (row: T) -> String) {
        describe = block
    }

    /** How far from a row, in scene units, a pointer still finds it. Without it the hover radius of the host applies. */
    public fun hitRadius(radius: Float) {
        require(radius > 0f) { "the hit radius must be positive, got $radius" }
        hitRadius = radius
    }

    internal fun build(name: String): CustomMark<T> {
        if (draw == null && drawAll == null) throw PlotSpecException("the mark '$name' has no draw block. Call draw { } or drawAll { } in markOf.")
        if (draw != null && drawAll != null) throw PlotSpecException("the mark '$name' has a draw block and a drawAll block. Keep one of them.")
        return CustomMark(name, draw, legendKey, describe, hitRadius, drawAll, includesZero)
    }
}

/**
 * Makes a mark that draws each row with [block]'s `draw`, or all rows at once with its `drawAll`. Add it to a plot with [mark].
 *
 * ```kotlin
 * val barb = markOf<Wind>("wind barb") {
 *     draw { wind, x, y -> line(x, y, x + 12f * cos(wind.angle), y - 12f * sin(wind.angle)) }
 *     describe { "wind ${it.speed} kn" }
 * }
 * plot { mark(barb, winds, x = { it.lon }, y = { it.lat }) }
 * ```
 */
public fun <T> markOf(name: String, block: CustomMarkScope<T>.() -> Unit): CustomMark<T> = CustomMarkScope<T>().apply(block).build(name)

/**
 * The rows that a [Stat] returns. Every array has the same length.
 *
 * @property yMin the lower end of a band or an interval around [y], for example a confidence band.
 * @property yMax the upper end of that band.
 * @property source for each returned row, the index of the input row it came from. With it, the row keeps the key,
 *   the color, the size and the label of its data row. Leave it out when the stat makes new points, as a fit does.
 */
public class StatResult(
    public val x: DoubleArray,
    public val y: DoubleArray,
    public val yMin: DoubleArray? = null,
    public val yMax: DoubleArray? = null,
    public val source: IntArray? = null,
) {
    init {
        val n = x.size
        require(y.size == n && (yMin?.size ?: n) == n && (yMax?.size ?: n) == n && (source?.size ?: n) == n) {
            "a stat must return arrays of one length, got ${x.size} x values and ${y.size} y values" +
                listOf("yMin" to yMin?.size, "yMax" to yMax?.size, "source" to source?.size).filter { it.second != null }.joinToString("") { ", ${it.second} ${it.first} values" }
        }
    }
}

/**
 * A stat of your own, set with [LayerScope.stat]. KitePlot calls [compute] once for each group, with the
 * finite rows of that group sorted by x. Times arrive as epoch milliseconds and go back as times. The built-in
 * stats that work on one group, such as a fit or a rolling mean, use the same contract.
 *
 * ```kotlin
 * val ewma = Stat("ewma") { x, y ->
 *     var s = y[0]
 *     StatResult(x, DoubleArray(y.size) { i -> s = 0.3 * y[i] + 0.7 * s; s })
 * }
 * plot { line(rows, x = { it.t }, y = { it.v }) { stat(ewma) } }
 * ```
 */
public fun interface Stat {
    public fun compute(x: DoubleArray, y: DoubleArray): StatResult

    /** A name for messages. */
    public val name: String get() = "custom stat"
}

/** A [Stat] with a [name] for messages. */
public fun Stat(name: String, compute: (x: DoubleArray, y: DoubleArray) -> StatResult): Stat = object : Stat {
    override fun compute(x: DoubleArray, y: DoubleArray): StatResult = compute(x, y)
    override val name: String get() = name
    override fun toString(): String = "Stat($name)"
}
