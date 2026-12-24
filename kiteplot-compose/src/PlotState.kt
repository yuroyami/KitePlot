/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.compose

import androidx.compose.runtime.remember
import io.github.yuroyami.kiteplot.interact.ViewRange
import io.github.yuroyami.kiteplot.interact.MarkKey
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.withFrameNanos
import io.github.yuroyami.kiteplot.interact.Motion
import androidx.compose.runtime.setValue
import io.github.yuroyami.kiteplot.interact.DrawingPoint
import io.github.yuroyami.kiteplot.interact.DrawingTool
import io.github.yuroyami.kiteplot.interact.PlotAction
import io.github.yuroyami.kiteplot.interact.PlotDrawing
import io.github.yuroyami.kiteplot.interact.PlotView
import io.github.yuroyami.kiteplot.interact.ViewRules
import io.github.yuroyami.kiteplot.pipeline.LegendItem
import io.github.yuroyami.kiteplot.pipeline.PlotFrame
import io.github.yuroyami.kiteplot.pipeline.PlotHit

/**
 * What a person chose in a [Plot]: the zoom, the selection, the hidden series and the pause of a stream.
 *
 * Gestures change it through [dispatch]. An app can call [dispatch] too, for example for a reset button, or
 * share one state between plots so they zoom together. [PlotReadout] holds what a plot shows.
 */
@Stable
public class PlotState internal constructor(initial: PlotView, public val rules: ViewRules, internal val linked: LinkedParts?) {
    public constructor(initial: PlotView = PlotView.Initial, rules: ViewRules = ViewRules.Default) : this(initial, rules, null)

    private var own: PlotView by mutableStateOf(initial)
    private val shown: PlotView by derivedStateOf { linked?.over(own) ?: own }

    /** The current view. */
    public var view: PlotView
        get() = shown
        private set(value) = move(value, frame)

    // The keys of a selection name marks of the plot in [on], which can tell the rows behind them.
    private fun move(to: PlotView, on: PlotFrame?) {
        linked?.share(shown, to, on)
        own = to
    }

    /**
     * The time that stream layers show as their newest, to pause them or scrub through their history. Null
     * follows the newest sample. A press on the plot also pauses it until the release.
     */
    public var streamPausedAt: Long? by mutableStateOf(null)

    /**
     * What a drag on the plot draws, or null for the normal gestures. A drag that starts on a drawing moves it, the Delete key takes the
     * last one away, and two fingers still zoom. The drawings are in [PlotView.drawings] of [view].
     */
    public var tool: DrawingTool? by mutableStateOf(null)

    /** The frame that a plot drew last with this state, for an action that comes from code. */
    internal var frame: PlotFrame? = null

    /** Applies [action] to the view. A zoom or a pan changes nothing before a plot draws with this state. */
    public fun dispatch(action: PlotAction): Unit = dispatch(action, frame)

    /**
     * Sees each action before it changes the view, and gives the action to do in its place, or null for none. It opens the
     * gestures, the keys and the buttons of a plot to behavior of your own, such as a selection of at most three marks:
     *
     * ```kotlin
     * state.onAction = { action -> if (action is PlotAction.Select && action.keys.size > 3) null else action }
     * ```
     */
    public var onAction: ((PlotAction) -> PlotAction?)? = null

    internal fun dispatch(action: PlotAction, on: PlotFrame?) {
        val filter = onAction
        val wanted = (if (filter == null) action else filter(action)) ?: return
        move(view.reduce(wanted, on?.axes, rules), on)
    }

    /** Shows [x] and [y] at once, in data values. An axis that is left out keeps its zoom, and null shows it in full. */
    public fun zoomTo(x: ViewRange? = view.x, y: ViewRange? = view.y) {
        view = view.zoomedTo(x, y)
    }

    /** Moves to [x] and [y] over [durationMillis], with fast out and slow in. See [zoomTo] for the ranges. */
    public suspend fun animateTo(x: ViewRange? = view.x, y: ViewRange? = view.y, durationMillis: Int = Motion.DURATION_MILLIS) {
        val start = view
        val end = view.zoomedTo(x, y)
        val t0 = withFrameNanos { it }
        while (true) {
            val t = withFrameNanos { it }
            val f = if (durationMillis <= 0) 1.0 else ((t - t0) / 1e6 / durationMillis).coerceIn(0.0, 1.0)
            val now = frame?.axes?.between(start, end, Motion.fastOutSlowIn(f)) ?: end
            zoomTo(now.x, now.y)
            if (f >= 1.0) break
        }
        zoomTo(x, y)
    }

