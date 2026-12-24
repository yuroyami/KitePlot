/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.interact

import kotlin.time.ExperimentalTime
import kotlin.time.Instant

/**
 * The part of one axis that a plot shows, in data values: numbers on a number axis, and epoch milliseconds on a
 * time axis, which the constructor with two [Instant]s fills in. On a category axis the bands count from 0, so
 * 0.0 to 3.0 shows the first three.
 */
public class ViewRange(public val start: Double, public val end: Double) {
    /** A range of a time axis. */
    @OptIn(ExperimentalTime::class)
    public constructor(start: Instant, end: Instant) : this(start.toEpochMilliseconds().toDouble(), end.toEpochMilliseconds().toDouble())

    init {
        require(start.isFinite() && end.isFinite() && end > start) { "a view range needs a finite start below its end, got $start to $end" }
    }

    override fun equals(other: Any?): Boolean = other is ViewRange && other.start == start && other.end == end
    override fun hashCode(): Int = start.hashCode() * 31 + end.hashCode()
    override fun toString(): String = "$start to $end"
}

/** The axes that a zoom or a pan changes. X is the x axis of the data, also when the plot is flipped. */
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
    public class Select(public val keys: Set<MarkKey>, public val add: Boolean = false) : PlotAction()

    public object ClearSelection : PlotAction()

    /** Hides a series that is shown, or shows a series that is hidden. [series] is the name of its layer, or its color level. */
    public class ToggleSeries(public val series: String) : PlotAction()

    /** Hides exactly the series in [series] and shows all others. */
    public class HideOnly(public val series: Set<String>) : PlotAction()

    /** Fades every series but [series], as while a mouse is over its legend entry. Null ends it. */
    public class Highlight(public val series: String?) : PlotAction()

    /** Shows exactly [drawings]: the lines that a person drew. An empty list takes all of them away. */
    public class SetDrawings(public val drawings: List<PlotDrawing>) : PlotAction()
}

/**
 * What a person did to a plot: the zoom, the selection and the hidden series. It is a plain value, and [reduce]
 * gives the next value for an action.
 *
 * The zoom is in data values, so it keeps showing the same dates or numbers when the data grows, and two plots
 * with different data can share it.
 *
 * @property x the visible part of the x axis, or null for the full axis.
 * @property y the visible part of the y axis, or null for the full axis. A second y axis follows it.
 * @property highlighted the series that stands out while all others fade, or null.
 * @property drawings the lines that a person drew on the plot. They show on screen, and in a file that gets this view. A plot
 *   in polar or custom coordinates does not show them.
 */
public class PlotView(
    public val x: ViewRange? = null,
    public val y: ViewRange? = null,
    public val selection: Set<MarkKey> = emptySet(),
    public val hidden: Set<String> = emptySet(),
    public val highlighted: String? = null,
    public val drawings: List<PlotDrawing> = emptyList(),
) {
    /** True when the plot shows a part of an axis. */
    public val isZoomed: Boolean get() = x != null || y != null

    /**
     * The view after [action], kept inside [rules]. A zoom or a pan needs the [axes] of the plot, from
     * [io.github.yuroyami.kiteplot.pipeline.PlotPipeline.axes]. Without them it changes nothing.
     */
    public fun reduce(action: PlotAction, axes: PlotAxes? = null, rules: ViewRules = ViewRules.Default): PlotView = when (action) {
        is PlotAction.PanBy, is PlotAction.ZoomAt, is PlotAction.ZoomToBox -> axes?.reduce(this, action, rules) ?: this
        PlotAction.Reset -> zoomedTo(null, null)
        is PlotAction.Select -> PlotView(x, y, if (action.add) selection + action.keys else action.keys, hidden, highlighted, drawings)
        PlotAction.ClearSelection -> PlotView(x, y, emptySet(), hidden, highlighted, drawings)
        is PlotAction.ToggleSeries -> PlotView(x, y, selection, if (action.series in hidden) hidden - action.series else hidden + action.series, highlighted, drawings)
        is PlotAction.HideOnly -> PlotView(x, y, selection, action.series, highlighted, drawings)
        is PlotAction.SetDrawings -> PlotView(x, y, selection, hidden, highlighted, action.drawings.toList())
        is PlotAction.Highlight -> PlotView(x, y, selection, hidden, action.series, drawings)
    }

    /** Applies [actions] in order. */
    public fun reduceAll(actions: List<PlotAction>, axes: PlotAxes? = null, rules: ViewRules = ViewRules.Default): PlotView =
        actions.fold(this) { view, action -> view.reduce(action, axes, rules) }

    /** This view with the zoom set to [x] and [y]. Null shows the full axis. */
    public fun zoomedTo(x: ViewRange?, y: ViewRange?): PlotView = PlotView(x, y, selection, hidden, highlighted, drawings)

    override fun equals(other: Any?): Boolean = other is PlotView && other.x == x && other.y == y &&
        other.selection == selection && other.hidden == hidden && other.highlighted == highlighted && other.drawings == drawings

    override fun hashCode(): Int = ((((x.hashCode() * 31 + y.hashCode()) * 31 + selection.hashCode()) * 31 + hidden.hashCode()) * 31 + highlighted.hashCode()) * 31 + drawings.hashCode()

    override fun toString(): String = "PlotView(x ${x ?: "full"}, y ${y ?: "full"}, ${selection.size} selected, hidden $hidden${if (drawings.isEmpty()) "" else ", ${drawings.size} drawn"})"

    public companion object {
        public val Initial: PlotView = PlotView()
    }
}
