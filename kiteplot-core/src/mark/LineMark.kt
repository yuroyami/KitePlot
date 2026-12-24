/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.mark

import io.github.yuroyami.kiteplot.Curve
import io.github.yuroyami.kiteplot.coord.Cartesian
import io.github.yuroyami.kiteplot.lod.M4
import io.github.yuroyami.kiteplot.scene.LineCap
import io.github.yuroyami.kiteplot.scene.LineJoin
import io.github.yuroyami.kiteplot.scene.PathItem
import io.github.yuroyami.kiteplot.scene.Stroke
import io.github.yuroyami.kiteplot.scene.TextStyle
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor

/** A line through the rows of each group, with a band when the rows have an interval. */
internal object LineMark : ConnectedMark("line") {
    override val hasLastValue get() = true

    override fun MarkFrame.draw(canvas: MarkCanvas) {
        bands(canvas)
        lines(canvas, closed = isRadar, anchors = true)
    }

    override fun MarkFrame.text(i: Int): String = sentence(groupText(i), levelText(i), xText(i), yText(i), bandText(i))

    // The band from yMin to yMax under each group, as for the confidence band of a fit.
    private fun MarkFrame.bands(canvas: MarkCanvas) {
        val lower = layer.yMin ?: return
        val upper = layer.yMax ?: return
        for (rows in groups) for (run in runs(rows) { u(it).isFinite() && lower[it].isFinite() && upper[it].isFinite() }) {
            if (run.size < 2) continue
            val top = FloatList(run.size * 2)
            curve(DoubleArray(run.size) { u(run[it]) }, DoubleArray(run.size) { edge(upper[run[it]]) }, spec.curve, top)
            canvas.add(PathItem(ribbon(run, spec.curve, { edge(lower[it]) }, top), fill = layer.colorOf(run[0]).faded(0.2f)))
        }
    }
}

/** The line of a function. Its rows are samples, so they are no marks of their own. */
internal object FunctionMark : ConnectedMark("line") {
    override val hasRows get() = false

    override fun MarkFrame.draw(canvas: MarkCanvas) = lines(canvas, closed = false, anchors = false)
}

/** Makes each data row of a line or an area an anchor, so screen readers and keyboards can reach its values. */
internal fun MarkFrame.rowAnchors(canvas: MarkCanvas, rows: IntArray, width: Float) {
    for (i in rows) {
        val u = u(i)
        val v = v(i)
        if (u !in 0.0..1.0 || v !in 0.0..1.0) continue
        at(u, v)
        canvas.pointAnchor(this, i, buf[0], buf[1], width + 3f)
    }
}

/** What lines and functions share. */
internal abstract class ConnectedMark(title: String) : Mark(title) {
    override val colorsByGroup get() = true
    override val legendKey get() = LegendKey.Line
    override val morph get() = Morph.Line

    protected fun MarkFrame.lines(canvas: MarkCanvas, closed: Boolean, anchors: Boolean) {
        val width = spec.lineWidth ?: plot.theme.lineWidth
        val labels = if (spec.lineLabels) LineLabels(canvas.text, panel) else null
        for (rows in reduced(canvas)?.let { listOf(it) } ?: groups) {
            val lines = Lines()
            for (run in runs(rows) { isPlaced(it) }) {
                if (run.size < 2) continue
                lines.start()
                val path = if (closed && run.size >= 3 && run.size == rows.size) run + run[0] else run
                if (spec.curve == Curve.Linear && lay.coords is Cartesian) {
                    lines.points.reserve(path.size * 2)
                    for (i in path) { at(u(i), v(i)); lines.points.add(buf[0], buf[1]) }
                } else {
                    curve(DoubleArray(path.size) { u(path[it]) }, DoubleArray(path.size) { v(path[it]) }, spec.curve, lines.points)
                }
            }
            if (anchors) rowAnchors(canvas, rows, width)
            if (lines.isEmpty) continue
            val color = layer.colorOf(rows[0])
            val dashLevel = layer.rows.shapeKeys?.categories?.get(rows[0])
            val dash = if (dashLevel == null) spec.dash else plot.markers.dashOf(dashLevel)
            val level = layer.colorKeys?.numbers?.getOrNull(rows[0])
            val drawn = if (labels != null && level != null && level.isFinite()) {
                val style = plot.theme.typography.tickLabel.let { TextStyle(it.size * 0.9f, color, it.weight, it.family) }
                labels.cut(lines, plot.colorText(level, 3), style)
            } else {
                lines
            }
            if (!drawn.isEmpty) canvas.add(drawn.build(Stroke(color, width, dash = dash, join = LineJoin.Round, cap = LineCap.Round)))
        }
        // Labels draw over all lines of the layer.
        labels?.runs?.forEach { canvas.add(it) }
    }

    // The rows of a long sorted line after M4, with columns on the output pixel columns. Null draws all rows.
    private fun MarkFrame.reduced(canvas: MarkCanvas): IntArray? {
        val coords = lay.coords as? Cartesian ?: return null
        val x = layer.x ?: return null
        if (layer.n <= canvas.lodThreshold || layer.groupCount > 1 || plot.x.reversed || !layer.sortedX) return null
        val index = layer.lodIndex ?: return null
        // Screen pixel s = scale × (a + b × u). Column edges sit where s is a whole number.
        val scale = canvas.pixelScale.toDouble() * COLUMNS_PER_PIXEL
        val a = if (coords.flip) panel.bottom.toDouble() else panel.left.toDouble()
        val b = if (coords.flip) -panel.height.toDouble() else panel.width.toDouble()
        val firstPixel = if (b > 0) floor(scale * a) + 1 else ceil(scale * a) - 1
        return M4.select(layer.n, { i -> plot.x.position(x, i) }, index, (firstPixel / scale - a) / b, 1.0 / (scale * abs(b)))
    }

    private companion object {
        // One M4 column per pixel is exact only for thin lines with no antialiasing. With four, an antialiased
        // stroke differs from the full line by less than one pixel, measured in the raster tests.
        const val COLUMNS_PER_PIXEL = 4
    }
}
