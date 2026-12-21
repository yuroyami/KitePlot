/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.interact

import kotlin.math.max
import kotlin.math.min

/**
 * The visible part of a plot, as fractions of its full range on screen: 0 is the left or bottom edge of the
 * unzoomed plot, 1 the right or top edge. The full view is 0 to 1 on both axes.
 */
public class Viewport(
    public val xStart: Double = 0.0,
    public val xEnd: Double = 1.0,
    public val yStart: Double = 0.0,
    public val yEnd: Double = 1.0,
) {
    init {
        require(xEnd > xStart && yEnd > yStart) { "a viewport needs a positive size, got x $xStart to $xEnd, y $yStart to $yEnd" }
    }

    public val xSpan: Double get() = xEnd - xStart
    public val ySpan: Double get() = yEnd - yStart
    public val isFullX: Boolean get() = xStart == 0.0 && xEnd == 1.0
    public val isFullY: Boolean get() = yStart == 0.0 && yEnd == 1.0

    override fun equals(other: Any?): Boolean = other is Viewport && other.xStart == xStart && other.xEnd == xEnd &&
        other.yStart == yStart && other.yEnd == yEnd

    override fun hashCode(): Int = ((xStart.hashCode() * 31 + xEnd.hashCode()) * 31 + yStart.hashCode()) * 31 + yEnd.hashCode()

    override fun toString(): String = "Viewport(x $xStart to $xEnd, y $yStart to $yEnd)"

    public companion object {
        public val Full: Viewport = Viewport()
    }
}

/** The axes that a zoom or a pan changes. */
public enum class ZoomAxes { X, Y, Both }

/**
 * Limits for zoom and pan.
 *
 * @param axes the axes that zoom and pan change.
 * @param minSpan the smallest visible share of the full range, so a zoom stops at some point.
 * @param bounded when true, the view stays inside the full range.
 * @param fitY when true and only x is zoomed, y fits the data that is in view.
 */
public class ViewRules(
    public val axes: ZoomAxes = ZoomAxes.Both,
    public val minSpan: Double = 1e-6,
    public val bounded: Boolean = true,
    public val fitY: Boolean = true,
) {
    init {
        require(minSpan > 0.0 && minSpan <= 1.0) { "minSpan must be above 0 and at most 1, got $minSpan" }
    }

    override fun equals(other: Any?): Boolean = other is ViewRules && other.axes == axes && other.minSpan == minSpan &&
        other.bounded == bounded && other.fitY == fitY

    override fun hashCode(): Int = ((axes.hashCode() * 31 + minSpan.hashCode()) * 31 + bounded.hashCode()) * 31 + fitY.hashCode()

    public companion object {
        public val Default: ViewRules = ViewRules()
    }
}

/**
 * One change to the view of a plot. Gestures, keys and code all make actions, so a test can replay them with
 * no screen.
 *
 * Positions are fractions of the plot panel: x from the left edge, y from the top edge.
 */
public sealed class PlotAction {
    /** Moves the content by [dx] and [dy] panel fractions, the way a finger drags it. */
    public class PanBy(public val dx: Double, public val dy: Double) : PlotAction()

    /** Zooms in by [factor] (above 1) or out (below 1), with the point at [focusX], [focusY] kept in place. */
    public class ZoomAt(public val factor: Double, public val focusX: Double = 0.5, public val focusY: Double = 0.5) : PlotAction()

    /** Zooms to the box from ([left], [top]) to ([right], [bottom]), as drawn on the panel. */
    public class ZoomToBox(public val left: Double, public val top: Double, public val right: Double, public val bottom: Double) : PlotAction()

    /** Shows the full plot again. */
    public object Reset : PlotAction()

    /** Sets the selection to [keys], or adds them when [add] is true. Keys come from hit tests. */
    public class Select(public val keys: Set<String>, public val add: Boolean = false) : PlotAction()

    public object ClearSelection : PlotAction()

    /** Sets the hovered mark, or clears it with null. */
    public class Hover(public val key: String?) : PlotAction()

    /** Hides a series that is shown, or shows a series that is hidden. [series] is its legend label. */
    public class ToggleSeries(public val series: String) : PlotAction()
}

/**
 * What a person did to a plot: the viewport, the selection, the hovered mark and the hidden series. It is a
 * plain value. [reduce] gives the next value for an action.
 */
