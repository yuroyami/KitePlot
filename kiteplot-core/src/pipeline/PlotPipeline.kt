/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.pipeline

import io.github.yuroyami.kiteplot.ExperimentalKitePlotApi
import io.github.yuroyami.kiteplot.Label
import io.github.yuroyami.kiteplot.PlotSpec
import io.github.yuroyami.kiteplot.color.PlotColor
import io.github.yuroyami.kiteplot.guide.TickFade
import io.github.yuroyami.kiteplot.interact.PlotAxes
import io.github.yuroyami.kiteplot.interact.PlotView
import io.github.yuroyami.kiteplot.interact.ViewRules
import io.github.yuroyami.kiteplot.lod.M4
import io.github.yuroyami.kiteplot.interact.MarkKey
import io.github.yuroyami.kiteplot.mark.MarkFrame
import io.github.yuroyami.kiteplot.scene.Scene
import io.github.yuroyami.kiteplot.text.CachingTextShaper
import io.github.yuroyami.kiteplot.text.TextShaper
import io.github.yuroyami.kiteplot.theme.Theme

/**
 * Turns a [PlotSpec] into a [Scene] in cached stages: build (data, stats, positions, scales), view (zoom,
 * hidden series), layout (text, ticks, panels) and scene. Each stage runs again only when its own inputs change:
 * - a new spec or theme runs every stage,
 * - a new [PlotView] runs view, layout and scene, so a pan does not read the data again,
 * - a new size runs layout and scene,
 * - the same inputs reuse the last scene.
 *
 * A pipeline is not thread-safe. The Compose host runs it off the main thread and keeps the latest result.
 */
