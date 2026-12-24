/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.compose

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import io.github.yuroyami.kiteplot.interact.MarkKey
import io.github.yuroyami.kiteplot.interact.PlotView
import io.github.yuroyami.kiteplot.interact.ViewRange
import io.github.yuroyami.kiteplot.interact.ViewRules
import io.github.yuroyami.kiteplot.pipeline.PlotFrame

/**
 * What the plots of a dashboard share: a zoom, a selection and the place of the pointer. A plot joins with [rememberLinkedPlotState].
 *
 * ```kotlin
 * val link = rememberPlotLink()
 * Plot(prices, state = rememberLinkedPlotState(link))
 * Plot(volumes, state = rememberLinkedPlotState(link))
 * ```
 */
@Stable
public class PlotLink {
    /** The visible part of the shared x axis, or null for the full axis of each plot. */
    public var x: ViewRange? by mutableStateOf(null)

    /** The visible part of the shared y axis, or null for the full axis of each plot. */
    public var y: ViewRange? by mutableStateOf(null)

    /** The ids of the selected rows: what `key { }` of a layer gives, or the row number. */
    public var selection: Set<String> by mutableStateOf(emptySet())

    /** The x value under the pointer, as a number or in epoch milliseconds. Null when no plot has a pointer over it. */
    public var hoveredX: Double? by mutableStateOf(null)
        internal set

    internal companion object {
        val Saver: Saver<PlotLink, List<Any>> = Saver(
            save = { listOf(ends(it.x), ends(it.y), ArrayList(it.selection)) },
            restore = { saved ->
                @Suppress("UNCHECKED_CAST")
                PlotLink().apply {
                    x = range(saved[0] as List<Double>)
                    y = range(saved[1] as List<Double>)
                    selection = (saved[2] as List<String>).toSet()
                }
            },
        )
    }
}

/** A [PlotLink] that survives recreation, such as a screen rotation. */
@Composable
public fun rememberPlotLink(): PlotLink = rememberSaveable(saver = PlotLink.Saver) { PlotLink() }

/**
 * A [PlotState] for a plot that is part of [link]. What the plot does not share stays its own.
 *
 * @param x true shares the zoom of the x axis. The plots need the same kind of x values.
 * @param y true shares the zoom of the y axis.
 * @param hover true shows a line at the shared x value while the pointer is over one of the plots.
 * @param selection true shares the selected rows. Rows belong together when their layers give them the same `key { }`, or when they
 *   have the same number in layers without one. A bar of a histogram stands for all rows in it.
 */
@Composable
public fun rememberLinkedPlotState(
    link: PlotLink, x: Boolean = true, y: Boolean = false, hover: Boolean = true, selection: Boolean = true, rules: ViewRules = ViewRules.Default,
): PlotState {
    val joined = LinkedParts(link, x, y, hover, selection)
    return rememberSaveable(link, x, y, hover, selection, rules, saver = PlotState.saver(rules, joined)) { PlotState(PlotView.Initial, rules, joined) }
}

/** The parts of a view that a plot takes from [link]. */
internal class LinkedParts(val link: PlotLink, private val x: Boolean, private val y: Boolean, val hover: Boolean, private val selection: Boolean) {
    /** [own] with the shared parts in place of its own. */
    fun over(own: PlotView): PlotView = PlotView(
        if (x) link.x else own.x, if (y) link.y else own.y,
        if (selection) link.selection.mapTo(LinkedHashSet()) { MarkKey(MarkKey.ANY_SERIES, it) } else own.selection, own.hidden, own.highlighted, own.drawings,
    )

    /** Shares what changed from [before] to [now] in the plot that [frame] shows. */
    fun share(before: PlotView, now: PlotView, frame: PlotFrame?) {
        if (x && now.x != before.x) link.x = now.x
        if (y && now.y != before.y) link.y = now.y
        if (selection && now.selection != before.selection) link.selection = frame?.rowIds(now.selection) ?: now.selection.mapTo(LinkedHashSet()) { it.id }
    }
}

internal fun ends(r: ViewRange?): ArrayList<Double> = ArrayList(if (r == null) emptyList() else listOf(r.start, r.end))
internal fun range(ends: List<Double>): ViewRange? = if (ends.size == 2) ViewRange(ends[0], ends[1]) else null
