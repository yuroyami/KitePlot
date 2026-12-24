/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.mark

import io.github.yuroyami.kiteplot.Aes
import io.github.yuroyami.kiteplot.BatchPool
import io.github.yuroyami.kiteplot.ChannelSpec
import io.github.yuroyami.kiteplot.PositionSpec
import io.github.yuroyami.kiteplot.color.PlotColor
import io.github.yuroyami.kiteplot.coord.Cartesian
import io.github.yuroyami.kiteplot.interact.MarkKey
import io.github.yuroyami.kiteplot.pipeline.BuiltLayer
import io.github.yuroyami.kiteplot.pipeline.BuiltPlot
import io.github.yuroyami.kiteplot.pipeline.LayoutEngine
import io.github.yuroyami.kiteplot.pipeline.LayoutResult
import io.github.yuroyami.kiteplot.pipeline.PositionScale
import io.github.yuroyami.kiteplot.pipeline.Resolver
import io.github.yuroyami.kiteplot.pipeline.RowReader
import io.github.yuroyami.kiteplot.pipeline.Slots
import io.github.yuroyami.kiteplot.pipeline.smallestStep
import io.github.yuroyami.kiteplot.pipeline.valueText
import io.github.yuroyami.kiteplot.scene.RasterImage
import io.github.yuroyami.kiteplot.scene.SceneItem
import io.github.yuroyami.kiteplot.scene.SceneRect
import io.github.yuroyami.kiteplot.scene.SemanticAnchor
import io.github.yuroyami.kiteplot.scene.Stroke
import kotlin.math.max
import kotlin.math.min
import kotlin.random.Random

/**
 * One layer in its panel: where each row goes on the scene. Drawing and hit tests read the same frame, so the
 * pointer finds a mark where it is drawn.
 */
internal class MarkFrame(base: BuiltPlot, val layer: BuiltLayer, val lay: LayoutResult) : RowReader {
    /** The plot as this layer sees it: a layer on the second y axis reads y from that scale. */
    val plot: BuiltPlot = base.forLayer(layer)
    val spec get() = layer.spec
    val panel: SceneRect get() = lay.panel

    /** True when the axes are not straight lines along the sides of the panel, so a box is no rectangle. */
    val isBent: Boolean get() = lay.coords !is Cartesian

    /** Two scene points, as x, y, x, y, that [at] writes. */
    val buf = FloatArray(4)

    /** The room of each row across the axis, for layers whose groups can sit side by side. */
    val slots: Slots by lazy { Slots(plot, layer) }

    /** Whether the view hides the whole layer. */
    val isHidden: Boolean get() = spec.name in plot.hidden

    fun isHidden(i: Int): Boolean = plot.isHidden(layer, i)

    /** The x position of row [i], from 0 to 1 in the panel. NaN when it has none or its series is hidden. */
    fun u(i: Int): Double = if (isHidden(i)) Double.NaN else layer.x?.let { plot.x.position(it, i) } ?: Double.NaN

    /** The y position of row [i], from 0 to 1 in the panel, or NaN. */
    fun v(i: Int): Double = layer.y?.let { plot.y.position(it, i) } ?: Double.NaN

    /** The position of an edge of a shape at the y value [value]. */
    fun edge(value: Double): Double = plot.y.edgeOf(value)

    /** Writes the scene point of ([u], [v]) into [buf], as the first point or the [second] one. */
    fun at(u: Double, v: Double, second: Boolean = false) = lay.coords.forward(u, v, panel, buf, if (second) 2 else 0)

    /** Writes the box between two corners into [out] as left, top, right, bottom. */
    fun box(u0: Double, v0: Double, u1: Double, v1: Double, out: FloatArray) {
        at(u0, v0)
        at(u1, v1, second = true)
        out[0] = min(buf[0], buf[2]); out[1] = min(buf[1], buf[3])
        out[2] = max(buf[0], buf[2]); out[3] = max(buf[1], buf[3])
    }

    /**
     * An image of [w] by [h] cells between two corners, row 0 at the first one. [pixels] is taken as it is when the image is upright. With
     * a flipped plot, x runs down the screen and the image turns.
     */
    fun imageOf(pixels: IntArray, w: Int, h: Int, u0: Double, v0: Double, u1: Double, v1: Double, smooth: Boolean): RasterImage {
        at(u0, v0)
        at(u1, v1, second = true)
        val turned = (lay.coords as? Cartesian)?.flip == true
        val columnsForward = if (turned) buf[3] > buf[1] else buf[2] > buf[0]
        val rowsForward = if (turned) buf[2] > buf[0] else buf[3] > buf[1]
        val outW = if (turned) h else w
        val out = IntArray(w * h)
        for (r in 0 until h) for (c in 0 until w) {
            val a = if (columnsForward) c else w - 1 - c
            val b = if (rowsForward) r else h - 1 - r
            out[if (turned) a * outW + b else b * outW + a] = pixels[r * w + c]
        }
        return RasterImage(out, outW, if (turned) w else h, SceneRect(min(buf[0], buf[2]), min(buf[1], buf[3]), max(buf[0], buf[2]), max(buf[1], buf[3])), smooth = smooth)
    }

