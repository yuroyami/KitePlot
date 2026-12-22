/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.pipeline

import io.github.yuroyami.kiteplot.Label
import io.github.yuroyami.kiteplot.LegendPosition
import io.github.yuroyami.kiteplot.color.PlotColor
import io.github.yuroyami.kiteplot.coord.Polar
import io.github.yuroyami.kiteplot.lod.M4
import io.github.yuroyami.kiteplot.mark.LegendKey
import io.github.yuroyami.kiteplot.mark.MarkCanvas
import io.github.yuroyami.kiteplot.mark.MarkFrame
import io.github.yuroyami.kiteplot.mark.StreamPool
import io.github.yuroyami.kiteplot.mark.shape
import io.github.yuroyami.kiteplot.mark.stroke
import io.github.yuroyami.kiteplot.scene.Layer
import io.github.yuroyami.kiteplot.scene.PointBatch
import io.github.yuroyami.kiteplot.scene.PolylineBatch
import io.github.yuroyami.kiteplot.scene.RasterImage
import io.github.yuroyami.kiteplot.scene.RectBatch
import io.github.yuroyami.kiteplot.scene.Scene
import io.github.yuroyami.kiteplot.scene.SceneItem
import io.github.yuroyami.kiteplot.scene.SceneRect
import io.github.yuroyami.kiteplot.scene.SemanticAnchor
import io.github.yuroyami.kiteplot.scene.Stroke
import io.github.yuroyami.kiteplot.scene.TextAnchor
import io.github.yuroyami.kiteplot.scene.TextRun
import io.github.yuroyami.kiteplot.scene.TextStyle
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

private val TOP_START = TextAnchor(TextAnchor.Horizontal.Start, TextAnchor.Vertical.Top)
private val TOP_END = TextAnchor(TextAnchor.Horizontal.End, TextAnchor.Vertical.Top)
private val BOTTOM_START = TextAnchor(TextAnchor.Horizontal.Start, TextAnchor.Vertical.Bottom)

/** Turns a built plot and its layout into a scene. */
internal class SceneWriter(private val layout: LayoutEngine, private val lodThreshold: Int = M4.THRESHOLD) {
    private val streams = StreamPool()

    /** The scene of [plot] in [lay]. [frames] places the marks of its layers. */
    fun write(plot: BuiltPlot, lay: LayoutResult, pixelScale: Float, frames: List<MarkFrame> = MarkFrame.all(plot, lay)): Scene {
        streams.nextFrame()
        val theme = plot.theme
        val t = theme.typography
        val panel = lay.panel
        val layers = ArrayList<Layer>()

        val bg = ArrayList<SceneItem>()
        if (theme.background.alpha > 0) bg += RectBatch(floatArrayOf(0f, 0f, lay.width, lay.height), intArrayOf(theme.background.argb))
        if (theme.panelBackground.alpha > 0) bg += RectBatch(floatArrayOf(panel.left, panel.top, panel.right, panel.bottom), intArrayOf(theme.panelBackground.argb))
        layers += Layer("background", bg)

        layers += Layer("grid", grid(plot, lay))
        val clip = if (lay.coords is Polar) null else panel
        if (plot.spec.hooks.any { !it.above }) layers += Layer("behind", hooks(plot, lay, above = false), clip = clip)
        val anchors = ArrayList<SceneItem>()
        val canvas = MarkCanvas(layout, pixelScale, lodThreshold, streams, anchors)
        for (frame in frames) with(frame.spec.shape) { frame.draw(canvas) }
        layers += Layer("marks", canvas.items, clip = clip)
        if (plot.spec.hooks.any { it.above }) layers += Layer("above", hooks(plot, lay, above = true), clip = clip)
        layers += Layer("axes", axes(plot, lay))
        layers += Layer("text", texts(plot, lay))
        if (lay.legendBox != null) layers += Layer("legend", legend(plot, lay, anchors))
        layers += Layer("semantics", anchors)
        // Math labels become glyph runs and paths only here, after the layout measured them whole.
        return Scene(lay.width, lay.height, io.github.yuroyami.kiteplot.text.math.MathText.expand(layers, layout.shaper))
    }

