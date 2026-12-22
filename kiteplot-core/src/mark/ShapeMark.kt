/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.mark

import io.github.yuroyami.kiteplot.PlotShape
import io.github.yuroyami.kiteplot.color.PlotColor
import io.github.yuroyami.kiteplot.pipeline.HitTester
import io.github.yuroyami.kiteplot.pipeline.PlotHit
import io.github.yuroyami.kiteplot.scene.PathItem
import io.github.yuroyami.kiteplot.scene.ScenePath
import io.github.yuroyami.kiteplot.scene.TextAnchor
import io.github.yuroyami.kiteplot.scene.TextStyle
import kotlin.math.abs
import kotlin.math.hypot

/** One filled shape with holes for each row. The x and y of a row are the lower left corner of its shape. */
internal object ShapeMark : Mark("shape") {
    override val inSharedTooltip get() = false
    override val hasTrend get() = false

    // Two shapes have no points in common, so a changed plot fades.
    override val morph get() = Morph.Fade

    override fun MarkFrame.draw(canvas: MarkCanvas) {
        val shapes = spec.shapes ?: return
        val width = spec.lineWidth ?: 0.6f
        val outline = if (width > 0f) stroke(plot.theme.background, width) else null
        val b = FloatArray(4)
        for (i in 0 until layer.n) {
            if (!bounds(i, b) || b[2] < panel.left || b[0] > panel.right || b[3] < panel.top || b[1] > panel.bottom) continue
            val path = ScenePath.Builder()
            val shape = shapes[i]
            var drawn = false
            for ((p, part) in shape.parts.withIndex()) for ((r, ring) in part.withIndex()) drawn = ring(path, ring, shape.turned[p][r]) || drawn
            if (drawn) canvas.add(PathItem(path.build(), fill = layer.colorOf(i), stroke = outline))
            val lines = lines(shape)
            if (lines != null) canvas.add(PathItem(lines, stroke = stroke(layer.colorOf(i), spec.lineWidth ?: plot.theme.lineWidth)))
            if (!drawn && lines == null) continue
            canvas.anchor(this, i, "shape", b)
        }
        // After all shapes, so no neighbor covers a label.
        if (spec.lineLabels) for (i in 0 until layer.n) if (bounds(i, b)) label(canvas, i, b)
    }

    private fun MarkFrame.label(canvas: MarkCanvas, i: Int, b: FloatArray) {
        val text = layer.labels?.get(i)?.takeIf { it.isNotEmpty() } ?: return
        val fill = layer.colorOf(i)
        val base = plot.theme.typography.dataLabel
        val light = if (fill.alpha < 128) plot.theme.isDark else fill.toOklab().l < 0.62
        val style = TextStyle(base.size, if (light) PlotColor.White else PlotColor.Black, base.weight, base.family)
        val shape = spec.shapes!![i]
        var x = (b[0] + b[2]) / 2
        var y = (b[1] + b[3]) / 2
        if (shape.labelX != null && shape.labelY != null) {
            at(plot.x.edgeOf(shape.labelX), edge(shape.labelY))
            x = buf[0]
            y = buf[1]
        }
        val w = canvas.text.w(text, style) / 2 + 2f
        val h = base.size * 0.6f
        val fits = holds(i, x, y) && holds(i, x - w, y - h) && holds(i, x + w, y - h) && holds(i, x - w, y + h) && holds(i, x + w, y + h)
        if (fits && x - w >= panel.left && x + w <= panel.right) canvas.add(canvas.text.place(text, x, y, style, TextAnchor.Center))
    }

    private fun MarkFrame.lines(shape: PlotShape): ScenePath? {
        val path = ScenePath.Builder()
        var isEmpty = true
        for (line in shape.lines) {
            if (line.size < 4) continue
            isEmpty = false
            for (i in line.indices step 2) {
                at(plot.x.edgeOf(line[i]), edge(line[i + 1]))
                if (i == 0) path.moveTo(buf[0], buf[1]) else path.lineTo(buf[0], buf[1])
            }
        }
        return if (isEmpty) null else path.build()
    }

