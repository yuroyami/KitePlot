/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.mark

import io.github.yuroyami.kiteplot.PositionSpec
import io.github.yuroyami.kiteplot.StatSpec
import io.github.yuroyami.kiteplot.color.PlotColor
import io.github.yuroyami.kiteplot.coord.Cartesian
import io.github.yuroyami.kiteplot.pipeline.PositionScale
import io.github.yuroyami.kiteplot.scene.PathItem
import io.github.yuroyami.kiteplot.scene.ScenePath
import io.github.yuroyami.kiteplot.stat.BoxStats
import kotlin.math.max
import kotlin.math.min

/** A box from the first to the third quartile, a median line, whiskers with caps, and a dot for each outlier. */
internal object BoxPlotMark : BoxMark("box") {
    override val inSharedTooltip get() = false
    override fun defaultPosition(stat: StatSpec): PositionSpec = PositionSpec.Dodge(0.1f)

    override fun MarkFrame.box(i: Int, out: FloatArray): Boolean {
        val b = layer.boxes?.get(i) ?: return false
        if (isPolar || isHidden(i) || !b.median.isFinite() || plot.x !is PositionScale.Category || !slots.find(i)) return false
        // A box takes 60% of its band. Side by side, it takes nearly all of its slot.
        val inset = (slots.end - slots.start) * (if (slots.dodged) 0.05 else 0.2)
        val u0 = slots.start + inset
        val u1 = slots.end - inset
        if (max(u0, u1) < 0.0 || min(u0, u1) > 1.0) return false
        box(u0, edge(b.q1), u1, edge(b.q3), out)
        return true
    }

    override fun MarkFrame.draw(canvas: MarkCanvas) {
        // The parts of all boxes of one color make one batch each.
        for ((color, rows) in (0 until layer.n).groupBy { layer.colorOf(it) }) boxes(canvas, rows, color)
    }

    private fun MarkFrame.boxes(canvas: MarkCanvas, rows: List<Int>, color: PlotColor) {
        val notched = (spec.stat as? StatSpec.Box)?.notch == true
        val fill = color.faded(0.3f)
        val rects = Rects()
        val notches = ScenePath.Builder()
        val lines = Lines()
        val medians = Lines()
        val dots = Dots()
        val b = FloatArray(4)
        for (i in rows) {
            if (!box(i, b)) continue
            val s = layer.boxes!![i]
            val (l, t, r, bt) = b
            val across = (slots.start + slots.end) / 2
            // The scene point of a value on the center line of the box. With a flipped plot the box lies on its side.
            fun center(value: Double): Pair<Float, Float> { at(across, edge(value)); return buf[0] to buf[1] }
            val flip = (lay.coords as? Cartesian)?.flip == true
            fun cross(value: Double, half: Float, into: Lines) {
                val (x, y) = center(value)
                if (flip) into.segment(x, y - half, x, y + half) else into.segment(x - half, y, x + half, y)
            }
            val half = (if (flip) bt - t else r - l) / 2
            var medianHalf = half
            if (notched) {
                medianHalf = half / 2
                val outline = notch(s, b, half, flip) { center(it) }
                lines.through(*outline)
                notches.moveTo(outline[0], outline[1])
                for (k in 2 until outline.size step 2) notches.lineTo(outline[k], outline[k + 1])
                notches.close()
            } else {
                rects.add(b, fill)
                lines.through(l, t, r, t, r, bt, l, bt, l, t)
            }
            for ((from, to) in listOf(s.q3 to s.high, s.q1 to s.low)) {
                val (x0, y0) = center(from)
                val (x1, y1) = center(to)
                lines.segment(x0, y0, x1, y1)
                cross(to, half / 2, lines)
            }
            cross(s.median, medianHalf, medians)
            for (o in s.outliers) if (plot.y.positionOf(o).isFinite()) center(o).let { (x, y) -> dots.add(x, y, plot.theme.pointSize * 0.7f, color) }
            canvas.anchor(this, i, "bar", b)
        }
        if (lines.isEmpty) return
        val width = spec.lineWidth ?: 1.2f
        canvas.add(if (notched) PathItem(notches.build(), fill = fill) else rects.build())
        canvas.add(lines.build(stroke(color, width)))
        canvas.add(medians.build(stroke(color, width * 2f)))
        if (!dots.isEmpty) canvas.add(dots.build())
    }

    // The outline of a notched box: in from each side by a quarter of the box width at the median.
    private fun notch(s: BoxStats, b: FloatArray, half: Float, flip: Boolean, center: (Double) -> Pair<Float, Float>): FloatArray {
        val (l, t, r, bt) = b
        val ends = listOf(s.notchHigh.coerceAtMost(s.q3), s.notchLow.coerceAtLeast(s.q1)).map { center(it) }
        val (mx, my) = center(s.median)
        val waist = half / 2
        return if (flip) {
            val a = min(ends[0].first, ends[1].first)
            val z = max(ends[0].first, ends[1].first)
            floatArrayOf(l, t, a, t, mx, my - waist, z, t, r, t, r, bt, z, bt, mx, my + waist, a, bt, l, bt, l, t)
        } else {
            val a = min(ends[0].second, ends[1].second)
            val z = max(ends[0].second, ends[1].second)
            floatArrayOf(l, t, r, t, r, a, mx + waist, my, r, z, r, bt, l, bt, l, z, mx - waist, my, l, a, l, t)
        }
    }

    override fun MarkFrame.text(i: Int): String = boxText(i)
}

/** The five numbers of a box in words. */
internal fun MarkFrame.boxText(i: Int): String {
    val b = layer.boxes!![i]
    val y = plot.y
    val outliers = if (b.outliers.isEmpty()) "" else "${b.outliers.size} outlier" + (if (b.outliers.size > 1) "s" else "")
    return sentence(
        groupText(i), xText(i), "median ${y.text(b.median)}", "quartiles ${y.text(b.q1)} to ${y.text(b.q3)}",
        "whiskers ${y.text(b.low)} to ${y.text(b.high)}", outliers,
    )
}