    /** The position of zero on the y axis, inside the panel. */
    val baseline: Double by lazy { if (plot.y is PositionScale.Continuous) edge(0.0).coerceIn(0.0, 1.0) else 0.0 }

    /** Where [place] put the last row. */
    var placeU = 0.0
        private set
    var placeV = 0.0
        private set

    /** Finds the place of row [i] with its slot, its jitter or its place in a swarm. False when it has none. */
    fun place(i: Int): Boolean {
        var u = u(i)
        var v = v(i)
        if (!u.isFinite() || !v.isFinite()) return false
        if (layer.slots > 1) u = slots.center(i)
        offsets?.let { u += it.u[i]; v += it.v[i] }
        placeU = u
        placeV = v
        return u.isFinite()
    }

    /** True when the last place is so far outside the panel that nothing of a point shows. */
    val isPlaceOutside: Boolean get() = placeU < -OUTSIDE || placeU > 1 + OUTSIDE || placeV < -OUTSIDE || placeV > 1 + OUTSIDE

    /** How far each row sits from its own position, for jitter and swarms. Null when rows stay in place. */
    val offsets: Offsets? by lazy {
        when (val p = layer.position) {
            is PositionSpec.Jitter -> jitter(p)
            is PositionSpec.Swarm -> (lay.coords as? Cartesian)?.let { swarm(p, it) }
            else -> null
        }
    }

    private fun jitter(p: PositionSpec.Jitter): Offsets {
        val rnd = Random(p.seed)
        fun step(scale: PositionScale) = (scale as? PositionScale.Category)?.band?.step ?: 0.02
        val u = DoubleArray(layer.n) { (rnd.nextDouble() - 0.5) * p.width * step(plot.x) }
        return Offsets(u, DoubleArray(layer.n) { (rnd.nextDouble() - 0.5) * p.height * step(plot.y) })
    }

    private fun swarm(p: PositionSpec.Swarm, coords: Cartesian): Offsets {
        // The category axis runs across the screen, or down it when the plot is flipped.
        val across = (if (coords.flip) panel.height else panel.width).toDouble()
        val along = (if (coords.flip) panel.width else panel.height).toDouble()
        val size = (layer.sizes?.maxOrNull() ?: plot.theme.pointSize).toDouble() + p.gap
        val out = DoubleArray(layer.n)
        val us = DoubleArray(layer.n) { u(it) }
        val vs = DoubleArray(layer.n) { v(it) }
        for (rows in (0 until layer.n).filter { us[it].isFinite() && vs[it].isFinite() }.groupBy { us[it] }.values) {
            val sorted = rows.sortedBy { vs[it] }
            val side = Swarm.offsets(DoubleArray(sorted.size) { vs[sorted[it]] * along }, size)
            for ((k, i) in sorted.withIndex()) out[i] = side[k] / across
        }
        return Offsets(out, DoubleArray(layer.n))
    }

    /** The smallest step between two x positions, or the width of a band. */
    val step: Double by lazy {
        val x = layer.x
        (plot.x as? PositionScale.Category)?.let { it.band.bandwidth / it.window.span }
            ?: x?.let { smallestStep(DoubleArray(layer.n) { i -> plot.x.position(it, i) }) } ?: 0.05
    }

    /** The rows of each group, in the order a line connects them. */
    val groups: List<IntArray> by lazy {
        val turned = plot.x is PositionScale.Category || plot.x.reversed
        (0 until layer.groupCount).map { layer.rows.members(it) }.filter { it.isNotEmpty() }.map { rows ->
            // The order of a category axis, and a reversed axis, are known only after the scale is trained.
            if (layer.path || !turned) rows else rows.sortedBy { i -> u(i).let { if (it.isNaN()) Double.MAX_VALUE else it } }.toIntArray()
        }
    }

    /** [rows] cut into runs where [has] is false, so a missing value leaves a gap. */
    inline fun runs(rows: IntArray, has: (Int) -> Boolean): List<IntArray> {
        if (rows.isNotEmpty() && rows.all(has)) return listOf(rows)
        val out = ArrayList<IntArray>()
        var from = 0
        for (k in 0..rows.size) {
            if (k < rows.size && has(rows[k])) continue
            if (k > from) out += rows.copyOfRange(from, k)
            from = k + 1
        }
        return out
    }

