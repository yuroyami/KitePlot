/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.pipeline

import io.github.yuroyami.kiteplot.coord.Coordinates
import io.github.yuroyami.kiteplot.mark.Lines
import io.github.yuroyami.kiteplot.scene.ScenePath
import io.github.yuroyami.kiteplot.scene.SceneItem
import io.github.yuroyami.kiteplot.scene.SceneRect
import io.github.yuroyami.kiteplot.scene.TextAnchor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/** The grid and the labels of a plot whose coordinates bend them. */
internal interface BentAxes {
    fun grid(panel: SceneRect, out: MutableList<SceneItem>)

    /** The labels, inside a plot of [width] by [height]. */
    fun texts(panel: SceneRect, width: Float, height: Float, out: MutableList<SceneItem>)
}

/**
 * The grid lines of a coordinate system that a user wrote, each along its curve. The labels of x stand along the line where y is
 * lowest, and those of y along the line where x is lowest, on the outer side of it.
 */
internal class WarpedAxes(plot: BuiltPlot, private val coords: Coordinates, private val text: LayoutEngine, private val showLabels: Boolean) : BentAxes {
    private val theme = plot.theme
    private val style = theme.typography.tickLabel
    private val x = plot.x
    private val y = plot.y
    private val xSpec = plot.spec.x
    private val ySpec = plot.spec.y
    private val buf = FloatArray(4)

    private fun xTicks(panel: SceneRect) = x.ticks(xSpec.ticks, panel.width, true)
    private fun yTicks(panel: SceneRect) = y.ticks(ySpec.ticks, panel.height, false)

    /** The part of [area] that leaves room for the labels on each side. */
    fun panel(area: SceneRect): SceneRect {
        if (!showLabels) return area
        val wide = max(
            if (ySpec.visible) yTicks(area).labels.maxOfOrNull { text.w(it, style) } ?: 0f else 0f,
            if (xSpec.visible) xTicks(area).labels.maxOfOrNull { text.w(it, style) / 2 } ?: 0f else 0f,
        )
        val side = min(wide + GAP, area.width / 4)
        val end = min(text.h("0", style) + GAP, area.height / 4)
        return SceneRect(area.left + side, area.top + end, area.right - side, area.bottom - end)
    }

    override fun grid(panel: SceneRect, out: MutableList<SceneItem>) {
        val g = theme.gridMajor
        if (!g.visible) return
        val lines = Lines()
        fun add(u0: Double, v0: Double, u1: Double, v1: Double) {
            coords.forward(u0, v0, panel, buf, 0)
            lines.start()
            lines.points.add(buf[0], buf[1])
            // A line that ends near its start, such as a ring, would pass for a point in one piece.
            for (k in 0 until PIECES) {
                val a = k.toDouble() / PIECES
                val b = (k + 1.0) / PIECES
                coords.line(u0 + (u1 - u0) * a, v0 + (v1 - v0) * a, u0 + (u1 - u0) * b, v0 + (v1 - v0) * b, panel, Coordinates.DEFAULT_TOLERANCE) { px, py ->
                    lines.points.add(px, py)
                }
            }
        }
        if (xSpec.hasGrid) for (u in xTicks(panel).positions) add(u, 0.0, u, 1.0)
        if (ySpec.hasGrid) for (v in yTicks(panel).positions) add(0.0, v, 1.0, v)
        if (!lines.isEmpty) out += lines.build(stroke(g, g.color))
    }

    override fun texts(panel: SceneRect, width: Float, height: Float, out: MutableList<SceneItem>) {
        if (!showLabels) return
        if (xSpec.visible) xTicks(panel).let { t -> for (i in t.positions.indices) label(t.labels[i], t.positions[i], 0.0, 0.0, STEP, panel, width, height, out) }
        if (ySpec.visible) yTicks(panel).let { t -> for (i in t.positions.indices) label(t.labels[i], 0.0, t.positions[i], STEP, 0.0, panel, width, height, out) }
    }

    // A label beside the edge point at (u, v), on the side away from the point that is (du, dv) further in.
    private fun label(name: String, u: Double, v: Double, du: Double, dv: Double, panel: SceneRect, width: Float, height: Float, out: MutableList<SceneItem>) {
        coords.forward(u, v, panel, buf, 0)
        coords.forward(u + du, v + dv, panel, buf, 2)
        val length = hypot(buf[2] - buf[0], buf[3] - buf[1])
        if (!length.isFinite() || !buf[0].isFinite() || !buf[1].isFinite()) return
        val dx = if (length < 1e-6f) 0f else (buf[0] - buf[2]) / length
        val dy = if (length < 1e-6f) 1f else (buf[1] - buf[3]) / length
        val w = text.w(name, style)
        val h = text.h(name, style)
        val cx = (buf[0] + dx * (GAP + w / 2)).coerceIn(w / 2, max(w / 2, width - w / 2))
        val cy = (buf[1] + dy * (GAP + h / 2)).coerceIn(h / 2, max(h / 2, height - h / 2))
        out += text.place(name, cx, cy, style, TextAnchor(TextAnchor.Horizontal.Center, TextAnchor.Vertical.Middle))
    }

    companion object {
        /** The space between the grid and a label. */
        private const val GAP = 6f
        private const val PIECES = 8

        /** How far the point lies that tells which side is the inner one. */
        private const val STEP = 0.02

        /** The outline of all points that [coords] can show in [panel], to clip marks to. */
        fun outline(coords: Coordinates, panel: SceneRect): ScenePath = ScenePath.build {
            val at = FloatArray(2)
            coords.forward(0.0, 0.0, panel, at, 0)
            moveTo(at[0], at[1])
            val corners = doubleArrayOf(0.0, 0.0, 1.0, 0.0, 1.0, 1.0, 0.0, 1.0, 0.0, 0.0)
            for (c in 0 until 4) for (k in 0 until PIECES) {
                fun mix(from: Double, to: Double, i: Int) = from + (to - from) * i / PIECES
                val (u0, v0) = corners[c * 2] to corners[c * 2 + 1]
                val (u1, v1) = corners[c * 2 + 2] to corners[c * 2 + 3]
                coords.line(mix(u0, u1, k), mix(v0, v1, k), mix(u0, u1, k + 1), mix(v0, v1, k + 1), panel, Coordinates.DEFAULT_TOLERANCE) { x, y -> lineTo(x, y) }
            }
            close()
        }
    }
}
