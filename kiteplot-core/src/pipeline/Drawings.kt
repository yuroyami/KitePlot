/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.pipeline

import io.github.yuroyami.kiteplot.ExperimentalKitePlotApi
import io.github.yuroyami.kiteplot.coord.Cartesian
import io.github.yuroyami.kiteplot.format.NumberFormat
import io.github.yuroyami.kiteplot.format.Decimal
import io.github.yuroyami.kiteplot.interact.DrawingPoint
import io.github.yuroyami.kiteplot.interact.DrawingTool
import io.github.yuroyami.kiteplot.interact.PlotAction
import io.github.yuroyami.kiteplot.interact.PlotDrawing
import io.github.yuroyami.kiteplot.scene.PolylineBatch
import io.github.yuroyami.kiteplot.scene.SceneItem
import io.github.yuroyami.kiteplot.scene.SceneRect
import io.github.yuroyami.kiteplot.scene.Stroke
import io.github.yuroyami.kiteplot.scene.TextAnchor
import io.github.yuroyami.kiteplot.markupOf
import io.github.yuroyami.kiteplot.text.place
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/** The drawings on one panel: their lines on the scene, and the way between a scene point and data values. */
@OptIn(ExperimentalKitePlotApi::class)
internal class DrawingSpace private constructor(private val plot: BuiltPlot, private val coords: Cartesian, val panel: SceneRect) {
    /** The scene place of [p] as x, y, or null when an axis has no place for it. It can lie outside of the panel. */
    fun sceneOf(p: DrawingPoint): FloatArray? {
        val u = position(plot.x, p.x)
        val v = position(plot.y, p.y)
        if (!u.isFinite() || !v.isFinite()) return null
        return FloatArray(2).also { coords.forward(u, v, panel, it, 0) }
    }

    fun placeAt(x: Float, y: Float): DrawingPoint? {
        val (u, v) = coords.inverse(x, y, panel)
        val px = valueAt(plot.x, u)
        val py = valueAt(plot.y, v)
        return if (px.isFinite() && py.isFinite()) DrawingPoint(px, py) else null
    }

    // On a category axis a value counts the bands from 0, as in a ViewRange.
    private fun position(scale: PositionScale, value: Double): Double {
        if (scale !is PositionScale.Category) return scale.positionOf(value)
        val p = scale.toWindow(value / max(1, scale.band.levels.size))
        return if (scale.reversed) 1.0 - p else p
    }

    private fun valueAt(scale: PositionScale, position: Double): Double {
        if (scale !is PositionScale.Category) return scale.valueAt(position) ?: Double.NaN
        return (scale.window.start + (if (scale.reversed) 1.0 - position else position) * scale.window.span) * max(1, scale.band.levels.size)
    }

    /** The lines of [d], each as x0, y0, x1, y1. A value line goes along the x axis, which is upright on a flipped plot. */
    fun linesOf(d: PlotDrawing): List<FloatArray> = when (d) {
        is PlotDrawing.TrendLine -> {
            val a = sceneOf(d.from)
            val b = sceneOf(d.to)
            if (a == null || b == null) emptyList() else listOf(a + b)
        }
        is PlotDrawing.HorizontalLine -> listOfNotNull(sceneOf(d.at)?.let { across(it, null) })
        is PlotDrawing.Fibonacci -> {
            val start = sceneOf(d.from)
            val end = sceneOf(d.to)
            // The levels start at the earlier end of the move and go on to the end of the plot.
            val first = if (start == null || end == null) null else if (coords.flip) max(start[1], end[1]) else min(start[0], end[0])
            if (first == null) emptyList() else PlotDrawing.Fibonacci.ratios.mapNotNull { r -> sceneOf(DrawingPoint(d.from.x, d.valueAt(r)))?.let { across(it, first) } }
        }
    }

    // Enough digits to tell a thousandth of the axis in view.
    private fun priceDigits(): Int {
        val a = valueAt(plot.y, 0.0)
        val b = valueAt(plot.y, 1.0)
        val span = abs(b - a)
        if (!(span > 0) || !span.isFinite()) return 6
        return (Decimal.floorLog10(max(abs(a), abs(b))) - Decimal.floorLog10(span) + 4).coerceIn(4, 12)
    }

    private fun across(at: FloatArray, from: Float?): FloatArray =
        if (coords.flip) floatArrayOf(at[0], from ?: panel.bottom, at[0], panel.top) else floatArrayOf(from ?: panel.left, at[1], panel.right, at[1])

    /** The drawing at a scene point, and the number of its point there, or -1 for its line. The last drawing is on top. */
    fun hit(drawings: List<PlotDrawing>, x: Float, y: Float, reach: Float): Pair<Int, Int>? {
        for (i in drawings.indices.reversed()) {
            val d = drawings[i]
            if (d !is PlotDrawing.HorizontalLine) {
                val k = d.points.indices.minByOrNull { k -> sceneOf(d.points[k])?.let { hypot(it[0] - x, it[1] - y) } ?: Float.MAX_VALUE }
                val at = k?.let { sceneOf(d.points[it]) }
                if (at != null && hypot(at[0] - x, at[1] - y) <= reach) return i to k
            }
            if (linesOf(d).any { distance(it, x, y) <= reach }) return i to -1
        }
        return null
    }

