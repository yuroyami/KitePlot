/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.pipeline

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
import kotlin.time.Instant
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

/**
 * A mark under or near the pointer.
 *
 * @property key the mark key, `series#row`, the same key that [io.github.yuroyami.kiteplot.interact.PlotAction.Select] takes.
 * @property x the mark position on the scene, for a tooltip or a crosshair.
 * @property distance from the pointer to the mark, in scene units.
 * @property text a plain description of the row, such as "steps: 2026-03-04, 5,400".
 */
public class PlotHit(
    public val key: String,
    public val series: String,
    public val row: Int,
    public val x: Float,
    public val y: Float,
    public val distance: Float,
    public val text: String,
) {
    override fun toString(): String = "PlotHit($key at $x, $y: $text)"
}

/** Finds marks near a scene point in a built plot after layout. */
internal class HitTester(private val plot: BuiltPlot, private val lay: LayoutResult, private val scene: Scene) {
    private val buf = FloatArray(2)

    /** The nearest point of any shown series within [radius], or a bar under the pointer. */
    fun nearest(px: Float, py: Float, radius: Float): PlotHit? {
        var best: PlotHit? = null
        for (layer in plot.layers) {
            if (layer.spec.name in plot.hidden) continue
            val hit = when (layer.spec.mark) {
                MarkKind.Bar -> barAt(layer, px, py)
                MarkKind.Point, MarkKind.Line, MarkKind.Area, MarkKind.Function, MarkKind.Text -> nearestRow(layer, px, py, radius)
                MarkKind.HRule, MarkKind.VRule -> null
            }
            if (hit != null && (best == null || hit.distance < best.distance)) best = hit
        }
        return best
    }

    /** For each shown series, the row nearest to scene x [px]: the rows of a shared tooltip. */
    fun atX(px: Float): List<PlotHit> = plot.layers.mapNotNull { layer ->
        if (layer.spec.name in plot.hidden || layer.spec.mark == MarkKind.HRule || layer.spec.mark == MarkKind.VRule) null
        else nearestRow(layer, px, null, Float.MAX_VALUE)
    }

    private fun screen(layer: BuiltLayer, i: Int): Boolean {
        if (plot.isHidden(layer, i)) return false
        val u = layer.x?.let { plot.x.position(it, i) } ?: return false
        val v = layer.y?.let { plot.y.position(it, i) } ?: return false
        if (!u.isFinite() || !v.isFinite() || u < -1e-9 || u > 1 + 1e-9) return false
        lay.coords.forward(u, v, lay.panel, buf, 0)
        return true
    }

    // With [py] null, only the x distance counts.
    private fun nearestRow(layer: BuiltLayer, px: Float, py: Float?, radius: Float): PlotHit? {
        var bestRow = -1
        var bestD = radius
        var bx = 0f
        var by = 0f
        fun consider(i: Int): Float {
            if (!screen(layer, i)) return Float.NaN
            val dx = buf[0] - px
            val d = if (py == null) abs(dx) else hypot(dx, buf[1] - py)
            if (d <= bestD) { bestD = d; bestRow = i; bx = buf[0]; by = buf[1] }
            return abs(dx)
        }
        val coords = lay.coords as? Cartesian
        val xr = layer.x
        if (coords != null && !coords.flip && xr != null && layer.sortedX() && layer.n > LINEAR_SCAN && !plot.x.reversed) {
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
        return PlotHit("${layer.spec.name}#$bestRow", layer.spec.name, bestRow, bx, by, bestD, rowText(plot, layer, bestRow))
    }

    // Bars use the anchors of the scene: their rectangles are already known there.
    private fun barAt(layer: BuiltLayer, px: Float, py: Float): PlotHit? {
        val prefix = "${layer.spec.name}#"
        for (l in scene.layers) {
            if (l.id != "semantics") continue
            for (item in l.items) {
                val a = item as? SemanticAnchor ?: continue
                if (a.role != "bar") continue
                val key = a.key?.toString() ?: continue
                if (!key.startsWith(prefix)) continue
                val b = a.bounds
                if (px >= b.left && px <= b.right && py >= b.top && py <= b.bottom) {
                    val row = key.substring(prefix.length).toInt()
                    return PlotHit(key, layer.spec.name, row, (b.left + b.right) / 2, b.top, 0f, rowText(plot, layer, row))
                }
            }
        }
        return null
    }

    private companion object {
        const val LINEAR_SCAN = 2048
    }
}

/** The value of row [i] of [r] as text: a number, a date, a category or "missing". */
@OptIn(ExperimentalTime::class)
internal fun valueText(r: Resolved?, scale: PositionScale, i: Int): String = when (r?.kind) {
    ScaleKind.Continuous -> r.numbers!![i].let { if (it.isNaN()) "missing" else NumberFormat.significant(4).format(it) }
    ScaleKind.Time -> r.epochMillis!![i].let { ms -> if (ms == Long.MIN_VALUE) "missing" else timeText(ms, scale) }
    ScaleKind.Category -> r.categories!![i] ?: "missing"
    null -> ""
}

/** An epoch time as a date, or a date and time when it is not midnight, in the zone of [scale]. */
@OptIn(ExperimentalTime::class)
internal fun timeText(epochMillis: Long, scale: PositionScale): String {
    val zone = (scale as? PositionScale.Time)?.scale?.zone ?: TimeZone.UTC
    val t = Instant.fromEpochMilliseconds(epochMillis).toLocalDateTime(zone)
    return if (t.hour == 0 && t.minute == 0 && t.second == 0 && t.nanosecond == 0) t.date.toString() else t.toString()
}

/** A plain description of row [i] of [layer], for tooltips and screen readers. */
internal fun rowText(plot: BuiltPlot, layer: BuiltLayer, i: Int): String {
    val parts = ArrayList<String>()
    layer.colorKeys?.categories?.get(i)?.let { parts += it }
    parts += valueText(layer.x, plot.x, i)
    val lower = layer.yMin?.get(i)
    val upper = layer.y?.numbers?.get(i)
    // A stacked row shows its own value, not the top of the stack.
    parts += if (layer.spec.position is PositionSpec.Stack && lower != null && upper != null && lower.isFinite() && upper.isFinite()) {
        NumberFormat.significant(4).format(upper - lower)
    } else {
        valueText(layer.y, plot.y, i)
    }
    return "${layer.spec.name}: ${parts.filter { it.isNotEmpty() }.joinToString(", ")}"
}
