/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.pipeline

import io.github.yuroyami.kiteplot.data.EpochUnit
import io.github.yuroyami.kiteplot.scale.TimeTickGenerator
import io.github.yuroyami.kiteplot.interact.MarkKey
import io.github.yuroyami.kiteplot.MarkKind
import io.github.yuroyami.kiteplot.PositionSpec
import io.github.yuroyami.kiteplot.ScaleKind
import io.github.yuroyami.kiteplot.coord.Cartesian
import io.github.yuroyami.kiteplot.format.NumberFormat
import io.github.yuroyami.kiteplot.scene.Scene
import io.github.yuroyami.kiteplot.scene.SemanticAnchor
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.time.ExperimentalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

/**
 * A mark under or near the pointer.
 *
 * @property key the key of the mark, which [io.github.yuroyami.kiteplot.interact.PlotAction.Select] takes.
 * @property row the row of the mark in the data of its layer, or in the rows that its stat made.
 * @property x the mark position on the scene, for a tooltip or a crosshair.
 * @property distance from the pointer to the mark, in scene units.
 * @property text a plain description of the row, such as "steps: 2026-03-04, 5,400".
 */
public class PlotHit(
    public val key: MarkKey,
    public val row: Int,
    public val x: Float,
    public val y: Float,
    public val distance: Float,
    public val text: String,
) {
    /** The name of the layer of the mark. */
    public val series: String get() = key.series

    override fun toString(): String = "PlotHit($key at $x, $y: $text)"
}

/** Finds marks near a scene point in a built plot after layout. */
internal class HitTester(private val base: BuiltPlot, private val lay: LayoutResult, private val scene: Scene) {
    // The plot as the current layer sees it: a secondary layer reads y from the second scale.
    private var plot = base

    private val buf = FloatArray(2)

    var rowsRead: Long = 0
        private set

    fun isFor(plot: BuiltPlot, lay: LayoutResult, scene: Scene): Boolean = base === plot && this.lay === lay && this.scene === scene

    // The places of the layers whose groups sit side by side.
    private val slots = HashMap<BuiltLayer, Slots>()

    /** The nearest point of any shown series within [radius], or a bar under the pointer. */
    fun nearest(px: Float, py: Float, radius: Float): PlotHit? {
        var best: PlotHit? = null
        for (layer in base.layers) {
            plot = base.forLayer(layer)
            if (layer.spec.name in plot.hidden) continue
            val hit = when (layer.spec.mark) {
                MarkKind.Bar, MarkKind.Tile, MarkKind.Box, MarkKind.Violin, MarkKind.Candle -> barAt(layer, px, py)
                MarkKind.Raster -> cellAt(layer, px, py)
                MarkKind.Stream -> null
                MarkKind.Point, MarkKind.Line, MarkKind.Area, MarkKind.Function, MarkKind.Text, MarkKind.Range, MarkKind.Hex, MarkKind.Segment, MarkKind.Trail -> nearestRow(layer, px, py, radius)
                MarkKind.Custom -> nearestRow(layer, px, py, layer.spec.custom?.hitRadius ?: radius)
                MarkKind.HRule, MarkKind.VRule, MarkKind.Mesh, MarkKind.Polygon -> null
            }
            if (hit != null && (best == null || hit.distance < best.distance)) best = hit
        }
        return best
    }

    /** For each shown series, the row nearest to scene x [px]: the rows of a shared tooltip. */
    fun atX(px: Float): List<PlotHit> = base.layers.flatMap { layer ->
        plot = base.forLayer(layer)
        if (layer.spec.name in plot.hidden || layer.spec.mark == MarkKind.HRule || layer.spec.mark == MarkKind.VRule || layer.spec.mark == MarkKind.Raster ||
            layer.spec.mark == MarkKind.Stream || layer.spec.mark == MarkKind.Box ||
            layer.spec.mark == MarkKind.Violin || layer.spec.mark == MarkKind.Mesh ||
            layer.spec.mark == MarkKind.Polygon || layer.spec.mark == MarkKind.Candle
        ) emptyList()
        else (0 until layer.groupCount).mapNotNull { g -> nearestRow(layer, px, null, Float.MAX_VALUE, if (layer.groupCount > 1) g else -1) }
    }

    private fun screen(layer: BuiltLayer, i: Int): Boolean {
        if (plot.isHidden(layer, i)) return false
        val u = if (layer.slots > 1) slots.getOrPut(layer) { Slots(plot, layer) }.center(i) else layer.x?.let { plot.x.position(it, i) } ?: return false
        val v = layer.y?.let { plot.y.position(it, i) } ?: return false
        if (!u.isFinite() || !v.isFinite() || u < -1e-9 || u > 1 + 1e-9) return false
        lay.coords.forward(u, v, lay.panel, buf, 0)
        return true
    }