public class PlotPipeline(
    private val shaper: TextShaper = TextShaper.Monospace,
    /** Lines with more points than this are reduced with [M4]. `Int.MAX_VALUE` draws every point. */
    lodThreshold: Int = M4.THRESHOLD,
    /**
     * A scatter with more points in view than this draws as a density image, and its legend entry says so.
     * Hover still finds single points. 200,000 suits a desktop; 50,000 suits a phone.
     */
    densityThreshold: Int = 200_000,
) {
    private val text = CachingTextShaper(io.github.yuroyami.kiteplot.text.math.MathAwareShaper(shaper))
    private val layoutEngine = LayoutEngine(text, densityThreshold)
    private val writer = SceneWriter(layoutEngine, lodThreshold)

    // The last two builds, so an animation between two specs reads neither again.
    private val builds = ArrayDeque<CachedBuild>()
    private val live = LiveState()

    /**
     * The time that stream layers show as their newest, to pause them and scrub through the history that the
     * ring still holds. Null follows the newest sample. The ring keeps filling while paused.
     */
    public var streamPausedAt: Long?
        get() = live.pausedAt
        set(value) { live.pausedAt = value }

    /** False makes the y range of a stream jump when it shrinks, instead of easing over 300 ms. */
    public var streamAnimate: Boolean
        get() = live.animate
        set(value) { live.animate = value }
    private var built: BuiltPlot? = null
    private var viewedFor: Triple<BuiltPlot, PlotView, ViewRules>? = null
    private var viewed: BuiltPlot? = null
    private var laidFor: Triple<BuiltPlot, Float, Float>? = null
    private var laid: LayoutResult? = null
    private var frames: List<MarkFrame> = emptyList()
    private var sceneScale = 0f
    private var scene: Scene? = null

    /**
     * The theme of specs that have none, for example one that follows the app theme. Null uses the default
     * light or dark theme.
     */
    public var fallbackTheme: Theme? = null

    /** How many times each stage ran. Tests read it to check the caching. */
    public var buildRuns: Int = 0
        private set
    public var layoutRuns: Int = 0
        private set
    public var sceneRuns: Int = 0
        private set

    /** The plot panel of the last scene, in scene units: the area inside the axes. Null before the first scene. */
    public val panel: io.github.yuroyami.kiteplot.scene.SceneRect? get() = laid?.panel

    /** The full axes of the last scene, for [PlotView.reduce]. Null before the first scene. */
    public val axes: PlotAxes? get() = built?.let { PlotAxes(it) }

    /** The time of the newest sample that the stream layers of the last build show, or null with no stream. */
    public val streamNewest: Long?
        get() = built?.layers?.filter { it.spec.stream != null && it.n > 0 }?.maxOfOrNull { it.streamNow }

    /** The time of the oldest sample that every stream ring of the last build still holds safely, or null. */
    public val streamOldest: Long?
        get() = built?.layers?.mapNotNull { l -> l.spec.stream?.ring?.takeIf { it.count > 0 } }
            ?.maxOfOrNull { it.timeAt(it.seqAt(Long.MIN_VALUE)) }

    /** The widest window of the stream layers of the last build, or null with no stream. */
    public val streamWindow: Long? get() = built?.layers?.mapNotNull { it.spec.stream?.window }?.maxOrNull()

    /** The legend entries of the last scene, also when the spec places no legend. */
    public val legend: List<LegendItem>
        get() = laid?.legend?.entries?.map { LegendItem(it.series, Label(it.text), it.color, it.hidden) } ?: emptyList()

    /** What the last build did not draw, and why. */
    public val diagnostics: PlotDiagnostics get() = built?.diagnostics ?: PlotDiagnostics.None

    /** Code points that no font could draw, over all text measured so far. */
    public val missingCodePoints: Set<Int> get() = text.missingCodePoints

    /**
     * The scene of [spec] at [width] by [height] scene units. [dark] picks the default theme when the spec has
     * none. [pixelScale] is the number of output pixels per scene unit; long lines are reduced to that pixel grid.
     *
     * @throws io.github.yuroyami.kiteplot.PlotSpecException when the spec can not be built, for example when two
     *   layers need different kinds of x scale.
     */
    @ExperimentalKitePlotApi
    public fun scene(
        spec: PlotSpec,
        width: Float,
        height: Float,
        dark: Boolean = false,
        pixelScale: Float = 1f,
        view: PlotView = PlotView.Initial,
        rules: ViewRules = ViewRules.Default,
    ): Scene {
        require(width > 0f && height > 0f) { "a plot needs a positive size, got $width by $height" }
        require(pixelScale > 0f) { "pixelScale must be positive, got $pixelScale" }
        built = build(spec, dark)
        val viewKey = Triple(built!!, view, rules)
        if (viewedFor != viewKey) {
            viewed = ViewStage.apply(built!!, view, rules)
            viewedFor = viewKey
        }
        val b = viewed!!
        val layoutKey = Triple(b, width, height)
        if (laidFor != layoutKey) {
            laid = layoutEngine.layout(b, width, height)
            frames = MarkFrame.all(b, laid!!)
            laidFor = layoutKey
            layoutRuns++
            scene = null
        }
        if (sceneScale != pixelScale) scene = null
        sceneScale = pixelScale
        return scene ?: writer.write(b, laid!!, pixelScale, frames).also { scene = it; sceneRuns++ }
    }

    /**
     * The scene between [from] and [to] at [progress] from 0 to 1, for a data change animation. Pass an eased
     * progress, for example from [io.github.yuroyami.kiteplot.interact.Motion.fastOutSlowIn]. Progress 0 is the
     * scene of [from], and 1 the scene of [to].
     *
     * Frames between the ends are not cached. Both builds are, so a frame runs only view, layout and scene.
     */
    @ExperimentalKitePlotApi
    public fun tween(
        from: PlotSpec,
        to: PlotSpec,
        progress: Double,
        width: Float,
        height: Float,
        dark: Boolean = false,
        pixelScale: Float = 1f,
        view: PlotView = PlotView.Initial,
        rules: ViewRules = ViewRules.Default,
    ): Scene {
        if (progress >= 1.0) return scene(to, width, height, dark, pixelScale, view, rules)
        if (progress <= 0.0) return scene(from, width, height, dark, pixelScale, view, rules)
        val a = build(from, dark)
        val b = build(to, dark)
        val mixed = ViewStage.apply(Tween.between(a.closedOver(view.hidden), b.closedOver(view.hidden), progress), view, rules)
        val lay = layoutEngine.layout(mixed, width, height)
        // Ticks of both ends, merged by label: shared ticks slide, the others fade out or in.
        val endsKey = listOf(a, b, view, rules, width, height)
        if (tweenEndsFor != endsKey) {
            tweenEnds = layoutEngine.layout(ViewStage.apply(a, view, rules), width, height) to
                layoutEngine.layout(ViewStage.apply(b, view, rules), width, height)
            tweenEndsFor = endsKey
        }
        val (la, lb) = tweenEnds!!
        val faded = lay.withTicks(
            TickFade.merge(la.bottomTicks, lb.bottomTicks, lay.bottomScale, progress),
            TickFade.merge(la.leftTicks, lb.leftTicks, lay.leftScale, progress),
        )
        return writer.write(mixed, faded, pixelScale)
    }

    private var tweenEndsFor: List<Any>? = null
    private var tweenEnds: Pair<LayoutResult, LayoutResult>? = null

    private fun build(spec: PlotSpec, dark: Boolean): BuiltPlot {
        val theme = spec.theme ?: fallbackTheme ?: Theme.default(dark)
        // A stream spec stays equal while its ring fills, so the stamp of the rings decides when to build again.
        val stamp = if (spec.layers.any { it.stream != null }) live.stamp(spec.layers) else 0L
        // The same spec object is the common case, and finding it reads no data. Equal specs compare their rows.
        val at = builds.indexOfFirst { it.spec === spec && it.theme == theme }.takeIf { it >= 0 }
            ?: builds.indexOfFirst { it.theme == theme && it.spec == spec }
        if (at >= 0) {
            val kept = builds.removeAt(at)
            if (kept.stamp == stamp) {
                builds.addLast(CachedBuild(spec, theme, stamp, kept.plot))
                return kept.plot
            }
        }
        val b = Builder.build(spec, theme, live)
        buildRuns++
        builds.addLast(CachedBuild(spec, theme, stamp, b))
        while (builds.size > 2) builds.removeFirst()
        return b
    }

    /**
     * The mark nearest to the scene point ([x], [y]) in the last scene, within [radius] scene units. A bar is hit
     * when the point is inside it.
     *
     * When [previous] is still within [radius], it stays the result unless another mark is [hysteresis] units
     * closer. So the target does not flicker between two marks at almost the same distance.
     */
    public fun nearest(x: Float, y: Float, radius: Float = 24f, previous: PlotHit? = null, hysteresis: Float = 2f): PlotHit? {
        val tester = tester() ?: return null
        val hit = tester.nearest(x, y, radius) ?: return null
        if (previous == null || previous.key == hit.key) return hit
        val kept = tester.nearest(previous.x, previous.y, 0.5f)?.takeIf { it.key == previous.key } ?: return hit
        val keptDistance = kotlin.math.hypot(kept.x - x, kept.y - y)
        return if (keptDistance <= radius && hit.distance > keptDistance - hysteresis) PlotHit(kept.key, kept.row, kept.x, kept.y, keptDistance, kept.text) else hit
    }

    /** For each shown series, the row nearest to scene x [x] in the last scene: the rows of a shared tooltip. */
    public fun atX(x: Float): List<PlotHit> = tester()?.atX(x) ?: emptyList()

    /** The marks of the last scene whose middle lies in [area], for a brush. It finds every mark, also in very large plots. */
    public fun marksIn(area: io.github.yuroyami.kiteplot.scene.SceneRect): Set<MarkKey> = tester()?.within(area) ?: emptySet()

    private fun tester(): HitTester? {
        if (scene == null) return null
        return tester?.takeIf { it.isFor(frames) } ?: HitTester(frames).also { tester = it }
    }

    private var tester: HitTester? = null

    /** How many rows the hover calls on the last scene looked at. A test reads it to check that hover stays fast. */
    internal val hoverRowsRead: Long get() = tester?.rowsRead ?: 0

    /**
     * A plain-language summary of the last plot for screen readers: the type, the title, the series, the axis
     * ranges, the trend, extremes and last value of each series, and the values the plot does not show. The
     * description of the spec replaces it when there is one.
     */
    public fun summary(): String = viewed?.let { Summary.of(it) } ?: "Empty plot."
}

private class CachedBuild(val spec: PlotSpec, val theme: Theme, val stamp: Long, val plot: BuiltPlot)

/** The scene of this spec, built once with a new [PlotPipeline]. */
@ExperimentalKitePlotApi
public fun PlotSpec.toScene(
    width: Float,
    height: Float,
    dark: Boolean = false,
    shaper: TextShaper = TextShaper.Monospace,
    pixelScale: Float = 1f,
): Scene = PlotPipeline(shaper).scene(this, width, height, dark, pixelScale)

/** One entry of a legend: the series it stands for, the label to show, its color, and whether the view hides it. */
public class LegendItem(public val series: String, public val label: Label, public val color: PlotColor, public val hidden: Boolean) {
    override fun equals(other: Any?): Boolean =
        other is LegendItem && other.series == series && other.label == label && other.color == color && other.hidden == hidden

    override fun hashCode(): Int = (series.hashCode() * 31 + color.hashCode()) * 31 + hidden.hashCode()
    override fun toString(): String = "LegendItem($label${if (hidden) ", hidden" else ""})"
}
