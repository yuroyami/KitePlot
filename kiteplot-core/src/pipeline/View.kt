/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.pipeline

import io.github.yuroyami.kiteplot.mark.SignalMark
import io.github.yuroyami.kiteplot.ScaleKind
import io.github.yuroyami.kiteplot.interact.PlotAxes
import io.github.yuroyami.kiteplot.interact.PlotView
import io.github.yuroyami.kiteplot.interact.ViewRules
import io.github.yuroyami.kiteplot.mark.shape
import io.github.yuroyami.kiteplot.scale.Interval
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** Applies a [PlotView] to a built plot: zoomed scales, y fitted to the data in view, hidden series. */
internal object ViewStage {
    fun apply(built: BuiltPlot, view: PlotView, rules: ViewRules): BuiltPlot {
        val plot = built.closedOver(view.hidden)
        val axes = PlotAxes(plot)
        val xs = axes.shareX(view)
        val ys = axes.shareY(view)
        var x = plot.x
        var y = plot.y
        var y2 = plot.y2
        if (xs != PlotAxes.FULL) x = window(x, xs.start, xs.end)
        if (ys != PlotAxes.FULL) {
            // The second y axis is cut to the same share of the panel.
            y = window(y, ys.start, ys.end)
            y2 = y2?.let { window(it, ys.start, ys.end) }
        } else if (rules.fitY && xs != PlotAxes.FULL) {
            y = fit(y, plot, plot.layers.filter { !it.spec.secondaryY || y2 == null }, x, view) ?: y
            y2 = y2?.let { fit(it, plot, plot.layers.filter { l -> l.spec.secondaryY }, x, view) ?: it }
        }
        val alpha = plot.theme.unselectedAlpha
        val selected = if (view.selection.isEmpty()) plot.layers else plot.layers.map { it.dimmedOutside(view.selection, alpha) }
        val layers = view.highlighted?.let { name -> selected.map { it.highlighting(name, alpha) } } ?: selected
        return plot.with(x = x, y = y, hidden = view.hidden, selection = view.selection, y2 = y2, layers = layers)
    }

    /** [scale] cut to the screen fractions [start] to [end]. */
    fun window(scale: PositionScale, start: Double, end: Double): PositionScale {
        val (a, b) = if (scale.reversed) (1.0 - end) to (1.0 - start) else start to end
        return when (scale) {
            is PositionScale.Continuous -> scale.with(scale.scale.window(a, b))
            is PositionScale.Time -> scale.with(scale.scale.window(a, b))
            is PositionScale.Category -> {
                val w = scale.window
                PositionScale.Category(scale.band, scale.reversed, Interval(w.start + a * w.span, w.start + b * w.span), scale.locale)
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
            if (layer.spec.shape.isRule) continue
            fills = fills || layer.fromZero
            layer.spec.signal?.signal?.let { s ->
                if (!plot.isHidden(layer, 0)) SignalMark.rangeIn(s, x)?.let { lo = min(lo, it.first); hi = max(hi, it.second) }
                continue
            }
            val inView = { i: Int -> x.position(xr, i).let { it >= 0.0 && it <= 1.0 } }
            if (layer.sortedX && !x.reversed && layer.yMin == null && layer.yMax == null && view.hidden.isEmpty() && layer.n > PYRAMID_FROM) {
                val first = firstIn(layer.n) { x.position(xr, it) >= 0.0 }
                val end = firstIn(layer.n) { x.position(xr, it) > 1.0 }
                if (end > first) {
                    layer.lodIndex!!.query(first, end, q)
                    if (q[0] >= 0) lo = min(lo, ys[q[0]])
                    if (q[1] >= 0) hi = max(hi, ys[q[1]])
                }
                continue
            }
            val even = x.evenSteps()
            val xs = xr.numbers
            if (even != null && xs != null && layer.yMin == null && layer.yMax == null && view.hidden.isEmpty()) {
                val byX = layer.rows.sortedByX()
                if (byX != null) {
                    val inX = byX.between(x)
                    byX.index.query(inX.first, inX.last + 1, q)
                    if (q[0] >= 0) lo = min(lo, byX.ys[q[0]])
                    if (q[1] >= 0) hi = max(hi, byX.ys[q[1]])
                    continue
                }
                val (x0, k) = even
                for (i in 0 until layer.n) {
                    val u = (xs[i] - x0) * k
                    val v = ys[i]
                    if (u >= 0.0 && u <= 1.0 && v - v == 0.0) { if (v < lo) lo = v; if (v > hi) hi = v }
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
        return yScale.with(yScale.scale.withDomain(if (turned) Interval(end, start) else Interval(start, end)))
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