public class PlotView(
    public val viewport: Viewport = Viewport.Full,
    public val selection: Set<String> = emptySet(),
    public val hover: String? = null,
    public val hidden: Set<String> = emptySet(),
) {
    /** The view after [action], kept inside [rules]. */
    public fun reduce(action: PlotAction, rules: ViewRules = ViewRules.Default): PlotView = when (action) {
        is PlotAction.PanBy -> withViewport(pan(action, rules), rules)
        is PlotAction.ZoomAt -> withViewport(zoom(action, rules), rules)
        is PlotAction.ZoomToBox -> withViewport(box(action, rules), rules)
        PlotAction.Reset -> copy(viewport = Viewport.Full)
        is PlotAction.Select -> copy(selection = if (action.add) selection + action.keys else action.keys)
        PlotAction.ClearSelection -> copy(selection = emptySet())
        is PlotAction.Hover -> copy(hover = action.key)
        is PlotAction.ToggleSeries -> copy(hidden = if (action.series in hidden) hidden - action.series else hidden + action.series)
    }

    /** Applies [actions] in order. */
    public fun reduceAll(actions: List<PlotAction>, rules: ViewRules = ViewRules.Default): PlotView =
        actions.fold(this) { view, action -> view.reduce(action, rules) }

    private fun copy(
        viewport: Viewport = this.viewport,
        selection: Set<String> = this.selection,
        hover: String? = this.hover,
        hidden: Set<String> = this.hidden,
    ): PlotView = PlotView(viewport, selection, hover, hidden)

    private val v get() = viewport
    private fun xOn(rules: ViewRules) = rules.axes != ZoomAxes.Y
    private fun yOn(rules: ViewRules) = rules.axes != ZoomAxes.X

    private fun pan(a: PlotAction.PanBy, rules: ViewRules): Viewport {
        // Content follows the finger: a drag to the right shows what was on the left.
        val dx = if (xOn(rules)) -a.dx * v.xSpan else 0.0
        val dy = if (yOn(rules)) a.dy * v.ySpan else 0.0
        return Viewport(v.xStart + dx, v.xEnd + dx, v.yStart + dy, v.yEnd + dy)
    }

    private fun zoom(a: PlotAction.ZoomAt, rules: ViewRules): Viewport {
        require(a.factor > 0.0) { "a zoom factor must be positive, got ${a.factor}" }
        var (x0, x1) = v.xStart to v.xEnd
        var (y0, y1) = v.yStart to v.yEnd
        if (xOn(rules)) {
            val f = x0 + a.focusX * v.xSpan
            val span = clampSpan(v.xSpan / a.factor, rules)
            x0 = f - a.focusX * span
            x1 = x0 + span
        }
        if (yOn(rules)) {
            val fromBottom = 1.0 - a.focusY
            val f = y0 + fromBottom * v.ySpan
            val span = clampSpan(v.ySpan / a.factor, rules)
            y0 = f - fromBottom * span
            y1 = y0 + span
        }
        return Viewport(x0, x1, y0, y1)
    }

    private fun box(a: PlotAction.ZoomToBox, rules: ViewRules): Viewport {
        val l = min(a.left, a.right)
        val r = max(a.left, a.right)
        val t = min(a.top, a.bottom)
        val b = max(a.top, a.bottom)
        var (x0, x1) = v.xStart to v.xEnd
        var (y0, y1) = v.yStart to v.yEnd
        if (xOn(rules)) {
            val span = clampSpan((r - l) * v.xSpan, rules)
            x0 = v.xStart + (l + r) / 2 * v.xSpan - span / 2
            x1 = x0 + span
        }
        if (yOn(rules)) {
            val span = clampSpan((b - t) * v.ySpan, rules)
            val mid = v.yStart + (1.0 - (t + b) / 2) * v.ySpan
            y0 = mid - span / 2
            y1 = y0 + span
        }
        return Viewport(x0, x1, y0, y1)
    }

    private fun clampSpan(span: Double, rules: ViewRules): Double = span.coerceIn(rules.minSpan, if (rules.bounded) 1.0 else Double.MAX_VALUE)

    private fun withViewport(next: Viewport, rules: ViewRules): PlotView {
        if (!rules.bounded) return copy(viewport = next)
        fun inside(start: Double, end: Double): Pair<Double, Double> {
            val span = min(end - start, 1.0)
            val s = start.coerceIn(0.0, 1.0 - span)
            return s to s + span
        }
        val (x0, x1) = inside(next.xStart, next.xEnd)
        val (y0, y1) = inside(next.yStart, next.yEnd)
        return copy(viewport = Viewport(x0, x1, y0, y1))
    }

    override fun equals(other: Any?): Boolean = other is PlotView && other.viewport == viewport &&
        other.selection == selection && other.hover == hover && other.hidden == hidden

    override fun hashCode(): Int = ((viewport.hashCode() * 31 + selection.hashCode()) * 31 + (hover?.hashCode() ?: 0)) * 31 + hidden.hashCode()

    override fun toString(): String = "PlotView($viewport, ${selection.size} selected, hover $hover, hidden $hidden)"

    public companion object {
        public val Initial: PlotView = PlotView()
    }
}