    /** Selects the marks with [keys], the keys of [PlotHit]. */
    public fun select(keys: Set<MarkKey>): Unit = dispatch(PlotAction.Select(keys))

    /** Hides the series named [series], or shows it again when [hidden] is false. */
    public fun hide(series: String, hidden: Boolean = true) {
        if ((series in view.hidden) != hidden) dispatch(PlotAction.ToggleSeries(series))
    }

    /** Hides every series of [legend] but [series]. When it already is the only one that shows, all come back. */
    public fun isolate(series: String, legend: List<LegendItem>) {
        val others = legend.map { it.series }.toSet() - series
        dispatch(PlotAction.HideOnly(if (view.hidden.containsAll(others) && series !in view.hidden) view.hidden - others else others))
    }

    public companion object {
        /** Saves the zoom, the selection, the hidden series and the drawings. */
        public fun saver(rules: ViewRules = ViewRules.Default): Saver<PlotState, List<Any>> = saver(rules, null)

        internal fun saver(rules: ViewRules, linked: LinkedParts?): Saver<PlotState, List<Any>> = Saver(
            save = { it.view.saved() },
            restore = { PlotState(viewOf(it), rules, linked) },
        )
    }
}

/** This view as lists of simple values, which a [Saver] can keep. */
internal fun PlotView.saved(): List<Any> = listOf(ends(x), ends(y), ArrayList(selection.flatMap { k -> listOf(k.series, k.id) }), ArrayList(hidden), ArrayList(drawings.flatMap { it.numbers() }))

/** The view that [saved] came from. */
@Suppress("UNCHECKED_CAST")
internal fun viewOf(saved: List<Any>): PlotView = PlotView(
    range(saved[0] as List<Double>), range(saved[1] as List<Double>),
    (saved[2] as List<String>).chunked(2) { (series, id) -> MarkKey(series, id) }.toSet(),
    (saved[3] as List<String>).toSet(), drawings = (saved[4] as List<Double>).chunked(5) { drawingOf(it) },
)

// The kind and two places. A horizontal line has its one place twice.
private fun PlotDrawing.numbers(): List<Double> {
    val kind = when (this) { is PlotDrawing.TrendLine -> 0.0; is PlotDrawing.HorizontalLine -> 1.0; is PlotDrawing.Fibonacci -> 2.0 }
    return listOf(kind, points.first().x, points.first().y, points.last().x, points.last().y)
}

private fun drawingOf(numbers: List<Double>): PlotDrawing {
    val from = DrawingPoint(numbers[1], numbers[2])
    val to = DrawingPoint(numbers[3], numbers[4])
    return when (numbers[0]) { 0.0 -> PlotDrawing.TrendLine(from, to); 1.0 -> PlotDrawing.HorizontalLine(from); else -> PlotDrawing.Fibonacci(from, to) }
}

/** A [PlotState] that survives recreation, such as a screen rotation. */
@Composable
public fun rememberPlotState(rules: ViewRules = ViewRules.Default): PlotState =
    rememberSaveable(rules, saver = PlotState.saver(rules)) { PlotState(rules = rules) }

/**
 * What one [Plot] shows now: its legend, its marks, the marks of the tooltip and the mark with keyboard focus.
 * The plot writes it, and an app reads it, for example with [PlotLegend] and [PlotDataTable]. Give each plot its
 * own, also when plots share a [PlotState].
 */
@Stable
public class PlotReadout {
    /** The marks that the tooltip shows: under the mouse, or at the last tap. Empty hides the tooltip. */
    public var hits: List<PlotHit> by mutableStateOf(emptyList())
        internal set

    /** The plot that uses this readout, after its first composition. */
    internal var host: PlotHost? by mutableStateOf(null)

    /** The legend entries of the plot. */
    public val legend: List<LegendItem> by derivedStateOf { host?.frame?.legend.orEmpty() }

    /** The marks in view. A very large plot lists only a part of them. */
    public val visibleMarks: List<PlotHit> get() = host?.frame?.marks.orEmpty()

    /** The key of the mark that has keyboard focus, or null. */
    public var focusedMark: MarkKey? by mutableStateOf(null)
        internal set

    /** True when the tooltip marks come from a touch, so the tooltip sits above the finger. */
    internal var hitsFromTouch: Boolean by mutableStateOf(false)

    /** The last keyboard move, read by screen readers as a live region. */
    internal var announcement: String by mutableStateOf("")

    /** Hides the tooltip and drops the keyboard focus. */
    internal fun clear() {
        hits = emptyList()
        focusedMark = null
    }
}

/** A [PlotReadout] for one [Plot]. */
@Composable
public fun rememberPlotReadout(): PlotReadout = remember { PlotReadout() }
