/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.mark

import io.github.yuroyami.kiteplot.Aes
import io.github.yuroyami.kiteplot.PositionSpec
import io.github.yuroyami.kiteplot.color.PlotColor
import io.github.yuroyami.kiteplot.coord.Cartesian
import io.github.yuroyami.kiteplot.scene.Fill
import io.github.yuroyami.kiteplot.scene.PathItem
import io.github.yuroyami.kiteplot.scene.ScenePath
import io.github.yuroyami.kiteplot.scene.Stroke

/** The space under a line, down to zero, to its own lower values, or to the area below it in a stack. */
internal object AreaMark : Mark("area") {
    override val colorsByGroup get() = true
    override val morph get() = Morph.Line
    override val fromZero get() = true
    override val hasLastValue get() = true

    override fun MarkFrame.draw(canvas: MarkCanvas) {
        val lower = layer.yMin
        val opacity = if (layer.position is PositionSpec.Stack) 0.85f else 0.3f
        val width = spec.lineWidth ?: (plot.theme.lineWidth * 0.75f)
        val isBand = Aes.YMin in spec.channels && layer.position !is PositionSpec.Stack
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
            val shape = ribbon(run, spec.curve, ::base, top.points)
            canvas.add(PathItem(shape, fill = spec.fade?.let { fading(shape, color.faded(opacity), it) } ?: Fill.Solid(color.faded(opacity))))
            canvas.add(top.build(Stroke(color, width)))
            // A band has two edges that both come from the data. A flat lower edge is a base, as in a ridgeline.
            if (isBand && run.any { lower!![it] != lower[run[0]] }) {
                val bottom = Lines()
                bottom.start()
                curve(DoubleArray(run.size) { u(run[it]) }, DoubleArray(run.size) { base(run[it]) }, spec.curve, bottom.points)
                canvas.add(bottom.build(Stroke(color, width)))
            }
        }
    }

    // From the high side of the shape to its low side, along the y axis of the data.
    private fun MarkFrame.fading(shape: ScenePath, color: PlotColor, to: Float): Fill? {
        val box = shape.bounds() ?: return null
        val coords = lay.coords as? Cartesian ?: return null
        val colors = intArrayOf(color.argb, color.faded(to).argb)
        val offsets = floatArrayOf(0f, 1f)
        val isUp = !plot.y.reversed
        return if (coords.flip) {
            Fill.LinearGradient(if (isUp) box.right else box.left, 0f, if (isUp) box.left else box.right, 0f, offsets, colors)
        } else {
            Fill.LinearGradient(0f, if (isUp) box.top else box.bottom, 0f, if (isUp) box.bottom else box.top, offsets, colors)
        }
    }
}