    // With [py] null, only the x distance counts.
    private fun nearestRow(layer: BuiltLayer, px: Float, py: Float?, radius: Float, group: Int = -1): PlotHit? {
        var bestRow = -1
        var bestD = radius
        var bx = 0f
        var by = 0f
        fun consider(i: Int): Float {
            rowsRead++
            if (group >= 0 && layer.groups[i] != group) return Float.NaN
            if (!screen(layer, i)) return Float.NaN
            val dx = buf[0] - px
            val d = if (py == null) abs(dx) else hypot(dx, buf[1] - py)
            if (d <= bestD) { bestD = d; bestRow = i; bx = buf[0]; by = buf[1] }
            return abs(dx)
        }
        val coords = lay.coords as? Cartesian
        val xr = layer.x
        val box = if (py != null && coords != null && !coords.flip && layer.n > LINEAR_SCAN && layer.spec.mark == MarkKind.Point && layer.slots == 1) {
            searchBox(px, py, radius)
        } else {
            null
        }
        val index = box?.let { layer.pointIndex }
        if (box != null && index != null) {
            // A large scatter: only the points in a box around the pointer.
            for (i in index.query(box[0], box[1], box[2], box[3])) consider(i)
        } else if (coords != null && !coords.flip && xr != null && layer.sortedX && layer.slots == 1 && layer.n > LINEAR_SCAN && !plot.x.reversed) {
            // Sorted x: start at the row under the pointer and walk out while the x gap alone is small enough.
            val target = ((px - lay.panel.left) / lay.panel.width).toDouble()
            var lo = 0
            var hi = layer.n
            while (lo < hi) {
                val mid = (lo + hi) ushr 1
                if (plot.x.position(xr, mid) < target) lo = mid + 1 else hi = mid
            }
            var i = lo
            while (i < layer.n) { val dx = consider(i); if (!dx.isNaN() && dx > bestD) break; i++ }
            i = lo - 1
            while (i >= 0) { val dx = consider(i); if (!dx.isNaN() && dx > bestD) break; i-- }
        } else {
            for (i in 0 until layer.n) consider(i)
        }
        if (bestRow < 0) return null
        return PlotHit(layer.markKey(bestRow), bestRow, bx, by, bestD, rowText(plot, layer, bestRow))
    }

    // The data box of [radius] scene units around the pointer: min x, min y, max x, max y.
    private fun searchBox(px: Float, py: Float, radius: Float): DoubleArray? {
        val panel = lay.panel
        val u0 = ((px - radius - panel.left) / panel.width).toDouble()
        val u1 = ((px + radius - panel.left) / panel.width).toDouble()
        val v0 = ((panel.bottom - py - radius) / panel.height).toDouble()
        val v1 = ((panel.bottom - py + radius) / panel.height).toDouble()
        val xa = plot.x.valueAt(u0) ?: return null
        val xb = plot.x.valueAt(u1) ?: return null
        val ya = plot.y.valueAt(v0) ?: return null
        val yb = plot.y.valueAt(v1) ?: return null
        return doubleArrayOf(minOf(xa, xb), minOf(ya, yb), maxOf(xa, xb), maxOf(ya, yb))
    }

    // Bars use the anchors of the scene: their rectangles are already known there.
    private fun barAt(layer: BuiltLayer, px: Float, py: Float): PlotHit? {
        for (l in scene.layers) {
            if (l.id != "semantics") continue
            for (item in l.items) {
                val a = item as? SemanticAnchor ?: continue
                if (a.role != "bar") continue
                val key = a.key ?: continue
                if (key.series != layer.spec.name) continue
                val b = a.bounds
                if (px >= b.left && px <= b.right && py >= b.top && py <= b.bottom) {
                    return PlotHit(key, a.row, (b.left + b.right) / 2, b.top, 0f, rowText(plot, layer, a.row))
                }
            }
        }
        return null
    }

    // The grid cell under the pointer. Its key is the layer name and the cell index, row times columns plus column.
    private fun cellAt(layer: BuiltLayer, px: Float, py: Float): PlotHit? {
        val spec = layer.spec.raster?.takeIf { it.grid != null } ?: return null
        val coords = lay.coords as? Cartesian ?: return null
        if (coords.flip) return null
        val xr = layer.x?.numbers ?: return null
        val yr = layer.y?.numbers ?: return null
        val panel = lay.panel
        val u = ((px - panel.left) / panel.width).toDouble()
        val v = ((panel.bottom - py) / panel.height).toDouble()
        val u0 = plot.x.positionOf(xr[0]); val u1 = plot.x.positionOf(xr[1])
        val v0 = plot.y.positionOf(yr[0]); val v1 = plot.y.positionOf(yr[1])
        val fx = (u - u0) / (u1 - u0)
        val fy = (v - v0) / (v1 - v0)
        if (u !in 0.0..1.0 || v !in 0.0..1.0 || fx !in 0.0..1.0 || fy !in 0.0..1.0) return null
        val grid = spec.grid!!
        val c = (fx * grid.columns).toInt().coerceAtMost(grid.columns - 1)
        val r = (fy * grid.rows).toInt().coerceAtMost(grid.rows - 1)
        val f = NumberFormat.significant(4)
        val x = xr[0] + (xr[1] - xr[0]) * (c + 0.5) / grid.columns
        val y = yr[0] + (yr[1] - yr[0]) * (r + 0.5) / grid.rows
        val value = grid[c, r]
        val text = "${layer.spec.name}: ${f.format(x)}, ${f.format(y)}, ${if (value.isNaN()) "missing" else f.format(value.toDouble())}"
        return PlotHit(MarkKey(layer.spec.name, r * grid.columns + c), r * grid.columns + c, px, py, 0f, text)
    }

