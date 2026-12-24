/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.pipeline

import io.github.yuroyami.kiteplot.BatchPool
import io.github.yuroyami.kiteplot.PanelDrawScope
import io.github.yuroyami.kiteplot.coord.Cartesian
import io.github.yuroyami.kiteplot.coord.Polar
import io.github.yuroyami.kiteplot.lod.M4
import io.github.yuroyami.kiteplot.interact.PlotDrawing
import io.github.yuroyami.kiteplot.mark.MarkCanvas
import io.github.yuroyami.kiteplot.mark.MarkFrame
import io.github.yuroyami.kiteplot.mark.StreamPool
import io.github.yuroyami.kiteplot.mark.shape
import io.github.yuroyami.kiteplot.scene.Clip
import io.github.yuroyami.kiteplot.scene.Layer
import io.github.yuroyami.kiteplot.scene.RectBatch
import io.github.yuroyami.kiteplot.scene.Scene
import io.github.yuroyami.kiteplot.scene.SceneItem
import io.github.yuroyami.kiteplot.scene.ScenePath

/** Turns a built plot and its layout into a scene. */
internal class SceneWriter(private val layout: LayoutEngine, private val lodThreshold: Int = M4.THRESHOLD) {
    private val streams = StreamPool()
    private val batches = BatchPool()

    /** The scene of [plot] in [lay]. [frames] places the marks of its layers. */
    fun write(plot: BuiltPlot, lay: LayoutResult, pixelScale: Float, frames: List<MarkFrame> = MarkFrame.all(plot, lay), drawings: List<PlotDrawing> = emptyList()): Scene {
        streams.nextFrame()
        batches.nextFrame()
        val theme = plot.theme
        val panel = lay.panel
        val layers = ArrayList<Layer>()

        val bg = ArrayList<SceneItem>()
        if (theme.background.alpha > 0) bg += RectBatch(floatArrayOf(0f, 0f, lay.width, lay.height), intArrayOf(theme.background.argb))
        if (theme.panelBackground.alpha > 0) bg += RectBatch(floatArrayOf(panel.left, panel.top, panel.right, panel.bottom), intArrayOf(theme.panelBackground.argb))
        layers += Layer("background", bg)

        layers += layer("grid") { out -> lay.polar?.grid(panel, out); lay.axes.forEach { it.grid(panel, out) } }
        val clip = clipOf(lay, theme.pointSize)
        if (plot.spec.hooks.any { !it.above }) layers += Layer("behind", hooks(plot, lay, above = false), clip = clip)
        val anchors = ArrayList<SceneItem>()
        val canvas = MarkCanvas(layout, pixelScale, lodThreshold, streams, batches, anchors)
        for (frame in frames) with(frame.spec.shape) { frame.draw(canvas) }
        layers += Layer("marks", canvas.items, clip = clip)
        if (plot.spec.hooks.any { it.above }) layers += Layer("above", hooks(plot, lay, above = true), clip = clip)
        if (drawings.isNotEmpty()) DrawingSpace.of(plot, lay)?.let { layers += Layer("drawings", it.draw(drawings, layout), clip = clip) }
        layers += layer("axes") { out -> lay.axes.forEach { it.marks(panel, out) } }
        layers += layer("text") { out ->
            out += lay.header
            lay.axes.forEach { it.texts(panel, out) }
            lay.polar?.texts(panel, lay.width, lay.height, out)
        }
        lay.legendBox?.let { box -> layers += layer("legend") { lay.legend.draw(plot, lay.coords, panel, box.left, box.top, it, anchors) } }
        layers += Layer("semantics", anchors)
        return Scene(lay.width, lay.height, layers)
    }

    // Marks of a polar plot stop at the circle, with room for a whole marker on its edge. A pie has labels around it.
    private fun clipOf(lay: LayoutResult, pointSize: Float): Clip? {
        if (lay.coords is Cartesian) return Clip.Rect(lay.panel)
        val polar = lay.coords as? Polar ?: return Clip.Shape(WarpedAxes.outline(lay.coords, lay.panel))
        if (polar.thetaFromV) return null
        return Clip.Shape(ScenePath.build { circle(polar.centerX(lay.panel), polar.centerY(lay.panel), polar.radius(lay.panel) + pointSize) })
    }

    private inline fun layer(id: String, fill: (MutableList<SceneItem>) -> Unit): Layer = Layer(id, ArrayList<SceneItem>().also(fill))

    private fun hooks(plot: BuiltPlot, lay: LayoutResult, above: Boolean): List<SceneItem> {
        val out = ArrayList<SceneItem>()
        val scope = PanelDrawScope(plot, lay.coords, lay.panel, plot.theme, layout.shaper, out)
        for (h in plot.spec.hooks) if (h.above == above) h.block(scope)
        return out
    }
}