    private fun hooks(plot: BuiltPlot, lay: LayoutResult, above: Boolean): List<SceneItem> {
        val out = ArrayList<SceneItem>()
        val scope = io.github.yuroyami.kiteplot.PanelDrawScope(plot, lay.coords, lay.panel, plot.theme, out)
        for (h in plot.spec.hooks) if (h.above == above) h.block(scope)
        return out
    }

    // Guides.

    // A tick line that fades during an animation, in its own batch with its own alpha.
    private fun fadedLine(x0: Float, y0: Float, x1: Float, y1: Float, color: PlotColor, a: Float, width: Float, dash: FloatArray?): SceneItem =
        PolylineBatch(floatArrayOf(x0, y0, x1, y1), intArrayOf(0), stroke(color.withAlpha(color.alpha / 255f * a), width, dash))

    private fun faded(style: TextStyle, a: Float): TextStyle =
        if (a >= 1f) style else TextStyle(style.size, style.color.withAlpha(style.color.alpha / 255f * a), style.weight, style.family, style.italic)

    private fun snap(v: Float): Float = floor(v) + 0.5f

    private fun grid(plot: BuiltPlot, lay: LayoutResult): List<SceneItem> {
        val theme = plot.theme
        val panel = lay.panel
        val out = ArrayList<SceneItem>()
        val coords = lay.coords
        if (coords is Polar) {
            if (coords.thetaFromV || !theme.gridMajor.visible) return out
            val rings = plot.y.ticks(coords.radius(panel), false)
            val pts = ArrayList<Float>()
            val starts = ArrayList<Int>()
            for (v in rings.positions) {
                starts += pts.size / 2
                circle(coords, panel, v, pts)
            }
            val spokes = plot.x.ticks((coords.radius(panel) * 6.28f), true)
            val buf = FloatArray(4)
            for (u in spokes.positions) {
                starts += pts.size / 2
                coords.forward(u, 0.0, panel, buf, 0); coords.forward(u, 1.0, panel, buf, 2)
                pts += buf[0]; pts += buf[1]; pts += buf[2]; pts += buf[3]
            }
            if (starts.isNotEmpty()) out += PolylineBatch(pts.toFloatArray(), starts.toIntArray(), stroke(theme.gridMajor.color, theme.gridMajor.width))
            return out
        }
        if (!theme.gridMajor.visible) return out
        val pts = ArrayList<Float>()
        val starts = ArrayList<Int>()
        val g = theme.gridMajor
        lay.bottomTicks?.let { ticks ->
            for (i in ticks.positions.indices) {
                val x = snap((panel.left + ticks.positions[i] * panel.width).toFloat())
                val a = ticks.alphaAt(i)
                if (a < 1f) out += fadedLine(x, panel.top, x, panel.bottom, g.color, a, g.width, g.dash) else {
                    starts += pts.size / 2
                    pts += x; pts += panel.top; pts += x; pts += panel.bottom
                }
            }
        }
        lay.leftTicks?.let { ticks ->
            for (i in ticks.positions.indices) {
                val y = snap((panel.bottom - ticks.positions[i] * panel.height).toFloat())
                val a = ticks.alphaAt(i)
                if (a < 1f) out += fadedLine(panel.left, y, panel.right, y, g.color, a, g.width, g.dash) else {
                    starts += pts.size / 2
                    pts += panel.left; pts += y; pts += panel.right; pts += y
                }
            }
        }
        if (starts.isNotEmpty()) out += PolylineBatch(pts.toFloatArray(), starts.toIntArray(), stroke(g.color, g.width, g.dash))
        return out
    }