    private companion object {
        const val LINEAR_SCAN = 2048
    }
}

/** The value of row [i] of [r] as text: a number, a date, a category or "missing". */
@OptIn(ExperimentalTime::class)
internal fun valueText(r: Values?, scale: PositionScale, i: Int): String = when (r?.kind) {
    ScaleKind.Continuous -> r.numbers!![i].let { if (it.isNaN()) "missing" else NumberFormat.significant(4).format(it) }
    ScaleKind.Time -> r.times!![i].let { t -> if (t == MISSING_TIME) "missing" else timeText(t, r.unit, scale) }
    ScaleKind.Category -> r.categories!![i] ?: "missing"
    null -> ""
}

/** A time in [unit] as a date, or a date and time when it is not midnight, in the zone of [scale]. */
@OptIn(ExperimentalTime::class)
internal fun timeText(time: Long, unit: EpochUnit, scale: PositionScale): String {
    val zone = (scale as? PositionScale.Time)?.scale?.zone ?: TimeZone.UTC
    val t = TimeTickGenerator.toInstant(time, unit).toLocalDateTime(zone)
    return if (t.hour == 0 && t.minute == 0 && t.second == 0 && t.nanosecond == 0) t.date.toString() else t.toString()
}

/** A plain description of row [i] of [layer], for tooltips and screen readers. */
internal fun rowText(plot: BuiltPlot, layer: BuiltLayer, i: Int): String {
    customRow(layer, i)?.let { row -> layer.spec.custom?.describeAny(row)?.let { return it } }
    val parts = ArrayList<String>()
    layer.colorKeys?.categories?.get(i)?.let { parts += it }
    layer.opens?.getOrNull(i)?.let { o ->
        val f = NumberFormat.significant(5)
        return "${layer.spec.name}: ${valueText(layer.x, plot.x, i)}, open ${f.format(o)}, high ${f.format(layer.yMax?.get(i) ?: Double.NaN)}, " +
            "low ${f.format(layer.yMin?.get(i) ?: Double.NaN)}, close ${f.format(layer.y?.numbers?.get(i) ?: Double.NaN)}"
    }
    layer.boxes?.getOrNull(i)?.let { b ->
        val f = NumberFormat.significant(4)
        val outliers = if (b.outliers.isEmpty()) "" else ", ${b.outliers.size} outlier" + (if (b.outliers.size > 1) "s" else "")
        return "${layer.spec.name}: ${valueText(layer.x, plot.x, i)}, median ${f.format(b.median)}, quartiles ${f.format(b.q1)} to " +
            "${f.format(b.q3)}, whiskers ${f.format(b.low)} to ${f.format(b.high)}$outliers"
    }
    parts += valueText(layer.x, plot.x, i)
    if (layer.spec.mark == MarkKind.Tile || layer.spec.mark == MarkKind.Hex) {
        parts += valueText(layer.y, plot.y, i)
        layer.colorKeys?.numbers?.get(i)?.let { if (it.isFinite()) parts += NumberFormat.significant(4).format(it) }
        return "${layer.spec.name}: ${parts.filter { it.isNotEmpty() }.joinToString(", ")}"
    }
    val lower = layer.yMin?.get(i)
    val upper = layer.y?.numbers?.get(i)
    // A stacked row shows its own value, not the top of the stack.
    parts += if (layer.position is PositionSpec.Stack && lower != null && upper != null && lower.isFinite() && upper.isFinite()) {
        NumberFormat.significant(4).format(upper - lower)
    } else {
        valueText(layer.y, plot.y, i)
    }
    // A line with a band, such as a fit, or an error bar also shows the interval.
    val top = layer.yMax?.get(i)
    if ((layer.spec.mark == MarkKind.Line || layer.spec.mark == MarkKind.Range) && lower != null && top != null && lower.isFinite() && top.isFinite()) {
        val f = NumberFormat.significant(4)
        parts += "band ${f.format(lower)} to ${f.format(top)}"
    }
    return "${layer.spec.name}: ${parts.filter { it.isNotEmpty() }.joinToString(", ")}"
}

/** Row [i] of a custom mark layer, or null for other layers. */
internal fun customRow(layer: BuiltLayer, i: Int): Any? =
    if (layer.spec.custom == null) null else (layer.spec.data as? io.github.yuroyami.kiteplot.LayerData.Rows)?.rows?.getOrNull(i)
