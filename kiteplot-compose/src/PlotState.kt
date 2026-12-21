/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.compose

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.withFrameNanos
import io.github.yuroyami.kiteplot.interact.Motion
import io.github.yuroyami.kiteplot.interact.Viewport
import androidx.compose.runtime.setValue
import io.github.yuroyami.kiteplot.interact.PlotAction
import io.github.yuroyami.kiteplot.interact.PlotView
import io.github.yuroyami.kiteplot.interact.ViewRules
import io.github.yuroyami.kiteplot.pipeline.LegendItem
import io.github.yuroyami.kiteplot.pipeline.PlotHit

/**
 * The view of a [Plot]: zoom, pan, selection, hover and hidden series, plus the marks of the tooltip.
 *
 * Gestures change it through [dispatch]. An app can call [dispatch] too, for example for a reset button, or
 * share one state between two plots so they zoom together.
 */
@Stable
public class PlotState(initial: PlotView = PlotView.Initial, public val rules: ViewRules = ViewRules.Default) {
    /** The current view. */
    public var view: PlotView by mutableStateOf(initial)
        private set

    /** The marks that the tooltip shows: under the mouse, or at the last tap. Empty hides the tooltip. */
    public var hits: List<PlotHit> by mutableStateOf(emptyList())
        internal set

    /** The legend entries of the last frame, for [PlotLegend]. */
    public var legend: List<LegendItem> by mutableStateOf(emptyList())
        internal set

    /** The marks of the last frame, for [PlotDataTable]: the visible marks, up to the anchor limit of the core. */
    public var visibleMarks: List<PlotHit> by mutableStateOf(emptyList())
        internal set

    /**
     * The time that stream layers show as their newest, to pause them or scrub through their history. Null
     * follows the newest sample. A press on the plot also pauses it until the release.
     */
    public var streamPausedAt: Long? by mutableStateOf(null)

    /** True when the tooltip marks come from a touch, so the tooltip sits above the finger. */
    internal var hitsFromTouch: Boolean by mutableStateOf(false)

    /** The key of the mark that has keyboard focus, or null. */
    public var focusedMark: String? by mutableStateOf(null)
        internal set

    /** The last keyboard move, read by screen readers as a live region. */
    internal var announcement: String by mutableStateOf("")

    /** Applies [action] to the view. A zoom or a pan also hides the tooltip, whose marks moved. */
    public fun dispatch(action: PlotAction) {
        view = view.reduce(action, rules)
        if (action is PlotAction.PanBy || action is PlotAction.ZoomAt || action is PlotAction.ZoomToBox || action == PlotAction.Reset) {
            hits = emptyList()
            focusedMark = null
        }
    }

    /** Shows [viewport] at once. Its fractions are of the full data range: x from the left, y from the bottom. */
    public fun zoomTo(viewport: Viewport) {
        view = PlotView(viewport, view.selection, view.hover, view.hidden)
        hits = emptyList()
    }

    /** Moves to [viewport] over [durationMillis], with fast out and slow in. */
    public suspend fun animateTo(viewport: Viewport, durationMillis: Int = Motion.DURATION_MILLIS) {
        val start = view.viewport
        val t0 = withFrameNanos { it }
        while (true) {
            val t = withFrameNanos { it }
            val f = ((t - t0) / 1e6 / durationMillis).coerceIn(0.0, 1.0)
            val e = Motion.fastOutSlowIn(f)
            fun mix(a: Double, b: Double) = a + (b - a) * e
            zoomTo(if (f >= 1.0) viewport else Viewport(mix(start.xStart, viewport.xStart), mix(start.xEnd, viewport.xEnd), mix(start.yStart, viewport.yStart), mix(start.yEnd, viewport.yEnd)))
            if (f >= 1.0) return
        }
    }

    /** Selects the marks with [keys], the keys of [PlotHit]. */
    public fun select(keys: Set<String>): Unit = dispatch(PlotAction.Select(keys))

    /** Hides the series with the legend label [series], or shows it again when [hidden] is false. */
    public fun hide(series: String, hidden: Boolean = true) {
        if ((series in view.hidden) != hidden) dispatch(PlotAction.ToggleSeries(series))
    }

    public companion object {
        /** Saves the viewport, the selection and the hidden series. The hover target and the tooltip are not saved. */
        public fun saver(rules: ViewRules = ViewRules.Default): Saver<PlotState, List<Any>> = Saver(
            save = {
                val v = it.view.viewport
                listOf(v.xStart, v.xEnd, v.yStart, v.yEnd, ArrayList(it.view.selection), ArrayList(it.view.hidden))
            },
            restore = { saved ->
                @Suppress("UNCHECKED_CAST")
                PlotState(
                    PlotView(
                        Viewport(saved[0] as Double, saved[1] as Double, saved[2] as Double, saved[3] as Double),
                        (saved[4] as List<String>).toSet(),
                        null,
                        (saved[5] as List<String>).toSet(),
                    ),
                    rules,
                )
            },
        )
    }
}

/** A [PlotState] that survives recreation, such as a screen rotation. */
@Composable
public fun rememberPlotState(rules: ViewRules = ViewRules.Default): PlotState =
    rememberSaveable(rules, saver = PlotState.saver(rules)) { PlotState(rules = rules) }
