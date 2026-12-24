/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.mark

import io.github.yuroyami.kiteplot.pipeline.HitTester
import io.github.yuroyami.kiteplot.interact.MarkKey
import io.github.yuroyami.kiteplot.pipeline.PlotHit
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/** A grid of values, or a picture, as one image. */
internal object RasterMark : Mark("heatmap") {
    override val fillsPanel get() = true
    override val inSharedTooltip get() = false
    override val hasRows get() = false

    // Only the cells in view are copied, so a deep zoom stays small. Grid row 0 is at the lowest y.
    override fun MarkFrame.draw(canvas: MarkCanvas) {
        if (isBent || isHidden) return
        val grid = spec.raster ?: return
        val pixels = layer.rasterPixels ?: return
        val e = edges() ?: return
        val (c0, c1) = visible(e[0], e[1], grid.columns) ?: return
        val (r0, r1) = visible(e[2], e[3], grid.rows) ?: return
        val w = c1 - c0
        val h = r1 - r0
        val shown = IntArray(w * h) { k -> pixels[(r0 + k / w) * grid.columns + c0 + k % w] }
        fun u(c: Int) = e[0] + (e[1] - e[0]) * c / grid.columns
        fun v(r: Int) = e[2] + (e[3] - e[2]) * r / grid.rows
        canvas.add(imageOf(shown, w, h, u(c0), v(r0), u(c1), v(r1), grid.smooth))
    }

    /** The grid cell under the pointer. Its key is the layer name and the cell index, row times columns plus column. */
    override fun MarkFrame.hit(tester: HitTester, px: Float, py: Float, radius: Float): PlotHit? {
        val grid = spec.raster?.grid ?: return null
        if (isBent) return null
        val e = edges() ?: return null
        val (u, v) = lay.coords.inverse(px, py, panel) ?: return null
        val fx = (u - e[0]) / (e[1] - e[0])
        val fy = (v - e[2]) / (e[3] - e[2])
        if (u !in 0.0..1.0 || v !in 0.0..1.0 || fx !in 0.0..1.0 || fy !in 0.0..1.0) return null
        val c = (fx * grid.columns).toInt().coerceAtMost(grid.columns - 1)
        val r = (fy * grid.rows).toInt().coerceAtMost(grid.rows - 1)
        val xs = layer.x!!.numbers!!
        val ys = layer.y!!.numbers!!
        val x = xs[0] + (xs[1] - xs[0]) * (c + 0.5) / grid.columns
        val y = ys[0] + (ys[1] - ys[0]) * (r + 0.5) / grid.rows
        val value = grid[c, r]
        val i = r * grid.columns + c
        return PlotHit(MarkKey(spec.name, i), i, px, py, 0f, sentence(plot.number(x), plot.number(y), if (value.isNaN()) plot.locale.words.missing else plot.number(value.toDouble())))
    }

    // The positions of the grid edges: left and right, then bottom and top. Null when the grid has no area.
    private fun MarkFrame.edges(): DoubleArray? {
        val xs = layer.x?.numbers ?: return null
        val ys = layer.y?.numbers ?: return null
        val e = doubleArrayOf(plot.x.positionOf(xs[0]), plot.x.positionOf(xs[1]), plot.y.positionOf(ys[0]), plot.y.positionOf(ys[1]))
        return e.takeIf { e.all { it.isFinite() } && e[0] != e[1] && e[2] != e[3] }
    }

    // The first cell in view and the end of the cells in view, for [n] cells from position [p0] to [p1].
    private fun visible(p0: Double, p1: Double, n: Int): Pair<Int, Int>? {
        val a = (0.0 - p0) / (p1 - p0) * n
        val b = (1.0 - p0) / (p1 - p0) * n
        val lo = floor(min(a, b)).toInt().coerceAtLeast(0)
        val hi = ceil(max(a, b)).toInt().coerceAtMost(n)
        return if (lo < hi) lo to hi else null
    }
}
