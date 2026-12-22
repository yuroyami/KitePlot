/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.mark

import io.github.yuroyami.kiteplot.PositionSpec
import io.github.yuroyami.kiteplot.StatSpec
import io.github.yuroyami.kiteplot.color.PlotColor
import io.github.yuroyami.kiteplot.pipeline.PositionScale
import io.github.yuroyami.kiteplot.scene.PathItem
import io.github.yuroyami.kiteplot.scene.ScenePath
import kotlin.math.abs

/** The density of each category as a mirrored shape. A bar spans the quartiles and a dot marks the median. */
internal object ViolinMark : BoxMark("violin") {
    override val inSharedTooltip get() = false
    override fun defaultPosition(stat: StatSpec): PositionSpec = PositionSpec.Dodge(0.1f)

    // The half width at the highest density, or null when the row is not drawn. The slot of the row is set too.
    private fun MarkFrame.halfWidth(i: Int): Double? {
        val (values, density) = layer.violins?.get(i) ?: return null
        if (isPolar || isHidden(i) || plot.x !is PositionScale.Category || values.isEmpty() || density.max() <= 0.0 || !slots.find(i)) return null
        if ((slots.start + slots.end) / 2 !in 0.0..1.0) return null
        // A violin takes 80% of its band. Side by side, it takes nearly all of its slot.
        return abs(slots.end - slots.start) * (if (slots.dodged) 0.48 else 0.4)
    }

    override fun MarkFrame.box(i: Int, out: FloatArray): Boolean {
        val half = halfWidth(i) ?: return false
        val values = layer.violins!![i].first
        val center = (slots.start + slots.end) / 2
        box(center - half, edge(values.first()), center + half, edge(values.last()), out)
        return true
    }

    override fun MarkFrame.draw(canvas: MarkCanvas) {
        val bars = ColoredLines()
        val dots = Dots()
        val b = FloatArray(4)
        for (i in 0 until layer.n) {
            val half = halfWidth(i) ?: continue
            val (values, density) = layer.violins!![i]
            val center = (slots.start + slots.end) / 2
            val color = layer.colorOf(i)
            val peak = density.max()
            val path = ScenePath.Builder()
            for (k in values.indices) {
                at(center + half * density[k] / peak, edge(values[k]))
                if (k == 0) path.moveTo(buf[0], buf[1]) else path.lineTo(buf[0], buf[1])
            }
            for (k in values.indices.reversed()) {
                at(center - half * density[k] / peak, edge(values[k]))
                path.lineTo(buf[0], buf[1])
            }
            canvas.add(PathItem(path.close().build(), fill = color.faded(0.35f), stroke = stroke(color, spec.lineWidth ?: 1.2f)))
            val s = layer.boxes!![i]
            at(center, edge(s.q1))
            at(center, edge(s.q3), second = true)
            bars[color].segment(buf[0], buf[1], buf[2], buf[3])
            at(center, edge(s.median))
            dots.add(buf[0], buf[1], plot.theme.pointSize * 0.6f, PlotColor.White)
            if (box(i, b)) canvas.anchor(this, i, "bar", b)
        }
        bars.build { stroke(it, 4f) }.forEach { canvas.add(it) }
        if (!dots.isEmpty) canvas.add(dots.build())
    }

    override fun MarkFrame.text(i: Int): String = boxText(i)
}
