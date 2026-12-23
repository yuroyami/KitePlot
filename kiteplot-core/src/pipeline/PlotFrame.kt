/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.pipeline

import io.github.yuroyami.kiteplot.ExperimentalKitePlotApi
import io.github.yuroyami.kiteplot.Label
import io.github.yuroyami.kiteplot.PlotSpec
import io.github.yuroyami.kiteplot.color.PlotColor
import io.github.yuroyami.kiteplot.coord.Cartesian
import io.github.yuroyami.kiteplot.interact.MarkKey
import io.github.yuroyami.kiteplot.interact.PlotAxes
import io.github.yuroyami.kiteplot.interact.PlotView
import io.github.yuroyami.kiteplot.mark.MarkFrame
import io.github.yuroyami.kiteplot.mark.ShapeMark
import io.github.yuroyami.kiteplot.mark.shape
import io.github.yuroyami.kiteplot.scene.Scene
import io.github.yuroyami.kiteplot.scene.SceneRect
import io.github.yuroyami.kiteplot.scene.SemanticAnchor
import kotlin.math.hypot

/**
 * One finished picture of a plot: the [scene] to draw, and the answers about what it shows, such as the mark under
 * a point. A frame never changes, so one thread can make the next frame while another thread draws this one.
 *
 * The scene of a plot with a live stream is the exception: its buffers stay valid until the pipeline made two more
 * frames.
 */
