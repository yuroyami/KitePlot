/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.mark

import io.github.yuroyami.kiteplot.coord.Cartesian
import io.github.yuroyami.kiteplot.format.NumberFormat
import io.github.yuroyami.kiteplot.pipeline.HitTester
import io.github.yuroyami.kiteplot.interact.MarkKey
import io.github.yuroyami.kiteplot.pipeline.PlotHit
import io.github.yuroyami.kiteplot.scene.RasterImage
import io.github.yuroyami.kiteplot.scene.SceneRect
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
        if (isPolar || isHidden) return
        val grid = spec.raster ?: return
        val pixels = layer.rasterPixels ?: return
        val e = edges() ?: return
        val (c0, c1) = visible(e[0], e[1], grid.columns) ?: return
        val (r0, r1) = visible(e[2], e[3], grid.rows) ?: return
        val w = c1 - c0
        val h = r1 - r0
        val corner = { c: Int, r: Int, second: Boolean -> at(e[0] + (e[1] - e[0]) * c / grid.columns, e[2] + (e[3] - e[2]) * r / grid.rows, second) }
        corner(c0, r0, false)
        corner(c1, r1, true)
        // With a flipped plot, x runs down the screen and the image turns.
        val turned = (lay.coords as? Cartesian)?.flip == true
        val columnsForward = if (turned) buf[3] > buf[1] else buf[2] > buf[0]
        val rowsForward = if (turned) buf[2] > buf[0] else buf[3] > buf[1]
        val outW = if (turned) h else w
        val out = IntArray(w * h)
        for (r in 0 until h) for (c in 0 until w) {
            val a = if (columnsForward) c else w - 1 - c
            val b = if (rowsForward) r else h - 1 - r
            out[if (turned) a * outW + b else b * outW + a] = pixels[(r0 + r) * grid.columns + c0 + c]
        }
        val dest = SceneRect(min(buf[0], buf[2]), min(buf[1], buf[3]), max(buf[0], buf[2]), max(buf[1], buf[3]))
        canvas.add(RasterImage(out, outW, if (turned) w else h, dest, smooth = grid.smooth))
    }

    /** The grid cell under the pointer. Its key is the layer name and the cell index, row times columns plus column. */
    override fun MarkFrame.hit(tester: HitTester, px: Float, py: Float, radius: Float): PlotHit? {
        val grid = spec.raster?.grid ?: return null
        if (isPolar) return null
        val e = edges() ?: return null
        val (u, v) = lay.coords.inverse(px, py, panel) ?: return null
        val fx = (u - e[0]) / (e[1] - e[0])
        val fy = (v - e[2]) / (e[3] - e[2])
        if (u !in 0.0..1.0 || v !in 0.0..1.0 || fx !in 0.0..1.0 || fy !in 0.0..1.0) return null
        val c = (fx * grid.columns).toInt().coerceAtMost(grid.columns - 1)
        val r = (fy * grid.rows).toInt().coerceAtMost(grid.rows - 1)
        val f = NumberFormat.significant(4)
        val xs = layer.x!!.numbers!!
        val ys = layer.y!!.numbers!!
        val x = xs[0] + (xs[1] - xs[0]) * (c + 0.5) / grid.columns
        val y = ys[0] + (ys[1] - ys[0]) * (r + 0.5) / grid.rows
        val value = grid[c, r]
        val i = r * grid.columns + c
        return PlotHit(MarkKey(spec.name, i), i, px, py, 0f, sentence(f.format(x), f.format(y), if (value.isNaN()) "missing" else f.format(value.toDouble())))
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
