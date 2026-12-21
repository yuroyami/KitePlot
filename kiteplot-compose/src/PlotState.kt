/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.compose

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import io.github.yuroyami.kiteplot.interact.PlotAction
import io.github.yuroyami.kiteplot.interact.PlotView
import io.github.yuroyami.kiteplot.interact.ViewRules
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

    /** Applies [action] to the view. A zoom or a pan also hides the tooltip, whose marks moved. */
    public fun dispatch(action: PlotAction) {
        view = view.reduce(action, rules)
        if (action is PlotAction.PanBy || action is PlotAction.ZoomAt || action is PlotAction.ZoomToBox || action == PlotAction.Reset) {
            hits = emptyList()
        }
    }
}

/** A [PlotState] that lives as long as the composition. */
@Composable
public fun rememberPlotState(rules: ViewRules = ViewRules.Default): PlotState = remember(rules) { PlotState(rules = rules) }
