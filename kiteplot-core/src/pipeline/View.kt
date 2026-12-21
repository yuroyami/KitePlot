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
            else if (rules.fitY && !vp.isFullX) y = fit(plot, x, view) ?: y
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
            is PositionScale.Continuous -> PositionScale.Continuous(scale.scale.withDomain(Interval(scale.scale.invert(a), scale.scale.invert(b))), scale.reversed)
            is PositionScale.Time -> PositionScale.Time(scale.scale.withDomain(scale.scale.invert(a), scale.scale.invert(b)), scale.reversed)
            is PositionScale.Category -> {
                val w = scale.window
                PositionScale.Category(scale.band, scale.reversed, Interval(w.start + a * w.span, w.start + b * w.span))
            }
        }
    }

    // The y range of the rows in view, padded by 5%. Long sorted layers use their min and max pyramid.
    private fun fit(plot: BuiltPlot, x: PositionScale, view: PlotView): PositionScale? {
        val yScale = plot.y as? PositionScale.Continuous ?: return null
        var lo = Double.POSITIVE_INFINITY
        var hi = Double.NEGATIVE_INFINITY
        var fills = false
        val q = IntArray(3)
        for (layer in plot.layers) {
            if (layer.spec.name in view.hidden) continue
            val xr = layer.x ?: continue
            val ys = layer.y?.takeIf { it.kind == ScaleKind.Continuous }?.numbers ?: continue
            if (layer.spec.mark == MarkKind.HRule || layer.spec.mark == MarkKind.VRule) continue
            fills = fills || layer.spec.mark == MarkKind.Bar || layer.spec.mark == MarkKind.Area || layer.spec.stat is io.github.yuroyami.kiteplot.StatSpec.Density
            val inView = { i: Int -> x.position(xr, i).let { it >= 0.0 && it <= 1.0 } }
            if (layer.sortedX() && layer.yMin == null && view.hidden.isEmpty() && layer.n > PYRAMID_FROM) {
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
            }
        }
        if (!lo.isFinite() || !hi.isFinite()) return null
        val full = yScale.scale.domain
        // Bars and areas keep their zero line when the full plot has one.
        if (fills && full.low <= 0.0 && full.high >= 0.0) { lo = min(lo, 0.0); hi = max(hi, 0.0) }
        if (hi == lo) { val d = if (lo == 0.0) 0.5 else abs(lo) * 0.1; lo -= d; hi += d }
        val pad = (hi - lo) * 0.05
        val padLo = if (fills && lo == 0.0) 0.0 else lo - pad
        return runCatching { PositionScale.Continuous(yScale.scale.withDomain(Interval(padLo, hi + pad)), yScale.reversed) }.getOrNull()
    }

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