    /** Whether row [i] has a place on both axes. */
    fun isPlaced(i: Int): Boolean = u(i).isFinite() && v(i).isFinite()

    /** Row [i] in words. */
    fun describe(i: Int): String = ownText(i) ?: with(spec.shape) { text(i) }

    override fun keyOf(row: Int): MarkKey = layer.markKey(row)
    override fun textOf(row: Int): String = describe(row)

    // The text from `describe { }`, when row i is a data row.
    private fun ownText(i: Int): String? {
        val read = (spec.channels[Aes.Text] as? ChannelSpec.Literal)?.read ?: return null
        val row = layer.rows.sourceOf(i)
        return if (layer.rows.exact && row in 0 until spec.data.size) Resolver.read(read, spec.data, row) as String? else null
    }

    fun xText(i: Int): String = valueText(layer.x, plot.x, i)

    /** The y value of row [i] in words. A stacked row gives its own value and not the top of the stack. */
    fun yText(i: Int): String {
        val lower = layer.yMin?.get(i)
        val upper = layer.y?.numbers?.get(i)
        val stacked = layer.position is PositionSpec.Stack && lower != null && upper != null && lower.isFinite() && upper.isFinite()
        return if (stacked) plot.y.text(upper - lower) else valueText(layer.y, plot.y, i)
    }

    /** The interval around row [i] in words, or an empty text. */
    fun bandText(i: Int): String {
        val lower = layer.yMin?.get(i) ?: return ""
        val upper = layer.yMax?.get(i) ?: return ""
        return if (lower.isFinite() && upper.isFinite()) plot.locale.words.band(plot.y.text(lower), plot.y.text(upper)) else ""
    }

    /** The color level of row [i], or an empty text. */
    fun groupText(i: Int): String = layer.colorKeys?.categories?.get(i) ?: ""

    /** The category behind the shape or the dash of row [i], when the color does not name it already. */
    fun levelText(i: Int): String = layer.rows.shapeKeys?.categories?.get(i)?.takeIf { it != groupText(i) } ?: ""

    /** The name that the user gave the layer, if any, and the [parts] that are not empty. */
    fun sentence(vararg parts: String): String {
        val text = parts.filter { it.isNotEmpty() }.joinToString(", ")
        val name = if (spec.named) spec.name else spec.legendLabel?.toString() ?: return text
        return "$name: $text"
    }

    /** How far each row sits from its position, in shares of the panel. */
    class Offsets(val u: DoubleArray, val v: DoubleArray)

    companion object {
        /** How far outside the panel, as a share of it, a point can still show its edge. */
        private const val OUTSIDE = 0.05

        /** One frame for each layer of [plot]. */
        fun all(plot: BuiltPlot, lay: LayoutResult): List<MarkFrame> = plot.layers.map { MarkFrame(plot, it, lay) }
    }
}

/** Where a mark puts its scene items and its anchors for screen readers. */
internal class MarkCanvas(
    /** Measures labels. */
    val text: LayoutEngine,
    /** Output pixels per scene unit. */
    val pixelScale: Float,
    /** Lines with more rows are reduced. */
    val lodThreshold: Int,
    val streams: StreamPool,
    val batches: BatchPool,
    val anchors: MutableList<SceneItem>,
) {
    val items = ArrayList<SceneItem>()

    fun add(item: SceneItem) {
        items += item
    }

    /** Tells screen readers about row [i] of [frame], drawn in the box [b]. Only the first 2,000 marks of a plot get an anchor. */
    fun anchor(frame: MarkFrame, i: Int, role: String, b: FloatArray) {
        if (anchors.size < MAX_ANCHORS) add(frame, i, role, SceneRect(b[0], b[1], b[2], b[3]))
    }

    /** The anchor of a row drawn as a point at ([x], [y]). */
    fun pointAnchor(frame: MarkFrame, i: Int, x: Float, y: Float, reach: Float, role: String = "point") {
        if (anchors.size < MAX_ANCHORS) add(frame, i, role, SceneRect(x - reach, y - reach, x + reach, y + reach))
    }

    private fun add(frame: MarkFrame, i: Int, role: String, box: SceneRect) {
        anchors += SemanticAnchor(box, role, frame, i)
    }

    companion object {
        const val MAX_ANCHORS = 2000
    }
}

internal fun stroke(color: PlotColor, width: Float, dash: FloatArray? = null): Stroke = Stroke(color, width, dash = dash)

/** This color at [share] of its own opacity. */
internal fun PlotColor.faded(share: Float): PlotColor = withAlpha(alpha / 255f * share)
