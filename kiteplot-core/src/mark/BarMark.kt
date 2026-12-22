/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.mark

import io.github.yuroyami.kiteplot.PositionSpec
import io.github.yuroyami.kiteplot.StatSpec
import io.github.yuroyami.kiteplot.coord.Coordinates
import io.github.yuroyami.kiteplot.pipeline.BuiltLayer
import io.github.yuroyami.kiteplot.pipeline.HitTester
import io.github.yuroyami.kiteplot.pipeline.PlotHit
import io.github.yuroyami.kiteplot.pipeline.Values
import io.github.yuroyami.kiteplot.pipeline.smallestStep
import io.github.yuroyami.kiteplot.scene.PathItem
import io.github.yuroyami.kiteplot.scene.ScenePath
import kotlin.math.max
import kotlin.math.min

/** A bar from zero, or from the top of the bar below it in a stack. Around a circle it is a slice. */
internal object BarMark : BoxMark("bar") {
    override val morph get() = Morph.Rows
    override val fromZero get() = true
    override val hasTrend get() = false

    override fun defaultPosition(stat: StatSpec): PositionSpec =
        if (stat is StatSpec.Bin || stat == StatSpec.Count) PositionSpec.Stack(false) else super.defaultPosition(stat)

    // A bar is centered on its x and spans most of the smallest gap, so the ends need half a gap more.
    override fun roomX(layer: BuiltLayer, x: Values): Pair<Double, Double>? {
        if (layer.xStart != null) return null
        val v = x.plainNumbers() ?: return null
        val gap = smallestStep(v) ?: return null
        val finite = v.filter { it.isFinite() }
        return (finite.min() - gap / 2) to (finite.max() + gap / 2)
    }

    override fun MarkFrame.draw(canvas: MarkCanvas) {
        if (isPolar) return slices(canvas)
        val rects = Rects()
        val b = FloatArray(4)
        for (i in 0 until layer.n) {
            if (!box(i, b)) continue
            rects.add(b, layer.colorOf(i))
            if (b[2] >= panel.left && b[0] <= panel.right && b[3] >= panel.top && b[1] <= panel.bottom) canvas.anchor(this, i, "bar", b)
        }
        if (!rects.isEmpty) canvas.add(rects.build(spec.barRadius))
    }

    override fun MarkFrame.box(i: Int, out: FloatArray): Boolean {
        val s = span(i) ?: return false
        box(slots.start, s.first, slots.end, s.second, out)
        return true
    }

    // The base and the end of a bar as positions, or null when it is not drawn. The slot of the row is set too.
    private fun MarkFrame.span(i: Int): Pair<Double, Double>? {
        val end = v(i)
        if (!end.isFinite() || isHidden(i) || !slots.find(i)) return null
        val low = layer.yMin?.get(i)
        val base = if (low != null && low.isFinite()) edge(low).coerceIn(0.0, 1.0) else baseline
        // The end can lie outside a zoomed panel. It stays near, so the numbers of the scene stay small.
        return base to end.coerceIn(-0.05, 1.05)
    }

    private fun MarkFrame.slices(canvas: MarkCanvas) {
        for (i in 0 until layer.n) {
            val s = span(i) ?: continue
            val pts = slice(slots.start, slots.end, s.first, s.second)
            val b = ScenePath.Builder()
            val box = floatArrayOf(pts[0], pts[1], pts[0], pts[1])
            for (k in 0 until pts.size step 2) {
                if (k == 0) b.moveTo(pts[0], pts[1]) else b.lineTo(pts[k], pts[k + 1])
                box[0] = min(box[0], pts[k]); box[1] = min(box[1], pts[k + 1])
                box[2] = max(box[2], pts[k]); box[3] = max(box[3], pts[k + 1])
            }
            canvas.add(PathItem(b.close().build(), fill = layer.colorOf(i)))
            canvas.anchor(this, i, "bar", box)
        }
        pieLabels(canvas)
    }

    // The outline of a slice. Its fourth edge is curved too: the inner arc of a donut, or the center of a pie.
    private fun MarkFrame.slice(u0: Double, u1: Double, v0: Double, v1: Double): FloatList {
        val out = FloatList(128)
        at(u0, v1)
        out.add(buf[0], buf[1])
        fun to(ua: Double, va: Double, ub: Double, vb: Double) = lay.coords.line(ua, va, ub, vb, panel, Coordinates.DEFAULT_TOLERANCE) { x, y -> out.add(x, y) }
        to(u0, v1, u1, v1)
        to(u1, v1, u1, v0)
        to(u1, v0, u0, v0)
        to(u0, v0, u0, v1)
        return out
    }

    override fun MarkFrame.middle(i: Int): Boolean {
        val s = span(i) ?: return false
        at((slots.start + slots.end) / 2, (s.first + s.second) / 2)
        return true
    }

    override fun MarkFrame.hit(tester: HitTester, px: Float, py: Float, radius: Float): PlotHit? {
        if (!isPolar) return rowUnder(tester, px, py)
        val (u, v) = lay.coords.inverse(px, py, panel) ?: return null
        for (i in layer.n - 1 downTo 0) {
            tester.countRow()
            val s = span(i) ?: continue
            if (u < min(slots.start, slots.end) || u > max(slots.start, slots.end) || v < min(s.first, s.second) || v > max(s.first, s.second)) continue
            middle(i)
            return PlotHit(layer.markKey(i), i, buf[0], buf[1], 0f, describe(i))
        }
        return null
    }
}
