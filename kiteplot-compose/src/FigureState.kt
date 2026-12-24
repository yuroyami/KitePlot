/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.compose

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import io.github.yuroyami.kiteplot.interact.DrawingTool
import io.github.yuroyami.kiteplot.interact.FigureView
import io.github.yuroyami.kiteplot.interact.PlotAction
import io.github.yuroyami.kiteplot.interact.ViewRules
import io.github.yuroyami.kiteplot.pipeline.FigureFrame

/** What a person chose in a [Figure]: the zoom and the selection of each panel. */
@Stable
public class FigureState(initial: FigureView = FigureView.Initial, public val rules: ViewRules = ViewRules.Default) {
    /** The current view of every panel. */
    public var view: FigureView by mutableStateOf(initial)
        private set

    /** What a drag on a panel draws, or null for the normal gestures. See [PlotState.tool]. */
    public var tool: DrawingTool? by mutableStateOf(null)

    /** The frame that a figure drew last with this state, for its axes. */
    internal var frame: FigureFrame? = null

    /**
     * Applies [action] to the panel with the index [panel] in [io.github.yuroyami.kiteplot.FigureSpec.panels]. The panels that
     * share an axis with it zoom along. It does nothing before a figure draws with this state.
     */
    public fun dispatch(panel: Int, action: PlotAction) {
        val filter = onAction
        val wanted = (if (filter == null) action else filter(panel, action)) ?: return
        view = frame?.reduce(view, panel, wanted, rules) ?: return
    }

    /** Sees each action and the index of its panel before it changes the view, as [PlotState.onAction] does for a plot. */
    public var onAction: ((panel: Int, action: PlotAction) -> PlotAction?)? = null

    /** Shows every panel in full again. Selections stay. */
    public fun reset() {
        view = view.unzoomed()
    }

    public companion object {
        /** Saves the zoom, the selection and the drawings of each panel. */
        public fun saver(rules: ViewRules = ViewRules.Default): Saver<FigureState, List<Any>> = Saver(
            save = { state -> state.view.panels.flatMap { listOf(it, state.view[it].saved()) } },
            restore = { saved ->
                @Suppress("UNCHECKED_CAST")
                FigureState(saved.chunked(2).fold(FigureView.Initial) { all, (panel, view) -> all.with(panel as Int, viewOf(view as List<Any>)) }, rules)
            },
        )
    }
}

/** A [FigureState] that survives recreation, such as a screen rotation. */
@Composable
public fun rememberFigureState(rules: ViewRules = ViewRules.Default): FigureState =
    rememberSaveable(rules, saver = FigureState.saver(rules)) { FigureState(rules = rules) }
