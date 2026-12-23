/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.mark

import io.github.yuroyami.kiteplot.coord.Cartesian

/** An error bar: a whisker over the interval of each row with a cap at both ends, and a dot at its value. */
internal object RangeMark : Mark("error bar") {
    override val legendKey get() = LegendKey.Dot
    override val padsX get() = true

    override fun MarkFrame.draw(canvas: MarkCanvas) {
        if (isPolar) return
        val cap = spec.capWidth
        val flip = (lay.coords as? Cartesian)?.flip == true
        val bars = ColoredLines()
        val dots = Dots()
        for (i in 0 until layer.n) {
            val u = if (isHidden(i)) Double.NaN else slots.center(i)
            if (u !in 0.0..1.0) continue
            val lo = layer.yMin?.get(i)
            val hi = layer.yMax?.get(i)
            if (lo != null && hi != null && lo.isFinite() && hi.isFinite()) {
                at(u, edge(lo))
                at(u, edge(hi), second = true)
                val lines = bars[layer.colorOf(i)]
                lines.segment(buf[0], buf[1], buf[2], buf[3])
                if (cap > 0f) for (e in intArrayOf(0, 2)) {
                    if (flip) lines.segment(buf[e], buf[e + 1] - cap, buf[e], buf[e + 1] + cap) else lines.segment(buf[e] - cap, buf[e + 1], buf[e] + cap, buf[e + 1])
                }
            }
            val v = v(i)
            if (!v.isFinite()) continue
            at(u, v)
            dots.add(buf[0], buf[1], plot.theme.pointSize, layer.colorOf(i))
            canvas.pointAnchor(this, i, buf[0], buf[1], plot.theme.pointSize + 3f)
        }
        bars.build { stroke(it, spec.lineWidth ?: plot.theme.lineWidth) }.forEach { canvas.add(it) }
        if (!dots.isEmpty) canvas.add(dots.build())
    }

    override fun MarkFrame.text(i: Int): String = sentence(groupText(i), xText(i), yText(i), bandText(i))
}