    private fun circle(coords: Polar, panel: SceneRect, v: Double, pts: MutableList<Float>) {
        val buf = FloatArray(2)
        val n = 96
        for (i in 0..n) {
            coords.forward(i.toDouble() / n, v, panel, buf, 0)
            pts += buf[0]; pts += buf[1]
        }
    }

    private fun axes(plot: BuiltPlot, lay: LayoutResult): List<SceneItem> {
        val theme = plot.theme
        val panel = lay.panel
        val out = ArrayList<SceneItem>()
        if (lay.coords is Polar) return out
        val pts = ArrayList<Float>()
        val starts = ArrayList<Int>()
        val tl = theme.tickLength
        if (lay.bottomTicks != null && theme.axisLine.visible) {
            starts += pts.size / 2
            val y = snap(panel.bottom)
            pts += panel.left; pts += y; pts += panel.right; pts += y
        }
        if (lay.leftTicks != null && theme.axisLine.visible) {
            starts += pts.size / 2
            val x = snap(panel.left)
            pts += x; pts += panel.top; pts += x; pts += panel.bottom
        }
        if (lay.rightTicks != null && theme.axisLine.visible) {
            starts += pts.size / 2
            val x = snap(panel.right)
            pts += x; pts += panel.top; pts += x; pts += panel.bottom
        }
        if (theme.tick.visible && tl > 0f) lay.rightTicks?.let { ticks ->
            for (i in ticks.positions.indices) {
                val y = snap((panel.bottom - ticks.positions[i] * panel.height).toFloat())
                starts += pts.size / 2
                pts += panel.right; pts += y; pts += panel.right + tl; pts += y
            }
        }
        if (theme.tick.visible && tl > 0f) {
            val c = theme.axisLine
            lay.bottomTicks?.let { ticks ->
                for (i in ticks.positions.indices) {
                    val x = snap((panel.left + ticks.positions[i] * panel.width).toFloat())
                    val a = ticks.alphaAt(i)
                    if (a < 1f) out += fadedLine(x, panel.bottom, x, panel.bottom + tl, c.color, a, c.width, null) else {
                        starts += pts.size / 2
                        pts += x; pts += panel.bottom; pts += x; pts += panel.bottom + tl
                    }
                }
            }
            lay.leftTicks?.let { ticks ->
                for (i in ticks.positions.indices) {
                    val y = snap((panel.bottom - ticks.positions[i] * panel.height).toFloat())
                    val a = ticks.alphaAt(i)
                    if (a < 1f) out += fadedLine(panel.left - tl, y, panel.left, y, c.color, a, c.width, null) else {
                        starts += pts.size / 2
                        pts += panel.left - tl; pts += y; pts += panel.left; pts += y
                    }
                }
            }
        }
        if (starts.isNotEmpty()) out += PolylineBatch(pts.toFloatArray(), starts.toIntArray(), stroke(theme.axisLine.color, theme.axisLine.width))
        return out
    }

