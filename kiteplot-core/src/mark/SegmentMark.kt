/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.mark

import io.github.yuroyami.kiteplot.LinkShape
import io.github.yuroyami.kiteplot.color.PlotColor
import io.github.yuroyami.kiteplot.scene.PathItem
import io.github.yuroyami.kiteplot.scene.ScenePath
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin

/** A line from the start to the end of each row, straight or curved, with an arrowhead when the spec asks for one. */
internal object SegmentMark : Mark("segment") {
    override val legendKey get() = LegendKey.Line
    override val dashesByLevel get() = true

    /** The straight pieces of one curved link. */
    private const val STEPS = 24

    override fun MarkFrame.draw(canvas: MarkCanvas) {
        val toX = layer.toX ?: return
        val toY = layer.toY ?: return
        val width = spec.lineWidth ?: 1.2f
        // One batch for each dash and color. Without `dashBy` the only level is null.
        val byLevel = LinkedHashMap<String?, ColoredLines>()
        val levels = layer.rows.shapeKeys?.categories
        val heads = LinkedHashMap<PlotColor, ScenePath.Builder>()
        for (i in 0 until layer.n) {
            val u1 = plot.x.positionOf(toX[i])
            val v1 = plot.y.positionOf(toY[i])
            if (!isPlaced(i) || !u1.isFinite() || !v1.isFinite()) continue
            at(u(i), v(i))
            at(u1, v1, second = true)
            val (x0, y0, x1, y1) = buf
            val length = hypot(x1 - x0, y1 - y0)
            if (length < 0.01f) continue
            val color = layer.colorOf(i)
            var endX = x1
            var endY = y1
            if (spec.arrow) {
                // The head is 3 + 2.5 line widths long, and never more than half the arrow.
                val head = min(3f + 2.5f * width, length / 2)
                val ux = (x1 - x0) / length
                val uy = (y1 - y0) / length
                endX -= ux * head
                endY -= uy * head
                val half = head * 0.45f
                heads.getOrPut(color) { ScenePath.Builder() }
                    .moveTo(x1, y1).lineTo(endX - uy * half, endY + ux * half).lineTo(endX + uy * half, endY - ux * half).close()
            }
            val lines = byLevel.getOrPut(levels?.get(i)) { ColoredLines() }
            when (val shape = spec.link) {
                null -> lines[color].segment(x0, y0, endX, endY)
                LinkShape.Arc -> lines[color].arc(x0, y0, x1, y1)
                else -> lines[color].link(x0, y0, x1, y1, sideways = shape == LinkShape.Horizontal)
            }
        }
        for ((level, lines) in byLevel) {
            val dash = if (level == null) spec.dash else plot.markers.dashOf(level)
            lines.build { stroke(it, width, dash) }.forEach { canvas.add(it) }
        }
        for ((color, b) in heads) canvas.add(PathItem(b.build(), fill = color))
    }

    // A half circle over the chord, from the start round to the end.
    private fun Lines.arc(x0: Float, y0: Float, x1: Float, y1: Float) {
        start()
        for (k in 0..STEPS) {
            val a = PI.toFloat() * k / STEPS
            points.add(
                (x0 + x1) / 2 - cos(a) * (x1 - x0) / 2 + sin(a) * (y1 - y0) / 2,
                (y0 + y1) / 2 - cos(a) * (y1 - y0) / 2 - sin(a) * (x1 - x0) / 2,
            )
        }
    }

    // A cubic curve with both control points at the middle of the main axis.
    private fun Lines.link(x0: Float, y0: Float, x1: Float, y1: Float, sideways: Boolean) {
        val c1x = if (sideways) (x0 + x1) / 2 else x0
        val c1y = if (sideways) y0 else (y0 + y1) / 2
        val c2x = if (sideways) (x0 + x1) / 2 else x1
        val c2y = if (sideways) y1 else (y0 + y1) / 2
        start()
        for (k in 0..STEPS) {
            val t = k.toFloat() / STEPS
            val m = 1 - t
            points.add(
                m * m * m * x0 + 3 * m * m * t * c1x + 3 * m * t * t * c2x + t * t * t * x1,
                m * m * m * y0 + 3 * m * m * t * c1y + 3 * m * t * t * c2y + t * t * t * y1,
            )
        }
    }
}
