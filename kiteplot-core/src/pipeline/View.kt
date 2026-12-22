/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.pipeline

import io.github.yuroyami.kiteplot.CoordSpec
import io.github.yuroyami.kiteplot.MarkKind
import io.github.yuroyami.kiteplot.ScaleKind
import io.github.yuroyami.kiteplot.interact.PlotView
import io.github.yuroyami.kiteplot.interact.ViewRules
import io.github.yuroyami.kiteplot.lod.MinMaxIndex
import io.github.yuroyami.kiteplot.scale.Interval
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** Applies a [PlotView] to a built plot: zoomed scales, y fitted to the data in view, hidden series. */
internal object ViewStage {
    fun apply(plot: BuiltPlot, view: PlotView, rules: ViewRules): BuiltPlot {
        val vp = view.viewport
        val cartesian = plot.spec.coord as? CoordSpec.Cartesian
        // Polar plots do not zoom. A flipped plot zooms its screen axes, so x and y swap.
        if (cartesian == null || (vp.isFullX && vp.isFullY)) return plot.with(hidden = view.hidden, selection = view.selection)
        val flip = cartesian.flip
        val (hStart, hEnd) = vp.xStart to vp.xEnd
        val (vStart, vEnd) = vp.yStart to vp.yEnd
        var x = plot.x
        var y = plot.y
        var y2 = plot.y2
        if (!flip) {
            if (!vp.isFullX) x = window(x, hStart, hEnd)
            // A vertical zoom cuts both y scales to the same screen fractions.
            if (!vp.isFullY) { y = window(y, vStart, vEnd); y2 = y2?.let { window(it, vStart, vEnd) } }
            else if (rules.fitY && !vp.isFullX) {
                y = fit(y, plot, plot.layers.filter { !it.spec.secondaryY || y2 == null }, x, view) ?: y
                y2 = y2?.let { fit(it, plot, plot.layers.filter { l -> l.spec.secondaryY }, x, view) ?: it }
            }
        } else {
            if (!vp.isFullX) y = window(y, hStart, hEnd)
            if (!vp.isFullY) x = window(x, vStart, vEnd)
        }
        return plot.with(x = x, y = y, hidden = view.hidden, selection = view.selection, y2 = y2)
    }

    /** [scale] cut to the screen fractions [start] to [end]. */
    fun window(scale: PositionScale, start: Double, end: Double): PositionScale {
        val (a, b) = if (scale.reversed) (1.0 - end) to (1.0 - start) else start to end
        return when (scale) {
            is PositionScale.Continuous -> PositionScale.Continuous(scale.scale.window(a, b), scale.reversed)
            is PositionScale.Time -> PositionScale.Time(scale.scale.window(a, b), scale.reversed)
            is PositionScale.Category -> {
                val w = scale.window
                PositionScale.Category(scale.band, scale.reversed, Interval(w.start + a * w.span, w.start + b * w.span))
            }
        }
    }

    // The y range of the rows in view, padded by 5%. Long sorted layers use their min and max pyramid.
    private fun fit(y: PositionScale, plot: BuiltPlot, layers: List<BuiltLayer>, x: PositionScale, view: PlotView): PositionScale? {
        val yScale = y as? PositionScale.Continuous ?: return null
        var lo = Double.POSITIVE_INFINITY
        var hi = Double.NEGATIVE_INFINITY
        var fills = false
        val q = IntArray(3)
        for (layer in layers) {
            if (layer.spec.name in view.hidden) continue
            val xr = layer.x ?: continue
            val ys = layer.y?.takeIf { it.kind == ScaleKind.Continuous }?.numbers ?: continue
            if (layer.spec.mark == MarkKind.HRule || layer.spec.mark == MarkKind.VRule) continue
            fills = fills || layer.spec.mark == MarkKind.Bar || layer.spec.mark == MarkKind.Area || layer.spec.stat is io.github.yuroyami.kiteplot.StatSpec.Density
            val inView = { i: Int -> x.position(xr, i).let { it >= 0.0 && it <= 1.0 } }
            if (layer.sortedX() && !x.reversed && layer.yMin == null && layer.yMax == null && view.hidden.isEmpty() && layer.n > PYRAMID_FROM) {
                val first = firstIn(layer.n) { x.position(xr, it) >= 0.0 }
                val end = firstIn(layer.n) { x.position(xr, it) > 1.0 }
                if (end > first) {
                    val index = layer.lodIndex ?: MinMaxIndex(ys).also { layer.lodIndex = it }
                    index.query(first, end, q)
                    if (q[0] >= 0) lo = min(lo, ys[q[0]])
                    if (q[1] >= 0) hi = max(hi, ys[q[1]])
                }
                continue
            }
            for (i in 0 until layer.n) {
                if (!inView(i) || plot.isHidden(layer, i)) continue
                val v = ys[i]
                if (v.isFinite()) { lo = min(lo, v); hi = max(hi, v) }
                val m = layer.yMin?.get(i)
                if (m != null && m.isFinite()) { lo = min(lo, m); hi = max(hi, m) }
                val top = layer.yMax?.get(i)
                if (top != null && top.isFinite()) { lo = min(lo, top); hi = max(hi, top) }
            }
        }
        if (!lo.isFinite() || !hi.isFinite()) return null
        val full = yScale.scale.domain
        // Bars and areas keep their zero line when the full plot has one.
        if (fills && full.low <= 0.0 && full.high >= 0.0) { lo = min(lo, 0.0); hi = max(hi, 0.0) }
        // The padding works in the space of the scale, so a log axis never gets an end at or below zero.
        val tr = yScale.scale.transform
        if (!tr.accepts(lo) || !tr.accepts(hi)) return null
        var a = tr.forward(lo)
        var b = tr.forward(hi)
        if (a == b) { val d = if (a == 0.0) 0.5 else abs(a) * 0.1; a -= d; b += d }
        val pad = (b - a) * 0.05
        val start = if (fills && lo == 0.0) lo else tr.inverse(a - pad)
        val end = tr.inverse(b + pad)
        if (!start.isFinite() || !end.isFinite() || !tr.accepts(start) || !tr.accepts(end) || start == end) return null
        val turned = isDescending(yScale)
        return PositionScale.Continuous(yScale.scale.withDomain(if (turned) Interval(end, start) else Interval(start, end)), yScale.reversed)
    }

    // True when the domain of the scale runs from high to low.
    private fun isDescending(scale: PositionScale.Continuous): Boolean = scale.scale.domain.start > scale.scale.domain.end

    private inline fun firstIn(n: Int, pass: (Int) -> Boolean): Int {
        var lo = 0
        var hi = n
        while (lo < hi) {
            val mid = (lo + hi) ushr 1
            if (pass(mid)) hi = mid else lo = mid + 1
        }
        return lo
    }

    private const val PYRAMID_FROM = 4096
}
