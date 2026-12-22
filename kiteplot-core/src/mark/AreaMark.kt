/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.mark

import io.github.yuroyami.kiteplot.PositionSpec
import io.github.yuroyami.kiteplot.scene.PathItem
import io.github.yuroyami.kiteplot.scene.Stroke

/** The space under a line, down to zero, to its own lower values, or to the area below it in a stack. */
internal object AreaMark : Mark("area") {
    override val morph get() = Morph.Line
    override val fromZero get() = true
    override val hasLastValue get() = true

    override fun MarkFrame.draw(canvas: MarkCanvas) {
        val lower = layer.yMin
        val opacity = if (layer.position is PositionSpec.Stack) 0.85f else 0.3f
        val width = spec.lineWidth ?: (plot.theme.lineWidth * 0.75f)
        fun base(i: Int): Double {
            val v = if (lower == null) baseline else edge(lower[i])
            // A radius below zero would come out on the other side of the center.
            return if (isPolar) v.coerceIn(0.0, 1.0) else v
        }
        for (rows in groups) for (run in runs(rows) { isPlaced(it) && lower?.get(it)?.isNaN() != true }) {
            rowAnchors(canvas, run, width)
            if (run.size < 2) continue
            val color = layer.colorOf(run[0])
            val top = Lines()
            top.start()
            curve(DoubleArray(run.size) { u(run[it]) }, DoubleArray(run.size) { v(run[it]) }, spec.curve, top.points)
            canvas.add(PathItem(ribbon(run, spec.curve, ::base, top.points), fill = color.faded(opacity)))
            canvas.add(top.build(Stroke(color, width)))
        }
    }
}