    private fun texts(plot: BuiltPlot, lay: LayoutResult): List<SceneItem> {
        val theme = plot.theme
        val t = theme.typography
        val s = theme.spacing
        val panel = lay.panel
        val out = ArrayList<SceneItem>()
        var y = s
        plot.spec.title?.let {
            out += TextRun(it.markup, s, y, t.title, TOP_START)
            y += layout.h(it.markup, t.title) + s / 2
        }
        plot.spec.subtitle?.let { out += TextRun(it.markup, s, y, t.subtitle, TOP_START) }
        plot.spec.caption?.let { out += TextRun(it.markup, s, lay.height - s, t.caption, BOTTOM_START) }

        val tl = plot.theme.tickLength
        lay.bottomTicks?.takeIf { !lay.bottomLabelsHidden }?.let { ticks ->
            for (i in ticks.positions.indices) {
                val x = (panel.left + ticks.positions[i] * panel.width).toFloat()
                val style = faded(t.tickLabel, ticks.alphaAt(i))
                out += if (lay.rotateBottom) {
                    TextRun(ticks.labels[i], x, panel.bottom + tl + 4f, style, TextAnchor(TextAnchor.Horizontal.End, TextAnchor.Vertical.Middle), rotation = -45f)
                } else {
                    TextRun(ticks.labels[i], x, panel.bottom + tl + 3f, style, TextAnchor.TopCenter)
                }
            }
            ticks.context?.let { out += TextRun(it, panel.right, panel.bottom + tl + 4f + layout.h("0", t.tickLabel) + 2f, t.tickLabel, TOP_END) }
        }
        lay.leftTicks?.takeIf { !lay.leftLabelsHidden }?.let { ticks ->
            for (i in ticks.positions.indices) {
                val yy = (panel.bottom - ticks.positions[i] * panel.height).toFloat()
                out += TextRun(ticks.labels[i], panel.left - tl - 4f, yy, faded(t.tickLabel, ticks.alphaAt(i)), TextAnchor.MiddleEnd)
            }
        }
        lay.xTitle?.let { if (lay.bottomTicks != null) out += TextRun(it, (panel.left + panel.right) / 2, panel.bottom + tl + 4f + bottomLabelHeight(lay, t.tickLabel) + 4f, t.axisTitle, TextAnchor.TopCenter) }
        lay.yTitle?.let { if (lay.leftTicks != null) out += TextRun(it, s, (panel.top + panel.bottom) / 2, t.axisTitle, TextAnchor.TopCenter, rotation = -90f) }
        lay.rightTicks?.let { ticks ->
            for (i in ticks.positions.indices) {
                val yy = (panel.bottom - ticks.positions[i] * panel.height).toFloat()
                out += TextRun(ticks.labels[i], panel.right + tl + 4f, yy, faded(t.tickLabel, ticks.alphaAt(i)), TextAnchor.MiddleStart)
            }
        }
        // Turned a quarter clockwise, so the top of the text faces right and reads from top to bottom.
        lay.rightTitle?.let { out += TextRun(it, lay.rightTitleX, (panel.top + panel.bottom) / 2, t.axisTitle, TextAnchor.TopCenter, rotation = 90f) }

        val coords = lay.coords
        if (coords is Polar && !coords.thetaFromV) {
            // Angle labels around the circle.
            val spokes = plot.x.ticks(coords.radius(panel) * 6.28f, true)
            val buf = FloatArray(2)
            for (i in spokes.positions.indices) {
                coords.forward(spokes.positions[i], 1.0, panel, buf, 0)
                val cx = coords.centerX(panel)
                val cy = coords.centerY(panel)
                val dx = buf[0] - cx
                val dy = buf[1] - cy
                val len = kotlin.math.hypot(dx, dy).coerceAtLeast(1f)
                out += TextRun(spokes.labels[i], buf[0] + dx / len * 10f, buf[1] + dy / len * 10f, t.tickLabel, TextAnchor.Center)
            }
        }
        return out
    }

    private fun bottomLabelHeight(lay: LayoutResult, style: TextStyle): Float {
        val ticks = lay.bottomTicks ?: return 0f
        val base = layout.h("0", style)
        if (!lay.rotateBottom) return base + (if (ticks.context != null) base + 2f else 0f)
        val widest = ticks.labels.maxOfOrNull { layout.w(it, style) } ?: 0f
        return widest * 0.71f + base * 0.71f
    }

