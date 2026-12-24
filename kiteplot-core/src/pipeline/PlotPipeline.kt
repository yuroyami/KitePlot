/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.pipeline

import io.github.yuroyami.kiteplot.CoordSpec
import io.github.yuroyami.kiteplot.ExperimentalKitePlotApi
import io.github.yuroyami.kiteplot.PlotSpec
import io.github.yuroyami.kiteplot.format.PlotLocale
import io.github.yuroyami.kiteplot.guide.TickFade
import io.github.yuroyami.kiteplot.interact.Motion
import io.github.yuroyami.kiteplot.interact.PlotView
import io.github.yuroyami.kiteplot.interact.ViewRules
import io.github.yuroyami.kiteplot.lod.M4
import io.github.yuroyami.kiteplot.mark.MarkFrame
import io.github.yuroyami.kiteplot.scene.Scene
import io.github.yuroyami.kiteplot.text.CachingTextShaper
import io.github.yuroyami.kiteplot.text.TextShaper
import io.github.yuroyami.kiteplot.theme.Theme

/**
 * Turns a [PlotSpec] into a [PlotFrame] in cached stages: build (data, stats, positions, scales), view (zoom,
 * hidden series), layout (text, ticks, panels) and scene. Each stage runs again only when its own inputs change:
 * - a new spec or theme runs every stage,
 * - a new [PlotView] runs view, layout and scene, so a pan does not read the data again,
 * - a new size runs layout and scene,
 * - the same inputs reuse the last frame.
 *
 * A pipeline is not thread-safe: use one thread at a time. Its frames are safe to read on any thread.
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

    /**
     * How much the margins hold still while the view moves. With 1 they only grow, so the plot area stays calm under a finger, and
     * with 0 they fit the labels. Values between lead back from the held margins to the fitting ones.
     */
    public var marginHold: Float = 0f
    private val margins = HeldMargins()
    private var viewedFor: Triple<BuiltPlot, PlotView, ViewRules>? = null
    private var viewed: BuiltPlot? = null
    private var laidFor: List<Any>? = null
    private var laidOf: BuiltPlot? = null
    private var laid: LayoutResult? = null
    private var marks: List<MarkFrame> = emptyList()
    private var settled: PlotFrame? = null
    private var settledScale = 0f

    /**
     * The theme of specs that have none, for example one that follows the app theme. Null uses the default
     * light or dark theme.
     */
    public var fallbackTheme: Theme? = null

    /** The locale of specs that have none, for example the one of the device. */
    public var fallbackLocale: PlotLocale = PlotLocale.English

    /** How many times each stage ran. Tests read it to check the caching. */
    public var buildRuns: Int = 0
        private set
    public var layoutRuns: Int = 0
        private set
    public var sceneRuns: Int = 0
        private set

    /** The last frame that [frame] or [tween] made, or null before the first one. */
    public var last: PlotFrame? = null
        private set

    /** Code points that no font could draw, over all text measured so far. */
    public val missingCodePoints: Set<Int> get() = text.missingCodePoints

    /**
     * Forgets the size of every text, so the next frame measures again. Call it when the fonts behind the text
     * shaper changed, for example after a web font loaded.
     */
    public fun remeasureText() {
        text.clear()
        laidFor = null
        tweenEndsFor = null
    }

    /**
     * The frame of [spec] at [width] by [height] scene units. [dark] picks the default theme when the spec has
     * none. [pixelScale] is the number of output pixels per scene unit; long lines are reduced to that pixel grid.
     * The same inputs give the same frame object again.
     *
     * @throws io.github.yuroyami.kiteplot.PlotSpecException when the spec can not be built, for example when two
     *   layers need different kinds of x scale.
     */
    public fun frame(
        spec: PlotSpec,
        width: Float,
        height: Float,
        dark: Boolean = false,
        pixelScale: Float = 1f,
        view: PlotView = PlotView.Initial,
        rules: ViewRules = ViewRules.Default,
    ): PlotFrame {
        require(width > 0f && height > 0f) { "a plot needs a positive size, got $width by $height" }
        require(pixelScale > 0f) { "pixelScale must be positive, got $pixelScale" }
        val built = build(spec, dark)
        val viewKey = Triple(built, view, rules)
        if (viewedFor != viewKey) {
            viewed = ViewStage.apply(built, view, rules)
            viewedFor = viewKey
        }
        val b = viewed!!
        val layoutKey = listOf<Any>(b, width, height, marginHold)
        if (laidFor != layoutKey) {
            val before = laid?.takeIf { laidOf === built && it.width == width && it.height == height }?.margins
            laid = calm(b, layoutEngine.layout(b, width, height), listOf(built, width, height), before)
            laidOf = built
            marks = MarkFrame.all(b, laid!!)
            laidFor = layoutKey
            layoutRuns++
            settled = null
        }
        if (settledScale != pixelScale) settled = null
        settledScale = pixelScale
        val frame = settled ?: PlotFrame(writer.write(b, laid!!, pixelScale, marks, view.drawings), view, built, b, laid!!, marks).also { settled = it; sceneRuns++ }
        last = frame
        return frame
    }

    /**
     * The scene of [frame] with the same parameters, for a plot that is only drawn.
     *
     * @throws io.github.yuroyami.kiteplot.PlotSpecException when the spec can not be built.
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
    ): Scene = frame(spec, width, height, dark, pixelScale, view, rules).scene

    /**
     * The frame between [from] and [to] at [progress] from 0 to 1, for a data change animation. Pass an eased
     * progress, for example from [io.github.yuroyami.kiteplot.interact.Motion.fastOutSlowIn]. Progress 0 is the
     * frame of [from], and 1 the frame of [to].
     *
     * With [stagger], the marks start one after another from left to right. Pass the linear progress then, over
     * [io.github.yuroyami.kiteplot.interact.Motion.MAX_STAGGER_MILLIS]. Each mark gets its own easing.
     *
     * Frames between the ends are not cached. Both builds are, so each one runs only view, layout and scene.
     */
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
        stagger: Boolean = false,
    ): PlotFrame {
        if (progress >= 1.0) return frame(to, width, height, dark, pixelScale, view, rules)
        if (progress <= 0.0) return frame(from, width, height, dark, pixelScale, view, rules)
        val eased = if (stagger) Motion.fastOutSlowIn(progress) else progress
        val a = build(from, dark)
        val b = build(to, dark)
        val mixed = ViewStage.apply(tweenOf(a, b, view.hidden).at(eased, if (stagger) progress else null), view, rules)
        // Ticks of both ends, merged by label: shared ticks slide, the others fade out or in.
        val endsKey = listOf(a, b, view, rules, width, height)
        if (tweenEndsFor != endsKey) {
            tweenEnds = layoutEngine.layout(ViewStage.apply(a, view, rules), width, height) to
                layoutEngine.layout(ViewStage.apply(b, view, rules), width, height)
            tweenEndsFor = endsKey
        }
        val (la, lb) = tweenEnds!!
        val lay = layoutEngine.layout(mixed, width, height)
            .withTicks { axis -> TickFade.merge(la.axis(axis.side)?.takeIf { it.scale.kind == axis.scale.kind && it.countsIn == lb.axis(axis.side)?.countsIn }?.ticks, lb.axis(axis.side)?.ticks, axis.scale, eased) }
        val marks = MarkFrame.all(mixed, lay)
        return PlotFrame(writer.write(mixed, lay, pixelScale, marks, view.drawings), view, b, mixed, lay, marks).also { last = it }
    }

    // [fitted] with the margins that [marginHold] asks for.
    private fun calm(plot: BuiltPlot, fitted: LayoutResult, key: Any, before: FloatArray?): LayoutResult {
        // Equal units on both axes set the margins there, not the labels.
        if ((plot.spec.coord as? CoordSpec.Cartesian)?.equalAspect != false) return fitted
        val needed = fitted.margins
        val held = margins.of(needed, marginHold, key, before)
        return if (needed.indices.all { held[it] - needed[it] < 0.01f }) fitted else layoutEngine.layout(plot, fitted.width, fitted.height, held)
    }

    // Matching the rows of two plots takes longer than one frame, so all frames of an animation share it.
    private fun tweenOf(a: BuiltPlot, b: BuiltPlot, hidden: Set<String>): Tween {
        val key = Triple(a, b, hidden)
        tween?.let { if (tweenFor == key) return it }
        return Tween(a.closedOver(hidden), b.closedOver(hidden)).also { tween = it; tweenFor = key }
    }

    private var tweenFor: Triple<BuiltPlot, BuiltPlot, Set<String>>? = null
    private var tween: Tween? = null
    private var tweenEndsFor: List<Any>? = null
    private var tweenEnds: Pair<LayoutResult, LayoutResult>? = null

    /**
     * Reads the data of [spec] and trains its scales, so the next [frame] of it only has to draw. It calls [pause] after each small step,
     * at least about every 4,000 rows, so a large plot does not hold a thread that has other work, such as the one thread of a web page:
     *
     * ```
     * var start = TimeSource.Monotonic.markNow()
     * pipeline.prepare(spec) { if (start.elapsedNow() > 4.milliseconds) { yield(); start = TimeSource.Monotonic.markNow() } }
     * ```
     *
     * A stat, such as a density, runs in one step for each layer. [frame] can run during a pause, for example with the spec before.
     */
    public suspend fun prepare(spec: PlotSpec, dark: Boolean = false, pause: suspend () -> Unit) {
        val theme = spec.theme ?: fallbackTheme ?: Theme.default(dark)
        val locale = fallbackLocale
        if (spec.isLive || built(spec, theme, locale, 0L) != null) return
        val steps = Steps(pause)
        val plot = Builder.buildIn(steps, spec, theme, null, locale)
        for (layer in plot.layers) layer.prepare(steps)
        keep(CachedBuild(spec, theme, locale, 0L, plot))
    }

    private fun build(spec: PlotSpec, dark: Boolean): BuiltPlot {
        val theme = spec.theme ?: fallbackTheme ?: Theme.default(dark)
        // A stream spec stays equal while its ring fills, so the stamp of the rings decides when to build again.
        val stamp = if (spec.layers.any { it.stream != null }) live.stamp(spec.layers) else 0L
        return built(spec, theme, fallbackLocale, stamp)
            ?: Builder.build(spec, theme, live, fallbackLocale).also { keep(CachedBuild(spec, theme, fallbackLocale, stamp, it)) }
    }

    // The build of [spec] that is still there, or null.
    private fun built(spec: PlotSpec, theme: Theme, locale: PlotLocale, stamp: Long): BuiltPlot? {
        // The same spec object is the common case, and finding it reads no data. Equal specs compare their rows.
        val at = builds.indexOfFirst { it.spec === spec && it.theme == theme && it.locale == locale }.takeIf { it >= 0 }
            ?: builds.indexOfFirst { it.theme == theme && it.locale == locale && it.spec == spec }
        if (at < 0) return null
        val kept = builds.removeAt(at)
        if (kept.stamp != stamp) return null
        builds.addLast(CachedBuild(spec, theme, locale, stamp, kept.plot))
        return kept.plot
    }

    private fun keep(build: CachedBuild) {
        buildRuns++
        builds.addLast(build)
        while (builds.size > 2) builds.removeFirst()
    }
}

private class CachedBuild(val spec: PlotSpec, val theme: Theme, val locale: PlotLocale, val stamp: Long, val plot: BuiltPlot)

/** The scene of this spec, built once with a new [PlotPipeline]. */
@ExperimentalKitePlotApi
public fun PlotSpec.toScene(
    width: Float,
    height: Float,
    dark: Boolean = false,
    shaper: TextShaper = TextShaper.Monospace,
    pixelScale: Float = 1f,
    view: PlotView = PlotView.Initial,
): Scene = PlotPipeline(shaper).scene(this, width, height, dark, pixelScale, view = view)
