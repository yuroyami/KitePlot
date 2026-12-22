/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.interact

import io.github.yuroyami.kiteplot.CoordSpec
import io.github.yuroyami.kiteplot.pipeline.BuiltPlot
import io.github.yuroyami.kiteplot.pipeline.PositionScale
import io.github.yuroyami.kiteplot.scale.Interval
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * The full axes of a plot, as an immutable value. They turn a gesture on the panel into a range of data values.
 * A polar plot does not zoom, so its view never changes.
 */
public class PlotAxes internal constructor(plot: BuiltPlot) {
    private val x: PositionScale = plot.x
    private val y: PositionScale = plot.y
    private val zooms: Boolean = plot.spec.coord is CoordSpec.Cartesian
    private val flip: Boolean = (plot.spec.coord as? CoordSpec.Cartesian)?.flip == true

    /** The share of the x axis that [view] shows, from 0 to 1 on screen. */
    internal fun shareX(view: PlotView): Interval = if (zooms) share(view.x, x) else FULL

    /** The share of the y axis that [view] shows, from 0 to 1 on screen. */
    internal fun shareY(view: PlotView): Interval = if (zooms) share(view.y, y) else FULL

    internal fun reduce(view: PlotView, action: PlotAction, rules: ViewRules): PlotView {
        if (!zooms) return view
        // A gesture works on the screen, so on a flipped plot the x of the rules is the vertical axis.
        val axes = if (!flip) rules.axes else when (rules.axes) { ZoomAxes.X -> ZoomAxes.Y; ZoomAxes.Y -> ZoomAxes.X; ZoomAxes.Both -> ZoomAxes.Both }
        return viewOf(viewport(view).after(action, ViewRules(axes, rules.minSpan, rules.bounded, rules.fitY)), view)
    }

    /**
     * The view of [from] with its zoom moved toward the zoom of [to], for an animation. [t] runs from 0 to 1, and
     * equal steps of [t] are equal steps on screen, also on a log axis. At 1 the result is [to].
     */
    public fun between(from: PlotView, to: PlotView, t: Double): PlotView {
        if (t >= 1.0) return to
        val a = viewport(from)
        val b = viewport(to)
        fun mix(p: Double, q: Double) = p + (q - p) * t
        return viewOf(Viewport(mix(a.xStart, b.xStart), mix(a.xEnd, b.xEnd), mix(a.yStart, b.yStart), mix(a.yEnd, b.yEnd)), from)
    }

    private fun viewport(view: PlotView): Viewport {
        val h = if (flip) shareY(view) else shareX(view)
        val v = if (flip) shareX(view) else shareY(view)
        return Viewport(h.start, h.end, v.start, v.end)
    }

    private fun viewOf(v: Viewport, was: PlotView): PlotView {
        val h = Interval(v.xStart, v.xEnd)
        val u = Interval(v.yStart, v.yEnd)
        return was.zoomedTo(range(if (flip) u else h, x, was.x), range(if (flip) h else u, y, was.y))
    }

    // A range that misses the axis shows the full axis, so a plot whose data went away is never empty for good.
    private fun share(range: ViewRange?, scale: PositionScale): Interval {
        if (range == null) return FULL
        val a = place(scale, range.start)
        val b = place(scale, range.end)
        val low = min(a, b)
        val high = max(a, b)
        return if (low < high && low < 1.0 && high > 0.0) Interval(low, high) else FULL
    }

    // An axis that did not move keeps its range as it is, so it collects no rounding.
    private fun range(share: Interval, scale: PositionScale, was: ViewRange?): ViewRange? {
        val old = share(was, scale)
        if (was != null && old != FULL && abs(share.start - old.start) < EPSILON && abs(share.end - old.end) < EPSILON) return was
        if (abs(share.start) < EPSILON && abs(share.end - 1.0) < EPSILON) return null
        val a = valueAt(scale, share.start)
        val b = valueAt(scale, share.end)
        return if (a.isFinite() && b.isFinite() && a != b) ViewRange(min(a, b), max(a, b)) else was
    }

    private fun place(scale: PositionScale, value: Double): Double {
        if (scale !is PositionScale.Category) return scale.edgeOf(value)
        val p = value / max(1, scale.band.levels.size)
        return if (scale.reversed) 1.0 - p else p
    }

    private fun valueAt(scale: PositionScale, position: Double): Double =
        scale.valueAt(position) ?: ((if (scale.reversed) 1.0 - position else position) * max(1, (scale as PositionScale.Category).band.levels.size))

    internal companion object {
        val FULL: Interval = Interval(0.0, 1.0)
        private const val EPSILON = 1e-12
    }
}