@OptIn(ExperimentalKitePlotApi::class)
public class PlotFrame internal constructor(
    /** What a renderer draws. */
    @property:ExperimentalKitePlotApi
    public val scene: Scene,
    /** The zoom, the selection and the hidden series that this frame shows. */
    public val view: PlotView,
    private val built: BuiltPlot,
    private val viewed: BuiltPlot,
    private val layout: LayoutResult,
    private val frames: List<MarkFrame>,
) {
    /** The plot that this frame shows. In an animation, the plot that it ends with. */
    public val spec: PlotSpec get() = built.spec

    /** The plot area inside the axes, in scene units. */
    public val panel: SceneRect get() = layout.panel

    /** The axes in the full view, for [io.github.yuroyami.kiteplot.interact.PlotView.reduce]. */
    public val axes: PlotAxes by lazy(LazyThreadSafetyMode.PUBLICATION) { PlotAxes(built) }

    /** The legend entries, also when the spec places no legend. */
    public val legend: List<LegendItem> by lazy(LazyThreadSafetyMode.PUBLICATION) {
        layout.legend.model.entries.filter { it.size == null }.map { LegendItem(it.series, Label(it.text), it.color, it.hidden) }
    }

    /** What the plot does not draw, and why. */
    public val diagnostics: PlotDiagnostics get() = built.diagnostics

    /**
     * A plain-language summary for screen readers: the type, the title, the series, the axis ranges, the trend,
     * extremes and last value of each series, and the values the plot does not show. The description of the spec
     * replaces it when there is one.
     */
    public val summary: String by lazy(LazyThreadSafetyMode.PUBLICATION) { Summary.of(viewed) }

    /**
     * The marks that the scene describes for screen readers, in drawing order. A very large plot describes only a
     * part of its marks, and [summary] covers the rest.
     */
    public val marks: List<PlotHit> by lazy(LazyThreadSafetyMode.PUBLICATION) {
        scene.anchors().filter { it.isMark }.mapNotNull { a ->
            a.key?.let { PlotHit(it, a.row, (a.bounds.left + a.bounds.right) / 2, (a.bounds.top + a.bounds.bottom) / 2, 0f, a.label) }
        }
    }

    /** The box around each of [marks], in the same order. */
    public val markBounds: List<SceneRect> by lazy(LazyThreadSafetyMode.PUBLICATION) {
        scene.anchors().filter { it.isMark }.map { it.bounds }
    }

    private val legendAnchors: List<SemanticAnchor> by lazy(LazyThreadSafetyMode.PUBLICATION) { scene.anchors().filter { it.role == "legend" } }

    /** The series whose legend entry is at the scene point ([x], [y]), or null. */
    public fun legendAt(x: Float, y: Float): String? = legendAnchors.firstOrNull { it.bounds.contains(x, y) }?.series

    /** The time of the newest sample that the stream layers show, or null with no stream. */
    public val streamNewest: Long? get() = built.layers.filter { it.spec.stream != null && it.n > 0 }.maxOfOrNull { it.streamNow }

    /** The time of the oldest sample that every stream ring still holds safely, or null. */
    public val streamOldest: Long?
        get() = built.layers.mapNotNull { l -> l.spec.stream?.ring?.takeIf { it.count > 0 } }.maxOfOrNull { it.timeAt(it.seqAt(Long.MIN_VALUE)) }

    /** The widest window of the stream layers, or null with no stream. */
    public val streamWindow: Long? get() = built.layers.mapNotNull { it.spec.stream?.window }.maxOrNull()

    private val tester by lazy(LazyThreadSafetyMode.PUBLICATION) { HitTester(frames) }

    /** How many rows the hover calls looked at. A test reads it to check that hover stays fast. */
    internal val hoverRowsRead: Long get() = tester.rowsRead

    /**
     * The mark nearest to the scene point ([x], [y]), within [radius] scene units. A bar is hit when the point is
     * inside it.
     *
     * When [previous] is still within [radius], it stays the result unless another mark is [hysteresis] units
     * closer. So the target does not flicker between two marks at almost the same distance.
     */
    public fun nearest(x: Float, y: Float, radius: Float = 24f, previous: PlotHit? = null, hysteresis: Float = 2f): PlotHit? {
        val hit = tester.nearest(x, y, radius) ?: return null
        if (previous == null || previous.key == hit.key) return hit
        // A shape has a clear border, so it lets go as soon as the pointer leaves it.
        if (frames.any { it.spec.name == previous.key.series && it.spec.shape === ShapeMark }) return hit
        val kept = tester.nearest(previous.x, previous.y, 0.5f)?.takeIf { it.key == previous.key } ?: return hit
        val distance = hypot(kept.x - x, kept.y - y)
        return if (distance <= radius && hit.distance > distance - hysteresis) PlotHit(kept.key, kept.row, kept.x, kept.y, distance, kept.text) else hit
    }

    // A line at one x crosses the panel only on straight axes, and a category has no value between two others.
    private val hasCrosshair: Boolean get() = layout.coords is Cartesian && viewed.x !is PositionScale.Category

    /** The x value at the scene point ([x], [y]): a number, or epoch milliseconds. Null outside of the panel, and on a polar plot or a category axis. */
    public fun xAt(x: Float, y: Float): Double? {
        if (!hasCrosshair || !panel.contains(x, y)) return null
        return layout.coords.inverse(x, y, panel)?.let { viewed.x.valueAt(it[0]) }
    }

    /**
     * The line across the panel at the x value [x], as a rectangle without a width, or without a height on a flipped plot. Null when
     * the value is not in view.
     */
    public fun lineAt(x: Double): SceneRect? {
        if (!hasCrosshair) return null
        val u = viewed.x.positionOf(x)
        if (!(u in 0.0..1.0)) return null
        val a = FloatArray(2)
        val b = FloatArray(2)
        layout.coords.forward(u, 0.0, panel, a, 0)
        layout.coords.forward(u, 1.0, panel, b, 0)
        return SceneRect(minOf(a[0], b[0]), minOf(a[1], b[1]), maxOf(a[0], b[0]), maxOf(a[1], b[1]))
    }

    /** The x value [x] as the axis writes it. */
    public fun xText(x: Double): String = viewed.x.text(x)

    /** For each shown series, the row nearest to scene x [x]: the rows of a shared tooltip. */
    public fun atX(x: Float): List<PlotHit> = tester.atX(x)

    /** The marks whose middle lies in [area], for a brush. It finds every mark, also in very large plots. */
    public fun marksIn(area: SceneRect): Set<MarkKey> = tester.within(area)

    /** The marks whose middle lies inside of [outline], for a lasso. It holds x, y pairs in scene units, and its end joins its start. */
    public fun marksInside(outline: FloatArray): Set<MarkKey> {
        require(outline.size % 2 == 0) { "an outline must hold x, y pairs, got ${outline.size} values" }
        if (outline.size < 6) return emptySet()
        val xs = outline.filterIndexed { i, _ -> i % 2 == 0 }
        val ys = outline.filterIndexed { i, _ -> i % 2 == 1 }
        return tester.within(SceneRect(xs.min(), ys.min(), xs.max(), ys.max())) { x, y ->
            // A line to the right crosses the outline an odd number of times from inside.
            var isInside = false
            var j = xs.lastIndex
            for (i in xs.indices) {
                if ((ys[i] > y) != (ys[j] > y) && x < (xs[j] - xs[i]) * (y - ys[i]) / (ys[j] - ys[i]) + xs[i]) isInside = !isInside
                j = i
            }
            isInside
        }
    }
}

/** One entry of a legend: the series it stands for, the label to show, its color, and whether the view hides it. */
public class LegendItem(public val series: String, public val label: Label, public val color: PlotColor, public val hidden: Boolean) {
    override fun equals(other: Any?): Boolean =
        other is LegendItem && other.series == series && other.label == label && other.color == color && other.hidden == hidden

    override fun hashCode(): Int = (series.hashCode() * 31 + color.hashCode()) * 31 + hidden.hashCode()
    override fun toString(): String = "LegendItem($label${if (hidden) ", hidden" else ""})"
}