    fun handles(drawings: List<PlotDrawing>): FloatArray {
        val places = drawings.filter { it !is PlotDrawing.HorizontalLine }.flatMap { d -> d.points.mapNotNull { sceneOf(it) } }
            .filter { it[0] in panel.left..panel.right && it[1] in panel.top..panel.bottom }
        return FloatArray(places.size * 2) { places[it / 2][it % 2] }
    }

    private fun distance(line: FloatArray, x: Float, y: Float): Float {
        val dx = line[2] - line[0]
        val dy = line[3] - line[1]
        val length = dx * dx + dy * dy
        val t = if (length == 0f) 0f else (((x - line[0]) * dx + (y - line[1]) * dy) / length).coerceIn(0f, 1f)
        return hypot(line[0] + t * dx - x, line[1] + t * dy - y)
    }

    fun draw(drawings: List<PlotDrawing>, layout: LayoutEngine): List<SceneItem> {
        val style = plot.theme.typography.dataLabel
        // The color of the text stands out from the marks and from the panel.
        val color = style.color
        val digits = priceDigits()
        val out = ArrayList<SceneItem>()
        for (d in drawings) {
            val lines = linesOf(d)
            for ((i, line) in lines.withIndex()) {
                val isEnd = d !is PlotDrawing.Fibonacci || i == 0 || i == lines.lastIndex
                out += PolylineBatch(line, intArrayOf(0), Stroke(color.withAlpha(if (isEnd) 0.9f else 0.55f), if (d is PlotDrawing.Fibonacci) 1f else 1.5f))
                val text = when (d) {
                    is PlotDrawing.TrendLine -> continue
                    is PlotDrawing.HorizontalLine -> plot.y.text(d.at.y, digits)
                    is PlotDrawing.Fibonacci -> PlotDrawing.Fibonacci.ratios[i].let { "${percent.format(it * 100)}%  ${plot.y.text(d.valueAt(it), digits)}" }
                }
                // Above the end of the line, or left of it on a flipped plot.
                out += if (coords.flip) layout.shaper.place(markupOf(text), line[2] - 3f, line[3] + 3f, style, TextAnchor(TextAnchor.Horizontal.End, TextAnchor.Vertical.Top))
                else layout.shaper.place(markupOf(text), line[2] - 3f, line[3] - 2f, style, TextAnchor(TextAnchor.Horizontal.End, TextAnchor.Vertical.Bottom))
            }
        }
        return out
    }

    companion object {
        private val percent = NumberFormat.significant(3)

        /** Null on a polar plot and in a coordinate system of your own, where a line of a drawing would not be straight. */
        fun of(plot: BuiltPlot, layout: LayoutResult): DrawingSpace? = (layout.coords as? Cartesian)?.let { DrawingSpace(plot, it, layout.panel) }
    }
}

/**
 * A drag that draws, or that moves a drawing. It starts with [PlotFrame.drawingDrag]. Each step gives the action for the view, so a gesture
 * of your own can use it too.
 */
public class DrawingDrag internal constructor(
    private val space: DrawingSpace, private val tool: DrawingTool, private val before: List<PlotDrawing>, private val x0: Float, private val y0: Float, reach: Float,
    // The corner of the panel's cell in a figure.
    private val left: Float = 0f, private val top: Float = 0f,
) {
    private val grabbed = space.hit(before, x0, y0, reach)

    /** The action after the pointer moved to the scene point ([x], [y]), or null when the drag changes nothing. */
    public fun moveTo(x: Float, y: Float): PlotAction? {
        if (tool == DrawingTool.Eraser) return null
        val px = (x - left).coerceIn(space.panel.left, space.panel.right)
        val py = (y - top).coerceIn(space.panel.top, space.panel.bottom)
        if (grabbed == null) {
            val to = space.placeAt(px, py) ?: return null
            val from = space.placeAt(x0, y0) ?: return null
            return PlotAction.SetDrawings(before + when (tool) {
                DrawingTool.TrendLine -> PlotDrawing.TrendLine(from, to)
                DrawingTool.HorizontalLine -> PlotDrawing.HorizontalLine(to)
                else -> PlotDrawing.Fibonacci(from, to)
            })
        }
        val (index, end) = grabbed
        val old = before[index]
        val points = old.points.mapIndexed { k, p ->
            if (k == end) return@mapIndexed space.placeAt(px, py) ?: return null
            if (end >= 0) return@mapIndexed p
            // The whole drawing moves by the same way on the screen.
            val at = space.sceneOf(p) ?: return null
            space.placeAt(at[0] + px - x0, at[1] + py - y0) ?: return null
        }
        return PlotAction.SetDrawings(before.toMutableList().also { it[index] = old.with(points) })
    }

    /** The action when the pointer came up without a move. A tap places a horizontal line, and the eraser takes a drawing away. */
    public fun tap(): PlotAction? = when {
        tool == DrawingTool.Eraser -> grabbed?.let { (index, _) -> PlotAction.SetDrawings(before.filterIndexed { i, _ -> i != index }) }
        tool == DrawingTool.HorizontalLine && grabbed == null -> moveTo(x0 + left, y0 + top)
        else -> null
    }

    /** The action that takes everything back. */
    public fun cancel(): PlotAction = PlotAction.SetDrawings(before)
}