    // Adds a ring without the points that sit closer together than the screen can show. False when it has no area left.
    private fun MarkFrame.ring(path: ScenePath.Builder, ring: DoubleArray, turned: Boolean): Boolean {
        if (ring.size < 6) return false
        var x = 0f
        var y = 0f
        val n = ring.size / 2
        for (k in 0 until n) {
            val i = 2 * if (turned) n - 1 - k else k
            at(plot.x.edgeOf(ring[i]), edge(ring[i + 1]))
            when {
                k == 0 -> path.moveTo(buf[0], buf[1])
                abs(buf[0] - x) + abs(buf[1] - y) < 0.2f -> continue
                else -> path.lineTo(buf[0], buf[1])
            }
            x = buf[0]
            y = buf[1]
        }
        path.close()
        return true
    }

    /** Writes the box around the shape of row [i] into [out]. */
    private fun MarkFrame.bounds(i: Int, out: FloatArray): Boolean {
        val shape = spec.shapes?.getOrNull(i) ?: return false
        if (isHidden(i) || shape.left.isNaN()) return false
        box(plot.x.edgeOf(shape.left), edge(shape.bottom), plot.x.edgeOf(shape.right), edge(shape.top), out)
        return true
    }

    override fun MarkFrame.middle(i: Int): Boolean {
        val b = FloatArray(4)
        if (!bounds(i, b)) return false
        buf[0] = (b[0] + b[2]) / 2
        buf[1] = (b[1] + b[3]) / 2
        return true
    }

    override fun MarkFrame.hit(tester: HitTester, px: Float, py: Float, radius: Float): PlotHit? {
        val b = FloatArray(4)
        // The last shape that holds the point is the one drawn on top.
        for (i in layer.n - 1 downTo 0) {
            tester.countRow()
            if (!bounds(i, b) || px < b[0] - radius || px > b[2] + radius || py < b[1] - radius || py > b[3] + radius) continue
            val distance = lineDistance(i, px, py)
            if (distance < radius) return PlotHit(layer.markKey(i), i, px, py, distance, describe(i))
            if (px >= b[0] && px <= b[2] && py >= b[1] && py <= b[3] && holds(i, px, py)) {
                // As far as a hit can be, so a symbol on top of a region wins over the region.
                return PlotHit(layer.markKey(i), i, px, py, radius, describe(i))
            }
        }
        return null
    }

    // The distance from a point to the nearest line of row i.
    private fun MarkFrame.lineDistance(i: Int, px: Float, py: Float): Float {
        var best = Float.MAX_VALUE
        for (line in spec.shapes!![i].lines) {
            var x0 = 0f
            var y0 = 0f
            for (k in line.indices step 2) {
                at(plot.x.edgeOf(line[k]), edge(line[k + 1]))
                val x1 = buf[0]
                val y1 = buf[1]
                if (k > 0) {
                    val dx = x1 - x0
                    val dy = y1 - y0
                    val length = dx * dx + dy * dy
                    val t = if (length == 0f) 0f else (((px - x0) * dx + (py - y0) * dy) / length).coerceIn(0f, 1f)
                    best = minOf(best, hypot(x0 + t * dx - px, y0 + t * dy - py))
                }
                x0 = x1
                y0 = y1
            }
        }
        return best
    }

    // True inside an outline and outside its holes: a line to the right then crosses the rings of the part an odd number of times.
    private fun MarkFrame.holds(i: Int, px: Float, py: Float): Boolean = spec.shapes!![i].parts.any { part ->
        var inside = false
        for (ring in part) {
            if (ring.size < 6) continue
            at(plot.x.edgeOf(ring[ring.size - 2]), edge(ring[ring.size - 1]))
            var x0 = buf[0]
            var y0 = buf[1]
            for (k in ring.indices step 2) {
                at(plot.x.edgeOf(ring[k]), edge(ring[k + 1]))
                val x1 = buf[0]
                val y1 = buf[1]
                if ((y0 > py) != (y1 > py) && px < (x1 - x0) * (py - y0) / (y1 - y0) + x0) inside = !inside
                x0 = x1
                y0 = y1
            }
        }
        inside
    }

    override fun MarkFrame.text(i: Int): String = sentence(layer.labels?.get(i).orEmpty(), groupText(i), cellValue(i))
}
