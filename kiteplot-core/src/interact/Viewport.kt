/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.interact

import kotlin.math.max
import kotlin.math.min

/**
 * The visible part of a plot as fractions of its full x and y axes on screen, which gestures work in: 0 is the
 * left or bottom edge of the unzoomed plot, 1 the right or top edge.
 */
internal class Viewport(val xStart: Double = 0.0, val xEnd: Double = 1.0, val yStart: Double = 0.0, val yEnd: Double = 1.0) {
    val xSpan: Double get() = xEnd - xStart
    val ySpan: Double get() = yEnd - yStart

    /** The viewport after a zoom or a pan, kept inside [rules]. Here the x of [rules] is the horizontal axis. */
    fun after(action: PlotAction, rules: ViewRules): Viewport = when (action) {
        is PlotAction.PanBy -> pan(action, rules)
        is PlotAction.ZoomAt -> zoom(action, rules)
        is PlotAction.ZoomToBox -> box(action, rules)
        else -> this
    }.inside(rules)

    private fun xOn(rules: ViewRules) = rules.axes != ZoomAxes.Y
    private fun yOn(rules: ViewRules) = rules.axes != ZoomAxes.X

    private fun pan(a: PlotAction.PanBy, rules: ViewRules): Viewport {
        // Content follows the finger: a drag to the right shows what was on the left.
        val dx = if (xOn(rules)) -a.dx * xSpan else 0.0
        val dy = if (yOn(rules)) a.dy * ySpan else 0.0
        return Viewport(xStart + dx, xEnd + dx, yStart + dy, yEnd + dy)
    }

    private fun zoom(a: PlotAction.ZoomAt, rules: ViewRules): Viewport {
        require(a.factor > 0.0) { "a zoom factor must be positive, got ${a.factor}" }
        // [focus] is the share of the panel, from the low end, that stays in place.
        fun around(start: Double, span: Double, focus: Double): Pair<Double, Double> {
            val next = clampSpan(span / a.factor, rules)
            val s = start + focus * span - focus * next
            return s to s + next
        }
        val (x0, x1) = if (xOn(rules)) around(xStart, xSpan, a.focusX) else xStart to xEnd
        val (y0, y1) = if (yOn(rules)) around(yStart, ySpan, 1.0 - a.focusY) else yStart to yEnd
        return Viewport(x0, x1, y0, y1)
    }

    private fun box(a: PlotAction.ZoomToBox, rules: ViewRules): Viewport {
        // [low] and [high] are shares of the panel, from the low end.
        fun cut(start: Double, span: Double, low: Double, high: Double): Pair<Double, Double> {
            val next = clampSpan((high - low) * span, rules)
            val s = start + (low + high) / 2 * span - next / 2
            return s to s + next
        }
        val (x0, x1) = if (xOn(rules)) cut(xStart, xSpan, min(a.left, a.right), max(a.left, a.right)) else xStart to xEnd
        val (y0, y1) = if (yOn(rules)) cut(yStart, ySpan, 1.0 - max(a.top, a.bottom), 1.0 - min(a.top, a.bottom)) else yStart to yEnd
        return Viewport(x0, x1, y0, y1)
    }

    private fun clampSpan(span: Double, rules: ViewRules): Double = span.coerceIn(rules.minSpan, if (rules.bounded) 1.0 else Double.MAX_VALUE)

    private fun inside(rules: ViewRules): Viewport {
        if (!rules.bounded) return this
        fun slide(start: Double, end: Double): Pair<Double, Double> {
            val span = min(end - start, 1.0)
            val s = start.coerceIn(0.0, 1.0 - span)
            return s to s + span
        }
        val (x0, x1) = slide(xStart, xEnd)
        val (y0, y1) = slide(yStart, yEnd)
        return Viewport(x0, x1, y0, y1)
    }

    override fun toString(): String = "Viewport(x $xStart to $xEnd, y $yStart to $yEnd)"

    companion object {
        val Full: Viewport = Viewport()
    }
}
