/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.pipeline

import io.github.yuroyami.kiteplot.ExperimentalKitePlotApi
import io.github.yuroyami.kiteplot.PlotSpec
import io.github.yuroyami.kiteplot.lod.M4
import io.github.yuroyami.kiteplot.scene.Scene
import io.github.yuroyami.kiteplot.text.CachingTextShaper
import io.github.yuroyami.kiteplot.text.TextShaper
import io.github.yuroyami.kiteplot.theme.Theme

/**
 * Turns a [PlotSpec] into a [Scene] in cached stages: build (data, stats, positions, scales), layout (text,
 * ticks, panels) and scene. Each stage runs again only when its own inputs change:
 * - a new spec or theme runs every stage,
 * - a new size runs layout and scene,
 * - the same spec, theme and size reuse the last scene.
 *
 * A pipeline is not thread-safe. The Compose host runs it off the main thread and keeps the latest result.
 */
public class PlotPipeline(
    private val shaper: TextShaper = TextShaper.Monospace,
    /** Lines with more points than this are reduced with [M4]. `Int.MAX_VALUE` draws every point. */
    lodThreshold: Int = M4.THRESHOLD,
) {
    private val text = CachingTextShaper(shaper)
    private val layoutEngine = LayoutEngine(text)
    private val writer = SceneWriter(layoutEngine, lodThreshold)

    private var builtFor: Pair<PlotSpec, Theme>? = null
    private var built: BuiltPlot? = null
    private var laidFor: Triple<BuiltPlot, Float, Float>? = null
    private var laid: LayoutResult? = null
    private var sceneScale = 0f
    private var scene: Scene? = null

    /** How many times each stage ran. Tests read it to check the caching. */
    public var buildRuns: Int = 0
        private set
    public var layoutRuns: Int = 0
        private set
    public var sceneRuns: Int = 0
        private set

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
    public fun scene(spec: PlotSpec, width: Float, height: Float, dark: Boolean = false, pixelScale: Float = 1f): Scene {
        require(width > 0f && height > 0f) { "a plot needs a positive size, got $width by $height" }
        require(pixelScale > 0f) { "pixelScale must be positive, got $pixelScale" }
        val theme = spec.theme ?: Theme.default(dark)
        val key = spec to theme
        if (builtFor != key) {
            built = Builder.build(spec, theme)
            builtFor = key
            buildRuns++
        }
        val b = built!!
        val layoutKey = Triple(b, width, height)
        if (laidFor != layoutKey) {
            laid = layoutEngine.layout(b, width, height)
            laidFor = layoutKey
            layoutRuns++
            scene = null
        }
        if (sceneScale != pixelScale) scene = null
        sceneScale = pixelScale
        return scene ?: writer.write(b, laid!!, pixelScale).also { scene = it; sceneRuns++ }
    }

    /** A plain-language summary of the last plot for screen readers. */
    public fun summary(): String {
        val b = built ?: return "Empty plot."
        b.spec.description?.let { return it }
        val parts = ArrayList<String>()
        parts += (b.spec.title ?: "Plot") + "."
        for (layer in b.layers) {
            val kind = layer.spec.mark.name.lowercase()
            parts += "${layer.spec.name.replaceFirstChar { it.uppercase() }}: $kind with ${layer.n} ${if (layer.n == 1) "value" else "values"}."
        }
        b.diagnostics.summary()?.let { parts += "$it." }
        return parts.joinToString(" ")
    }
}

/** The scene of this spec, built once with a new [PlotPipeline]. */
@ExperimentalKitePlotApi
public fun PlotSpec.toScene(
    width: Float,
    height: Float,
    dark: Boolean = false,
    shaper: TextShaper = TextShaper.Monospace,
    pixelScale: Float = 1f,
): Scene = PlotPipeline(shaper).scene(this, width, height, dark, pixelScale)