    // Each legend entry also gets an anchor with role "legend" and its label as key, so a host can toggle it.
    private fun legend(plot: BuiltPlot, lay: LayoutResult, anchors: MutableList<SceneItem>): List<SceneItem> {
        val box = lay.legendBox ?: return emptyList()
        val theme = plot.theme
        val style = theme.typography.legend
        val out = ArrayList<SceneItem>()
        val row = max(layout.h("Ag", style), 14f) + 4f
        lay.legend.colorbar?.let { bar ->
            val n = 64
            if (lay.legendPosition == LegendPosition.Bottom || lay.legendPosition == LegendPosition.Top) {
                val flat = IntArray(n) { i -> bar.scale.colormap.map((i + 0.5) / n).argb }
                out += RasterImage(flat, n, 1, SceneRect(box.left, box.top, box.right, box.top + 12f), smooth = true)
                val labels = colorbarLabels(bar)
                for ((k, pair) in labels.withIndex()) {
                    val p = bar.scale.norm.normalize(pair.first).toFloat()
                    val anchor = when (k) { 0 -> TOP_START; labels.lastIndex -> TOP_END; else -> TextAnchor.TopCenter }
                    out += TextRun(pair.second, box.left + p * box.width, box.top + 16f, style, anchor)
                }
                return out
            }
            val pixels = IntArray(n) { i -> bar.scale.colormap.map(1.0 - (i + 0.5) / n).argb }
            out += RasterImage(pixels, 1, n, SceneRect(box.left, box.top, box.left + 12f, box.bottom), smooth = true)
            for ((v, label) in colorbarLabels(bar)) {
                // Labels sit where the norm puts them, so they match the colors of a log or histogram norm.
                val p = bar.scale.norm.normalize(v).toFloat()
                out += TextRun(label, box.left + 18f, box.bottom - p * box.height, style, TextAnchor.MiddleStart)
            }
            return out
        }
        var x = box.left
        var y = box.top
        val vertical = lay.legendPosition == LegendPosition.Right || lay.legendPosition == LegendPosition.Inside
        for (e in lay.legend.entries) {
            val ew = 18f + 6f + layout.w(e.text, style) + 12f
            if (!vertical && x + ew > box.left + box.width + 1f && x > box.left) {
                x = box.left
                y += row
            }
            val cy = y + row / 2
            val dim = if (e.hidden) 0.3f else 1f
            out += key(plot, lay, e, x, cy, theme.pointSize, dim)
            anchors += SemanticAnchor(SceneRect(x, y, x + ew - 12f, y + row), "legend", Label(e.text).toString() + if (e.hidden) ", hidden" else "", series = e.series)
            out += TextRun(e.text, x + 24f, cy, if (e.hidden) TextStyle(style.size, style.color.withAlpha(style.color.alpha / 255f * dim), style.weight, style.family, style.italic) else style, TextAnchor.MiddleStart)
            if (vertical) y += row else x += ew
        }
        return out
    }

    // A legend key draws the mark itself, so it always matches: a dashed line stays dashed.
    private fun key(plot: BuiltPlot, lay: LayoutResult, e: LegendEntry, x: Float, cy: Float, pointSize: Float, dim: Float): SceneItem {
        val color = e.color.withAlpha(e.color.alpha / 255f * dim)
        val draw = e.custom?.legendKey ?: return keyShape(e, color, x, cy, pointSize)
        val out = ArrayList<SceneItem>()
        val scope = io.github.yuroyami.kiteplot.PanelDrawScope(plot, lay.coords, lay.panel, plot.theme, out)
        scope.color = color
        scope.draw(SceneRect(x, cy - 6f, x + 18f, cy + 6f))
        return io.github.yuroyami.kiteplot.scene.Group(out)
    }

    private fun keyShape(e: LegendEntry, color: PlotColor, x: Float, cy: Float, pointSize: Float): SceneItem = when (e.key) {
        LegendKey.Line ->
            PolylineBatch(floatArrayOf(x, cy, x + 18f, cy), intArrayOf(0), Stroke(color, e.lineWidth.coerceAtMost(4f), dash = e.dash))
        LegendKey.Dot -> PointBatch(e.shape, floatArrayOf(x + 9f, cy), floatArrayOf(min(pointSize, 12f)), intArrayOf(color.argb))
        LegendKey.Block -> RectBatch(floatArrayOf(x + 2f, cy - 6f, x + 16f, cy + 6f), intArrayOf(color.argb), floatArrayOf(2f))
    }
}
