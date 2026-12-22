/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.pipeline

import io.github.yuroyami.kiteplot.Label
import io.github.yuroyami.kiteplot.Aes
import io.github.yuroyami.kiteplot.ChannelSpec
import io.github.yuroyami.kiteplot.CoordSpec
import io.github.yuroyami.kiteplot.Curve
import io.github.yuroyami.kiteplot.LinkShape
import io.github.yuroyami.kiteplot.PieLabels
import io.github.yuroyami.kiteplot.StatSpec
import io.github.yuroyami.kiteplot.scene.FontWeight
import io.github.yuroyami.kiteplot.LegendPosition
import io.github.yuroyami.kiteplot.MarkKind
import io.github.yuroyami.kiteplot.PositionSpec
import io.github.yuroyami.kiteplot.ScaleKind
import io.github.yuroyami.kiteplot.color.PlotColor
import io.github.yuroyami.kiteplot.coord.Cartesian
import io.github.yuroyami.kiteplot.coord.Coordinates
import io.github.yuroyami.kiteplot.lod.M4
import io.github.yuroyami.kiteplot.lod.MinMaxIndex
import io.github.yuroyami.kiteplot.coord.Polar
import io.github.yuroyami.kiteplot.format.NumberFormat
import io.github.yuroyami.kiteplot.guide.AxisGuide
import io.github.yuroyami.kiteplot.guide.AxisTicks
import io.github.yuroyami.kiteplot.scene.Layer
import io.github.yuroyami.kiteplot.scene.MarkerShape
import io.github.yuroyami.kiteplot.scene.PathItem
import io.github.yuroyami.kiteplot.scene.PointBatch
import io.github.yuroyami.kiteplot.scene.PolylineBatch
import io.github.yuroyami.kiteplot.scene.RasterImage
import io.github.yuroyami.kiteplot.scene.RectBatch
import io.github.yuroyami.kiteplot.scene.Scene
import io.github.yuroyami.kiteplot.scene.SceneItem
import io.github.yuroyami.kiteplot.scene.ScenePath
import io.github.yuroyami.kiteplot.scene.SceneRect
import io.github.yuroyami.kiteplot.scene.SemanticAnchor
import io.github.yuroyami.kiteplot.scene.Stroke
import io.github.yuroyami.kiteplot.scene.TextAnchor
import io.github.yuroyami.kiteplot.scene.TextRun
import io.github.yuroyami.kiteplot.scene.TextStyle
import io.github.yuroyami.kiteplot.text.TextShaper
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.random.Random

/** One row of a legend. */
internal class LegendEntry(
    val series: String, val color: PlotColor, val mark: MarkKind, val shape: MarkerShape, val dash: FloatArray?, val lineWidth: Float,
    /** For a custom mark: the code that draws its legend key. */
    val custom: io.github.yuroyami.kiteplot.CustomMark<*>? = null,
    /** A note after the label, such as "density". */
    val note: String? = null,
    /** What the entry shows, with math marks. */
    val label: String = series,
) {
    /** A hidden series keeps its legend entry, dimmed, so it can be shown again. */
    var hidden: Boolean = false

    /** The text the legend shows. */
    val text: String get() = if (note == null) label else "$label ($note)"
}

internal class LegendModel(val entries: List<LegendEntry>, val colorbar: ColorScales.Continuous?) {
    val isEmpty: Boolean get() = entries.isEmpty() && colorbar == null
}

/** The output of the layout stage. */
internal class LayoutResult(
    val width: Float,
    val height: Float,
    val panel: SceneRect,
    val coords: Coordinates,
    val bottomScale: PositionScale?,
    val leftScale: PositionScale?,
    val bottomTicks: AxisTicks?,
    val leftTicks: AxisTicks?,
    val rotateBottom: Boolean,
    val legend: LegendModel,
    val legendPosition: LegendPosition,
    val legendBox: SceneRect?,
    val compact: Boolean,
    val xTitle: String?,
    val yTitle: String?,
    /** The point layers with more visible rows than the density limit. They draw as a density image. */
    val density: Set<String> = emptySet(),
    /** True when the bottom or left axis draws its ticks without labels, as an inner panel of a figure does. */
    val bottomLabelsHidden: Boolean = false,
    val leftLabelsHidden: Boolean = false,
    /** The second y axis on the right: its ticks, its title and where the title ends on the right. */
    val rightTicks: AxisTicks? = null,
    val rightTitle: String? = null,
    val rightTitleX: Float = 0f,
) {
    fun withTicks(bottom: AxisTicks?, left: AxisTicks?): LayoutResult = LayoutResult(
        width, height, panel, coords, bottomScale, leftScale, bottom, left, rotateBottom, legend, legendPosition, legendBox,
        compact, xTitle, yTitle, density, bottomLabelsHidden, leftLabelsHidden, rightTicks, rightTitle, rightTitleX,
    )
}

/** The straight pieces of one link curve. */
private const val LINK_STEPS = 24

/** How far outside the pie an outside slice label starts. */
private const val PIE_LEADER = 22f

// The label of each slice: its name and its percent of the pie.
internal fun pieLabelTexts(layer: BuiltLayer): List<Pair<Int, String>> {
    val cats = layer.colorKeys?.categories ?: return emptyList()
    val lows = layer.yMin
    val highs = layer.y?.numbers ?: return emptyList()
    return (0 until layer.n).mapNotNull { i ->
        val share = highs[i] - (lows?.get(i) ?: 0.0)
        if (!share.isFinite() || share <= 0.0) return@mapNotNull null
        val percent = if (share < 0.005) "<1%" else "${kotlin.math.round(share * 100).toInt()}%"
        i to "${cats[i] ?: ""} $percent"
    }
}

private val TOP_START = TextAnchor(TextAnchor.Horizontal.Start, TextAnchor.Vertical.Top)
private val TOP_END = TextAnchor(TextAnchor.Horizontal.End, TextAnchor.Vertical.Top)
private val BOTTOM_START = TextAnchor(TextAnchor.Horizontal.Start, TextAnchor.Vertical.Bottom)

/** Measures text, places panels, axes and the legend. Margins grow in at most three passes. */
internal class LayoutEngine(internal val shaper: TextShaper, private val densityThreshold: Int = DENSITY_THRESHOLD) {
    /**
     * [minInsets] holds the smallest left, top, right and bottom margins around the panel. A figure passes the
     * widest margins of a row or a column, so the plot areas of its panels line up.
     */
    fun layout(plot: BuiltPlot, width: Float, height: Float, minInsets: FloatArray? = null, tickSpans: FloatArray? = null, legendOf: LegendModel? = null): LayoutResult {
        val theme = plot.theme
        val t = theme.typography
        val s = theme.spacing
        val compact = width < 200f || height < 120f
        val coords: Coordinates = when (val c = plot.spec.coord) {
            is CoordSpec.Cartesian -> Cartesian(c.flip)
            is CoordSpec.Polar -> Polar(c.startDegrees, c.clockwise, c.innerRadius, c.thetaFromY)
        }
        val flip = (plot.spec.coord as? CoordSpec.Cartesian)?.flip == true
        val polar = coords is Polar

        var top = s
        plot.spec.title?.let { top += h(it.markup, t.title) + s / 2 }
        plot.spec.subtitle?.let { top += h(it.markup, t.subtitle) + s / 2 }
        var bottom = height - s
        plot.spec.caption?.let { bottom -= h(it.markup, t.caption) + s / 2 }

        val density = densityLayers(plot)
        val legend = legendOf ?: legendModel(plot, density)
        val position = when {
            legend.isEmpty || plot.spec.legend == LegendPosition.None -> LegendPosition.None
            plot.spec.legend == LegendPosition.Auto -> if (compact || width < 360f) LegendPosition.Bottom else LegendPosition.Right
            else -> plot.spec.legend
        }
        var right = width - s
        var legendBox: SceneRect? = null
        when (position) {
            LegendPosition.Right -> {
                val (lw, lh0) = legendSize(legend, t.legend, vertical = true, maxWidth = width / 3)
                val lh = if (legend.colorbar != null) min(lh0, max(40f, bottom - top)) else lh0
                right -= lw + s
                legendBox = SceneRect(right + s, top, right + s + lw, top + lh)
            }
            LegendPosition.Bottom -> {
                val (lw, lh) = legendSize(legend, t.legend, vertical = false, maxWidth = width - 2 * s)
                bottom -= lh + s
                legendBox = SceneRect(s, bottom + s, s + lw, bottom + s + lh)
            }
            LegendPosition.Top -> {
                val (lw, lh) = legendSize(legend, t.legend, vertical = false, maxWidth = width - 2 * s)
                legendBox = SceneRect(s, top, s + lw, top + lh)
                top += lh + s
            }
            else -> Unit
        }

        val xTitle = if (compact || plot.spec.x.labelsHidden) null else plot.spec.x.title?.markup ?: defaultTitle(plot, Aes.X)
        val yTitle = if (compact || plot.spec.y.labelsHidden) null else plot.spec.y.title?.markup ?: defaultTitle(plot, Aes.Y)
        val rightScale = if (polar || flip) null else plot.y2
        val rightTitle = if (compact || rightScale == null) null else plot.spec.y2?.title?.markup
        var rightLabelW = 0f
        var rt: AxisTicks? = null
        val bottomHidden = if (flip) plot.spec.y.labelsHidden else plot.spec.x.labelsHidden
        val leftHidden = if (flip) plot.spec.x.labelsHidden else plot.spec.y.labelsHidden
        val bottomScale = if (polar) null else if (flip) plot.y else plot.x
        val leftScale = if (polar) null else if (flip) plot.x else plot.y
        val bottomTitle = if (flip) yTitle else xTitle
        val leftTitle = if (flip) xTitle else yTitle
        val bottomVisible = !polar && (if (flip) plot.spec.y.visible else plot.spec.x.visible)
        val leftVisible = !polar && (if (flip) plot.spec.x.visible else plot.spec.y.visible)
        val tickLen = theme.tickLength
        val labelH = h("0", t.tickLabel)

        var leftLabelW = 0f
        var bottomLabelH = if (bottomVisible && !bottomHidden) labelH else 0f
        var rotate = false
        var maxBottomCount = Int.MAX_VALUE
        var panel = SceneRect(0f, 0f, 1f, 1f)
        var bt: AxisTicks? = null
        var lt: AxisTicks? = null
        if (polar) {
            val pad = labelH + s
            // Outside slice labels need room for the widest label and its leader line on each side.
            val sideText = plot.layers.filter { it.spec.pieLabels == PieLabels.Outside }.flatMap { pieLabelTexts(it) }
                .maxOfOrNull { w(it.second, t.tickLabel) }?.let { it + PIE_LEADER + 4f } ?: 0f
            panel = square(SceneRect(s + pad + sideText, top + pad + (if (sideText > 0f) labelH else 0f), right - pad - sideText, bottom - pad - (if (sideText > 0f) labelH else 0f)))
        } else {
            val leftTitleW = if (leftTitle != null) h(leftTitle, t.axisTitle) + s / 2 else 0f
            val bottomTitleH = if (bottomTitle != null) h(bottomTitle, t.axisTitle) + s / 2 else 0f
            val rightTitleW = if (rightTitle != null) h(rightTitle, t.axisTitle) + s / 2 else 0f
            repeat(3) {
                panel = SceneRect(
                    s + leftTitleW + (if (leftVisible) leftLabelW + tickLen + 4f else 0f),
                    top + labelH / 2,
                    right - s - (if (rightScale != null) rightLabelW + tickLen + 4f + rightTitleW else 0f),
                    bottom - bottomTitleH - (if (bottomVisible) bottomLabelH + tickLen + 4f else 0f),
                )
                if (minInsets != null) panel = SceneRect(
                    max(panel.left, minInsets[0]), max(panel.top, minInsets[1]),
                    min(panel.right, width - minInsets[2]), min(panel.bottom, height - minInsets[3]),
                )
                if (panel.width < 10f || panel.height < 10f) return@repeat
                // [tickSpans] picks the tick count for a given length, so panels that share an axis get the same ticks.
                bt = if (bottomVisible) AxisGuide.ticks(bottomScale!!, tickSpans?.get(0) ?: panel.width, true, maxBottomCount) else null
                lt = if (leftVisible) AxisGuide.ticks(leftScale!!, tickSpans?.get(1) ?: panel.height, false) else null
                val newLeft = if (leftHidden) 0f else lt?.labels?.maxOfOrNull { w(it, t.tickLabel) } ?: 0f
                rt = rightScale?.let { AxisGuide.ticks(it, tickSpans?.get(1) ?: panel.height, false) }
                val newRight = rt?.labels?.maxOfOrNull { w(it, t.tickLabel) } ?: 0f
                var newBottom = if (bottomVisible && !bottomHidden) labelH else 0f
                val b = bt
                if (b != null && !bottomHidden && bottomScale is PositionScale.Category && b.labels.isNotEmpty()) {
                    val step = panel.width / b.labels.size
                    val widest = b.labels.maxOf { w(it, t.tickLabel) }
                    if (widest > step * 0.9f) {
                        rotate = true
                        newBottom = widest * 0.71f + labelH * 0.71f
                        // Rotated labels still collide: keep every k-th one.
                        if (labelH * 1.5f > step) maxBottomCount = max(1, floor(panel.width / (labelH * 1.6f)).toInt())
                    }
                }
                if (!bottomHidden) b?.context?.let { newBottom += labelH + 2f }
                if (newLeft <= leftLabelW && newBottom <= bottomLabelH && newRight <= rightLabelW && it > 0) return@repeat
                leftLabelW = max(leftLabelW, newLeft)
                rightLabelW = max(rightLabelW, newRight)
                bottomLabelH = max(bottomLabelH, newBottom)
            }
            if ((plot.spec.coord as? CoordSpec.Cartesian)?.equalAspect == true) panel = equalAspect(panel, plot)
        }
        if (position == LegendPosition.Inside) {
            val (lw, lh) = legendSize(legend, t.legend, vertical = true, maxWidth = panel.width / 2)
            legendBox = SceneRect(panel.right - lw - s, panel.top + s, panel.right - s, panel.top + s + lh)
        }
        return LayoutResult(
            width, height, panel, coords, bottomScale, leftScale, bt, lt, rotate, legend, position, legendBox, compact,
            bottomTitle, leftTitle, density, bottomHidden, leftHidden,
            rt, rightTitle, panel.right + tickLen + 4f + rightLabelW + 4f + (rightTitle?.let { h(it, t.axisTitle) } ?: 0f),
        )
    }

    private fun square(r: SceneRect): SceneRect {
        val side = max(1f, min(r.width, r.height))
        val cx = (r.left + r.right) / 2
        val cy = (r.top + r.bottom) / 2
        return SceneRect(cx - side / 2, cy - side / 2, cx + side / 2, cy + side / 2)
    }

    private fun equalAspect(panel: SceneRect, plot: BuiltPlot): SceneRect {
        val x = (plot.x as? PositionScale.Continuous)?.scale?.domain?.span ?: return panel
        val y = (plot.y as? PositionScale.Continuous)?.scale?.domain?.span ?: return panel
        val unit = min(panel.width / x, panel.height / y).toFloat()
        val w = (x * unit).toFloat()
        val hh = (y * unit).toFloat()
        val cx = (panel.left + panel.right) / 2
        val cy = (panel.top + panel.bottom) / 2
        return SceneRect(cx - w / 2, cy - hh / 2, cx + w / 2, cy + hh / 2)
    }

    private fun defaultTitle(plot: BuiltPlot, aes: Aes): String? =
        plot.spec.layers.firstNotNullOfOrNull { (it.channels[aes] as? ChannelSpec.Scaled)?.column }

    fun legendSize(legend: LegendModel, style: TextStyle, vertical: Boolean, maxWidth: Float): Pair<Float, Float> {
        val row = max(h("Ag", style), 14f) + 4f
        if (legend.colorbar != null) {
            val labels = colorbarLabels(legend.colorbar)
            // At the top or bottom, the colorbar lies flat with its labels under it.
            if (!vertical) return min(maxWidth, 240f) to (12f + 4f + h("0", style))
            return (12f + 6f + labels.maxOf { w(it.second, style) }) to 160f
        }
        if (vertical) {
            val wMax = legend.entries.maxOfOrNull { 18f + 6f + w(it.label, style) } ?: 0f
            return min(wMax, maxWidth) to row * legend.entries.size
        }
        var x = 0f
        var rows = 1
        var widest = 0f
        for (e in legend.entries) {
            val ew = 18f + 6f + w(e.text, style) + 12f
            if (x + ew > maxWidth && x > 0f) { rows++; x = 0f }
            x += ew
            widest = max(widest, x)
        }
        return widest to row * rows
    }

    // Point layers with more rows in view than the limit. Only a layer with more rows than the limit is counted.
    private fun densityLayers(plot: BuiltPlot): Set<String> {
        if (plot.spec.coord is CoordSpec.Polar) return emptySet()
        val out = HashSet<String>()
        for (layer in plot.layers) {
            if (layer.spec.mark != MarkKind.Point || layer.n <= densityThreshold || layer.spec.name in plot.hidden) continue
            val xs = layer.x ?: continue
            val ys = layer.y ?: continue
            var visible = 0
            for (i in 0 until layer.n) {
                val u = plot.x.position(xs, i)
                if (u !in 0.0..1.0) continue
                val v = plot.y.position(ys, i)
                if (v in 0.0..1.0 && ++visible > densityThreshold) break
            }
            if (visible > densityThreshold) out += layer.spec.name
        }
        return out
    }

    /** The legend [plot] draws on its own. */
    fun legendOf(plot: BuiltPlot): LegendModel = legendModel(plot, densityLayers(plot))

    private fun legendModel(plot: BuiltPlot, density: Set<String>): LegendModel {
        val entries = ArrayList<LegendEntry>()
        val theme = plot.theme
        val keyed = plot.color.keyed?.takeIf { plot.layers.none { it.spec.pieLabels == PieLabels.Outside } }
        if (keyed != null) {
            val layer = plot.layers.first { it.colorKeys?.kind == ScaleKind.Category }
            for (level in keyed.levels) {
                entries += LegendEntry(level, keyed.keys.colorOf(level) ?: PlotColor.Black, layer.spec.mark, MarkerShape.Circle, layer.spec.dash, layer.spec.lineWidth ?: theme.lineWidth)
            }
        }
        for (layer in plot.layers) {
            val dense = layer.spec.name in density
            if ((!layer.spec.showInLegend && !dense) || layer.colorKeys != null) continue
            val shape = (layer.spec.channels[Aes.Shape] as? ChannelSpec.Constant)?.value as? MarkerShape ?: MarkerShape.Circle
            entries += LegendEntry(
                layer.spec.name, layer.seriesColor, layer.spec.mark, shape, layer.spec.dash, layer.spec.lineWidth ?: theme.lineWidth,
                note = if (dense) "density" else null, custom = layer.spec.custom, label = layer.spec.legendLabel?.markup ?: layer.spec.name,
            )
        }
        for (e in entries) e.hidden = e.series in plot.hidden
        val bar = plot.color.continuous
        // One unnamed series needs no legend, unless the legend must say that it shows density.
        val show = bar != null || keyed != null || entries.size >= 2 || density.isNotEmpty()
        return LegendModel(if (show) entries else emptyList(), bar)
    }

    fun w(text: String, style: TextStyle): Float = shaper.measure(text, style).width
    fun h(text: String, style: TextStyle): Float = shaper.measure(text, style).height
}

internal fun colorbarLabels(bar: ColorScales.Continuous): List<Pair<Double, String>> {
    val d = bar.domain
    // The middle label is the value at the middle color, found by bisection, so it fits any norm.
    var lo = d.low
    var hi = d.high
    repeat(48) {
        val m = (lo + hi) / 2
        if (bar.scale.norm.normalize(m) < 0.5) lo = m else hi = m
    }
    val values = listOf(d.low, (lo + hi) / 2, d.high)
    val labels = NumberFormat.significant(3).let { f -> values.map { f.format(it) } }
    return values.zip(labels)
}

/** Turns a built plot and its layout into a scene. */
internal class SceneWriter(private val layout: LayoutEngine, private val lodThreshold: Int = M4.THRESHOLD) {
    private var pixelScale = 1f

    // The buffers of stream layers, kept between frames so a live frame does not allocate them again. Each
    // stream layer rotates through three sets, so a scene stays valid while the next two are written: a host
    // can draw one scene while it computes the next.
    private class StreamBuffers {
        var lo = FloatArray(0)
        var hi = FloatArray(0)
        var points = FloatArray(0)
        var starts = IntArray(0)
        var stroke: Stroke? = null
    }
    private val streamBuffers = ArrayList<Array<StreamBuffers>>()
    private var streamFrame = 0
    private var streamIndex = 0

    private fun nextStreamBuffers(bins: Int): StreamBuffers {
        if (streamIndex == streamBuffers.size) streamBuffers += Array(3) { StreamBuffers() }
        val b = streamBuffers[streamIndex++][streamFrame % 3]
        if (b.lo.size < bins) {
            b.lo = FloatArray(bins); b.hi = FloatArray(bins)
            b.points = FloatArray(bins * 4); b.starts = IntArray(bins)
        }
        return b
    }

    fun write(plot: BuiltPlot, lay: LayoutResult, pixelScale: Float): Scene {
        this.pixelScale = pixelScale
        streamFrame++
        streamIndex = 0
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
        val marks = ArrayList<SceneItem>()
        val anchors = ArrayList<SceneItem>()
        for (layer in plot.layers) marks += geometry(plot.forLayer(layer), layer, lay, anchors)
        layers += Layer("marks", marks, clip = clip)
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

    // Each row of a custom mark draws with its own code, at its place and in its color.
    private fun customMarks(plot: BuiltPlot, layer: BuiltLayer, lay: LayoutResult, anchors: MutableList<SceneItem>): List<SceneItem> {
        val mark = layer.spec.custom ?: return emptyList()
        val out = ArrayList<SceneItem>()
        val scope = io.github.yuroyami.kiteplot.PanelDrawScope(plot, lay.coords, lay.panel, plot.theme, out)
        val buf = FloatArray(2)
        val reach = mark.hitRadius ?: 6f
        for (i in 0 until layer.n) {
            val uu = u(plot, layer, i)
            val vv = v(plot, layer, i)
            if (!uu.isFinite() || !vv.isFinite() || plot.isHidden(layer, i)) continue
            if (uu < -OUTSIDE || uu > 1 + OUTSIDE || vv < -OUTSIDE || vv > 1 + OUTSIDE) continue
            lay.coords.forward(uu, vv, lay.panel, buf, 0)
            scope.color = PlotColor(layer.colors[i])
            mark.drawAny(scope, customRow(layer, i), buf[0], buf[1])
            if (anchors.size < MAX_ANCHORS) {
                anchors += SemanticAnchor(SceneRect(buf[0] - reach, buf[1] - reach, buf[0] + reach, buf[1] + reach), "mark", rowText(plot, layer, i), layer.markKey(i), i)
            }
        }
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
            val rings = AxisGuide.ticks(plot.y, coords.radius(panel), false)
            val pts = ArrayList<Float>()
            val starts = ArrayList<Int>()
            for (v in rings.positions) {
                starts += pts.size / 2
                circle(coords, panel, v, pts)
            }
            val spokes = AxisGuide.ticks(plot.x, (coords.radius(panel) * 6.28f), true)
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
            val spokes = AxisGuide.ticks(plot.x, coords.radius(panel) * 6.28f, true)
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

    private fun keyShape(e: LegendEntry, color: PlotColor, x: Float, cy: Float, pointSize: Float): SceneItem = when (e.mark) {
        MarkKind.Line, MarkKind.Function, MarkKind.HRule, MarkKind.VRule, MarkKind.Stream, MarkKind.Segment, MarkKind.Trail ->
            PolylineBatch(floatArrayOf(x, cy, x + 18f, cy), intArrayOf(0), Stroke(color, e.lineWidth.coerceAtMost(4f), dash = e.dash))
        MarkKind.Point, MarkKind.Text, MarkKind.Range, MarkKind.Custom -> PointBatch(e.shape, floatArrayOf(x + 9f, cy), floatArrayOf(min(pointSize, 12f)), intArrayOf(color.argb))
        MarkKind.Bar, MarkKind.Area, MarkKind.Tile, MarkKind.Raster, MarkKind.Box, MarkKind.Violin, MarkKind.Hex, MarkKind.Mesh, MarkKind.Polygon, MarkKind.Candle -> RectBatch(floatArrayOf(x + 2f, cy - 6f, x + 16f, cy + 6f), intArrayOf(color.argb), floatArrayOf(2f))
    }

    // Marks.

    private fun geometry(plot: BuiltPlot, layer: BuiltLayer, lay: LayoutResult, anchors: MutableList<SceneItem>): List<SceneItem> {
        val spec = layer.spec
        return when (spec.mark) {
            MarkKind.Point -> points(plot, layer, lay, anchors)
            MarkKind.Custom -> customMarks(plot, layer, lay, anchors)
            MarkKind.Line, MarkKind.Function -> lines(plot, layer, lay, anchors)
            MarkKind.Area -> areas(plot, layer, lay)
            MarkKind.Bar -> bars(plot, layer, lay, anchors)
            MarkKind.Text -> labels(plot, layer, lay)
            MarkKind.HRule, MarkKind.VRule -> rule(plot, layer, lay)
            MarkKind.Tile -> tiles(plot, layer, lay, anchors)
            MarkKind.Raster -> raster(plot, layer, lay)
            MarkKind.Stream -> stream(plot, layer, lay)
            MarkKind.Box -> boxes(plot, layer, lay, anchors)
            MarkKind.Violin -> violins(plot, layer, lay, anchors)
            MarkKind.Range -> ranges(plot, layer, lay, anchors)
            MarkKind.Hex -> hexes(plot, layer, lay, anchors)
            MarkKind.Mesh -> meshes(plot, layer, lay)
            MarkKind.Polygon -> polygons(plot, layer, lay)
            MarkKind.Candle -> candles(plot, layer, lay, anchors)
            MarkKind.Segment -> segments(plot, layer, lay)
            MarkKind.Trail -> trails(plot, layer, lay)
        }
    }

    // One filled outline per run of each group: the line offset by half its width to each side. At a corner the
    // offset follows the mean normal of the two segments, stretched up to twice to keep the width.
    private fun trails(plot: BuiltPlot, layer: BuiltLayer, lay: LayoutResult): List<SceneItem> {
        val widths = layer.sizes ?: return emptyList()
        val out = ArrayList<SceneItem>()
        val buf = FloatArray(2)
        for (rows in groupsInOrder(plot, layer)) {
            val runs = ArrayList<ArrayList<Int>>()
            var run = ArrayList<Int>()
            for (i in rows) {
                if (u(plot, layer, i).isFinite() && v(plot, layer, i).isFinite() && widths.getOrElse(i) { Float.NaN }.isFinite()) run += i
                else if (run.isNotEmpty()) { runs += run; run = ArrayList() }
            }
            if (run.isNotEmpty()) runs += run
            val b = ScenePath.Builder()
            var any = false
            for (r in runs) {
                if (r.size < 2) continue
                val xs = FloatArray(r.size); val ys = FloatArray(r.size)
                for ((k, i) in r.withIndex()) { lay.coords.forward(u(plot, layer, i), v(plot, layer, i), lay.panel, buf, 0); xs[k] = buf[0]; ys[k] = buf[1] }
                val nx = FloatArray(r.size); val ny = FloatArray(r.size)
                for (k in r.indices) {
                    fun normal(a: Int, c: Int): Pair<Float, Float> {
                        val dx = xs[c] - xs[a]; val dy = ys[c] - ys[a]
                        val len = kotlin.math.hypot(dx, dy).takeIf { it > 0f } ?: return 0f to 0f
                        return -dy / len to dx / len
                    }
                    val (ax, ay) = if (k > 0) normal(k - 1, k) else normal(k, k + 1)
                    val (bx, by) = if (k < r.size - 1) normal(k, k + 1) else normal(k - 1, k)
                    var mx = ax + bx; var my = ay + by
                    val ml = kotlin.math.hypot(mx, my)
                    if (ml < 1e-6f) { mx = ax; my = ay } else { mx /= ml; my /= ml }
                    val cos = (mx * ax + my * ay).takeIf { it > 0.5f } ?: 0.5f
                    val half = widths[r[k]] / 2 / cos
                    nx[k] = mx * half; ny[k] = my * half
                }
                b.moveTo(xs[0] + nx[0], ys[0] + ny[0])
                for (k in 1 until r.size) b.lineTo(xs[k] + nx[k], ys[k] + ny[k])
                for (k in r.size - 1 downTo 0) b.lineTo(xs[k] - nx[k], ys[k] - ny[k])
                b.close()
                any = true
            }
            if (any) out += PathItem(b.build(), fill = PlotColor(layer.colors.getOrElse(rows.first()) { layer.seriesColor.argb }))
        }
        return out
    }

    // One straight line per row, per color, with a filled arrowhead when the spec asks for one.
    private fun segments(plot: BuiltPlot, layer: BuiltLayer, lay: LayoutResult): List<SceneItem> {
        val toX = layer.toX ?: return emptyList()
        val toY = layer.toY ?: return emptyList()
        val width = layer.spec.lineWidth ?: 1.2f
        val lines = LinkedHashMap<Int, Pair<ArrayList<Float>, ArrayList<Int>>>()
        val heads = LinkedHashMap<Int, ScenePath.Builder>()
        val buf = FloatArray(4)
        for (i in 0 until layer.n) {
            val u0 = u(plot, layer, i); val v0 = v(plot, layer, i)
            val u1 = plot.x.positionOf(toX[i]); val v1 = plot.y.positionOf(toY[i])
            if (!u0.isFinite() || !v0.isFinite() || !u1.isFinite() || !v1.isFinite()) continue
            lay.coords.forward(u0, v0, lay.panel, buf, 0)
            lay.coords.forward(u1, v1, lay.panel, buf, 2)
            val dx = buf[2] - buf[0]; val dy = buf[3] - buf[1]
            val length = kotlin.math.hypot(dx, dy)
            if (length < 0.01f) continue
            val color = layer.colors.getOrElse(i) { layer.seriesColor.argb }
            var endX = buf[2]; var endY = buf[3]
            if (layer.spec.arrow) {
                // The head is 3 + 2.5 line widths long, and never more than half the arrow.
                val head = min(3f + 2.5f * width, length / 2)
                val ux = dx / length; val uy = dy / length
                endX -= ux * head; endY -= uy * head
                val half = head * 0.45f
                heads.getOrPut(color) { ScenePath.Builder() }.apply {
                    moveTo(buf[2], buf[3]); lineTo(endX - uy * half, endY + ux * half); lineTo(endX + uy * half, endY - ux * half); close()
                }
            }
            val (pts, starts) = lines.getOrPut(color) { ArrayList<Float>() to ArrayList() }
            starts += pts.size / 2
            val shape = layer.spec.link
            if (shape == null) {
                pts += buf[0]; pts += buf[1]; pts += endX; pts += endY
                continue
            }
            val x0 = buf[0]; val y0 = buf[1]; val x1 = buf[2]; val y1 = buf[3]
            for (k in 0..LINK_STEPS) {
                val t = k.toFloat() / LINK_STEPS
                if (shape == LinkShape.Arc) {
                    // Center at the middle of the chord, radius half the chord, from the start round to the end.
                    val a = t * kotlin.math.PI.toFloat()
                    val c = kotlin.math.cos(a); val sn = kotlin.math.sin(a)
                    pts += (x0 + x1) / 2 - c * dx / 2 + sn * dy / 2
                    pts += (y0 + y1) / 2 - c * dy / 2 - sn * dx / 2
                } else {
                    // A cubic curve with both control points at the middle on the main axis.
                    val (c1x, c1y, c2x, c2y) = if (shape == LinkShape.Horizontal) listOf((x0 + x1) / 2, y0, (x0 + x1) / 2, y1)
                        else listOf(x0, (y0 + y1) / 2, x1, (y0 + y1) / 2)
                    val m = 1 - t
                    pts += m * m * m * x0 + 3 * m * m * t * c1x + 3 * m * t * t * c2x + t * t * t * x1
                    pts += m * m * m * y0 + 3 * m * m * t * c1y + 3 * m * t * t * c2y + t * t * t * y1
                }
            }
        }
        val out = ArrayList<SceneItem>()
        for ((color, w) in lines) out += PolylineBatch(w.first.toFloatArray(), w.second.toIntArray(), stroke(PlotColor(color), width, layer.spec.dash))
        for ((color, b) in heads) out += PathItem(b.build(), fill = PlotColor(color))
        return out
    }

    // One filled, outlined shape per group, through its rows in row order.
    private fun polygons(plot: BuiltPlot, layer: BuiltLayer, lay: LayoutResult): List<SceneItem> {
        val out = ArrayList<SceneItem>()
        val buf = FloatArray(2)
        for (rows in groupsInOrder(plot, layer)) {
            val run = rows.filter { u(plot, layer, it).isFinite() && v(plot, layer, it).isFinite() }
            if (run.size < 3) continue
            val b = ScenePath.Builder()
            for ((k, i) in run.withIndex()) {
                lay.coords.forward(u(plot, layer, i), v(plot, layer, i), lay.panel, buf, 0)
                if (k == 0) b.moveTo(buf[0], buf[1]) else b.lineTo(buf[0], buf[1])
            }
            b.close()
            val color = PlotColor(layer.colors.getOrElse(run.first()) { layer.seriesColor.argb })
            // A see-through fill by default. An alpha that the layer sets is already in the color, so it fills as it is.
            val fill = if (Aes.Alpha in layer.spec.channels) color else color.withAlpha(color.alpha / 255f * 0.35f)
            out += PathItem(b.build(), fill = fill, stroke = stroke(color, layer.spec.lineWidth ?: 1.2f))
        }
        return out
    }

    // A wick from low to high and a body from open to close, as wide as 60% of the x step.
    private fun candles(plot: BuiltPlot, layer: BuiltLayer, lay: LayoutResult, anchors: MutableList<SceneItem>): List<SceneItem> {
        val coords = lay.coords as? Cartesian ?: return emptyList()
        if (coords.flip) return emptyList()
        val opens = layer.opens ?: return emptyList()
        val lows = layer.yMin ?: return emptyList()
        val highs = layer.yMax ?: return emptyList()
        val us = (0 until layer.n).map { u(plot, layer, it) }
        val sorted = us.filter { it.isFinite() }.sorted()
        val stepU = (plot.x as? PositionScale.Category)?.let { cat -> abs(cat.toWindow(cat.band.bandwidth) - cat.toWindow(0.0)) }
            ?: (1 until sorted.size).map { sorted[it] - sorted[it - 1] }.filter { it > 0 }.minOrNull() ?: 0.05
        val half = (stepU * 0.3 * lay.panel.width).toFloat().coerceIn(0.5f, 12f)
        val wicks = HashMap<Int, Pair<ArrayList<Float>, ArrayList<Int>>>()
        val rects = ArrayList<Float>(); val fills = ArrayList<Int>()
        val buf = FloatArray(4)
        for (i in 0 until layer.n) {
            val uu = us[i]
            if (!uu.isFinite() || uu !in -0.01..1.01) continue
            val o = opens[i]; val c = layer.y?.numbers?.get(i) ?: continue
            if (!o.isFinite() || !c.isFinite() || !lows[i].isFinite() || !highs[i].isFinite()) continue
            val color = layer.colors.getOrElse(i) { layer.seriesColor.argb }
            coords.forward(uu, plot.y.edgeOf(lows[i]), lay.panel, buf, 0)
            coords.forward(uu, plot.y.edgeOf(highs[i]), lay.panel, buf, 2)
            val (pts, starts) = wicks.getOrPut(color) { ArrayList<Float>() to ArrayList() }
            starts += pts.size / 2
            pts += buf[0]; pts += buf[1]; pts += buf[2]; pts += buf[3]
            if (layer.spec.ohlc) {
                val wickTop = min(pts[pts.size - 3], pts[pts.size - 1]); val wickBottom = max(pts[pts.size - 3], pts[pts.size - 1])
                val x0 = pts[pts.size - 4]
                coords.forward(uu, plot.y.edgeOf(o), lay.panel, buf, 0)
                coords.forward(uu, plot.y.edgeOf(c), lay.panel, buf, 2)
                starts += pts.size / 2
                pts += x0 - half; pts += buf[1]; pts += x0; pts += buf[1]
                starts += pts.size / 2
                pts += x0; pts += buf[3]; pts += x0 + half; pts += buf[3]
                if (anchors.size < MAX_ANCHORS) anchors += SemanticAnchor(SceneRect(x0 - half, wickTop, x0 + half, wickBottom), "bar", rowText(plot, layer, i), layer.markKey(i), i)
                continue
            }
            coords.forward(uu, plot.y.edgeOf(o), lay.panel, buf, 0)
            coords.forward(uu, plot.y.edgeOf(c), lay.panel, buf, 2)
            val top = min(buf[1], buf[3]); var bottom = max(buf[1], buf[3])
            if (bottom - top < 1f) bottom = top + 1f
            rects += buf[0] - half; rects += top; rects += buf[0] + half; rects += bottom
            fills += color
            if (anchors.size < MAX_ANCHORS) anchors += SemanticAnchor(SceneRect(buf[0] - half, top, buf[0] + half, bottom), "bar", rowText(plot, layer, i), layer.markKey(i), i)
        }
        val out = ArrayList<SceneItem>()
        val wickWidth = if (layer.spec.ohlc) layer.spec.lineWidth ?: 1.5f else 1f
        for ((color, w) in wicks) out += PolylineBatch(w.first.toFloatArray(), w.second.toIntArray(), stroke(PlotColor(color), wickWidth))
        if (rects.isNotEmpty()) out += RectBatch(rects.toFloatArray(), fills.toIntArray())
        return out
    }

    // The triangles of every row in one mesh, each row in its own color.
    @OptIn(io.github.yuroyami.kiteplot.ExperimentalKitePlotApi::class)
    private fun meshes(plot: BuiltPlot, layer: BuiltLayer, lay: LayoutResult): List<SceneItem> {
        if (lay.coords is Polar) return emptyList()
        val meshes = layer.meshes ?: return emptyList()
        val verts = ArrayList<Float>(); val colors = ArrayList<Int>()
        val buf = FloatArray(2)
        for (i in 0 until layer.n) {
            val m = meshes[i]
            val color = layer.colors.getOrElse(i) { layer.seriesColor.argb }
            for (k in m.indices step 2) {
                lay.coords.forward(plot.x.edgeOf(m[k]), plot.y.edgeOf(m[k + 1]), lay.panel, buf, 0)
                verts += buf[0]; verts += buf[1]; colors += color
            }
        }
        if (verts.isEmpty()) return emptyList()
        return listOf(io.github.yuroyami.kiteplot.scene.TriangleMesh(verts.toFloatArray(), colors.toIntArray()))
    }

    // Each hexagon is a fan of 4 triangles. All of them form one mesh.
    @OptIn(io.github.yuroyami.kiteplot.ExperimentalKitePlotApi::class)
    private fun hexes(plot: BuiltPlot, layer: BuiltLayer, lay: LayoutResult, anchors: MutableList<SceneItem>): List<SceneItem> {
        if (lay.coords is Polar) return emptyList()
        val (sx, sy) = layer.hexSize ?: return emptyList()
        val xs = layer.x?.numbers ?: return emptyList()
        val ys = layer.y?.numbers ?: return emptyList()
        val corners = doubleArrayOf(0.5, 1.0 / 6, 0.0, 1.0 / 3, -0.5, 1.0 / 6, -0.5, -1.0 / 6, 0.0, -1.0 / 3, 0.5, -1.0 / 6)
        val verts = ArrayList<Float>(); val colors = ArrayList<Int>(); val idx = ArrayList<Int>()
        val buf = FloatArray(2)
        for (i in 0 until layer.n) {
            val cu = plot.x.positionOf(xs[i]); val cv = plot.y.positionOf(ys[i])
            if (!cu.isFinite() || !cv.isFinite() || cu < -0.05 || cu > 1.05 || cv < -0.05 || cv > 1.05) continue
            val base = verts.size / 2
            for (c in 0 until 6) {
                lay.coords.forward(plot.x.edgeOf(xs[i] + corners[2 * c] * sx), plot.y.edgeOf(ys[i] + corners[2 * c + 1] * sy), lay.panel, buf, 0)
                verts += buf[0]; verts += buf[1]
                colors += layer.colors.getOrElse(i) { layer.seriesColor.argb }
            }
            for (t in 1..4) { idx += base; idx += base + t; idx += base + t + 1 }
            if (anchors.size < MAX_ANCHORS) {
                lay.coords.forward(cu, cv, lay.panel, buf, 0)
                val r = 4f
                anchors += SemanticAnchor(SceneRect(buf[0] - r, buf[1] - r, buf[0] + r, buf[1] + r), "point", rowText(plot, layer, i), layer.markKey(i), i)
            }
        }
        if (verts.isEmpty()) return emptyList()
        return listOf(io.github.yuroyami.kiteplot.scene.TriangleMesh(verts.toFloatArray(), colors.toIntArray(), idx.toIntArray()))
    }

    // A vertical whisker from yMin to yMax with caps, and a point at y on top of it.
    private fun ranges(plot: BuiltPlot, layer: BuiltLayer, lay: LayoutResult, anchors: MutableList<SceneItem>): List<SceneItem> {
        if (lay.coords is Polar) return emptyList()
        val width = layer.spec.lineWidth ?: plot.theme.lineWidth
        val cap = layer.spec.capWidth
        val lines = ArrayList<Float>(); val starts = ArrayList<Int>()
        val dots = ArrayList<Float>(); val colors = ArrayList<Int>()
        val buf = FloatArray(4)
        for (i in 0 until layer.n) {
            val uu = u(plot, layer, i)
            val vv = v(plot, layer, i)
            if (!uu.isFinite() || uu !in 0.0..1.0) continue
            val lo = layer.yMin?.get(i); val hi = layer.yMax?.get(i)
            if (lo != null && hi != null && lo.isFinite() && hi.isFinite()) {
                lay.coords.forward(uu, plot.y.edgeOf(lo), lay.panel, buf, 0)
                lay.coords.forward(uu, plot.y.edgeOf(hi), lay.panel, buf, 2)
                starts += lines.size / 2
                lines += buf[0]; lines += buf[1]; lines += buf[2]; lines += buf[3]
                if (cap > 0f) for (e in intArrayOf(0, 2)) {
                    starts += lines.size / 2
                    lines += buf[e] - cap; lines += buf[e + 1]; lines += buf[e] + cap; lines += buf[e + 1]
                }
            }
            if (!vv.isFinite()) continue
            lay.coords.forward(uu, vv, lay.panel, buf, 0)
            dots += buf[0]; dots += buf[1]
            colors += layer.colors.getOrElse(i) { layer.seriesColor.argb }
            if (anchors.size < MAX_ANCHORS) {
                val r = plot.theme.pointSize + 3f
                anchors += SemanticAnchor(SceneRect(buf[0] - r, buf[1] - r, buf[0] + r, buf[1] + r), "point", rowText(plot, layer, i), layer.markKey(i), i)
            }
        }
        val out = ArrayList<SceneItem>()
        if (lines.isNotEmpty()) out += PolylineBatch(lines.toFloatArray(), starts.toIntArray(), stroke(layer.seriesColor, width))
        if (dots.isNotEmpty()) out += PointBatch(MarkerShape.Circle, dots.toFloatArray(), floatArrayOf(plot.theme.pointSize), colors.toIntArray())
        return out
    }

    // Each violin is as wide as 80% of its band at its highest density. A bar spans the quartiles and a dot marks the median.
    private fun violins(plot: BuiltPlot, layer: BuiltLayer, lay: LayoutResult, anchors: MutableList<SceneItem>): List<SceneItem> {
        val violins = layer.violins ?: return emptyList()
        val boxes = layer.boxes ?: return emptyList()
        val xs = layer.x ?: return emptyList()
        val xScale = plot.x as? PositionScale.Category ?: return emptyList()
        if (lay.coords is Polar) return emptyList()
        val color = layer.seriesColor
        val out = ArrayList<SceneItem>()
        val bars = ArrayList<Float>()
        val barStarts = ArrayList<Int>()
        val dots = ArrayList<Float>()
        val buf = FloatArray(4)
        for (i in 0 until layer.n) {
            if (plot.isHidden(layer, i)) continue
            val (vy, dens) = violins[i]
            val idx = xScale.indexOf(xs.categories?.get(i))
            if (idx < 0 || vy.isEmpty()) continue
            var uc = xScale.toWindow(xScale.band.start(idx) + xScale.band.bandwidth * 0.5)
            if (xScale.reversed) uc = 1 - uc
            if (uc < 0.0 || uc > 1.0) continue
            val half = (xScale.toWindow(xScale.band.start(idx) + xScale.band.bandwidth * 0.9) - xScale.toWindow(xScale.band.start(idx) + xScale.band.bandwidth * 0.5)).let { abs(it) }
            val peak = dens.max()
            if (peak <= 0.0) continue
            val b = ScenePath.Builder()
            for (k in vy.indices) {
                lay.coords.forward(uc + half * dens[k] / peak, plot.y.edgeOf(vy[k]), lay.panel, buf, 0)
                if (k == 0) b.moveTo(buf[0], buf[1]) else b.lineTo(buf[0], buf[1])
            }
            for (k in vy.indices.reversed()) {
                lay.coords.forward(uc - half * dens[k] / peak, plot.y.edgeOf(vy[k]), lay.panel, buf, 0)
                b.lineTo(buf[0], buf[1])
            }
            b.close()
            val path = b.build()
            out += PathItem(path, fill = color.withAlpha(0.35f * color.alpha / 255f), stroke = stroke(color, layer.spec.lineWidth ?: 1.2f))
            val box = boxes[i]
            barStarts += bars.size / 2
            lay.coords.forward(uc, plot.y.edgeOf(box.q1), lay.panel, buf, 0)
            lay.coords.forward(uc, plot.y.edgeOf(box.q3), lay.panel, buf, 2)
            bars += buf[0]; bars += buf[1]; bars += buf[2]; bars += buf[3]
            lay.coords.forward(uc, plot.y.edgeOf(box.median), lay.panel, buf, 0)
            dots += buf[0]; dots += buf[1]
            if (anchors.size < MAX_ANCHORS) {
                lay.coords.forward(uc - half, plot.y.edgeOf(vy.last()), lay.panel, buf, 0)
                lay.coords.forward(uc + half, plot.y.edgeOf(vy.first()), lay.panel, buf, 2)
                anchors += SemanticAnchor(SceneRect(min(buf[0], buf[2]), min(buf[1], buf[3]), max(buf[0], buf[2]), max(buf[1], buf[3])), "bar", rowText(plot, layer, i), layer.markKey(i), i)
            }
        }
        if (bars.isNotEmpty()) {
            out += PolylineBatch(bars.toFloatArray(), barStarts.toIntArray(), stroke(color, 4f))
            out += PointBatch(MarkerShape.Circle, dots.toFloatArray(), floatArrayOf(plot.theme.pointSize * 0.6f), intArrayOf(PlotColor.White.argb))
        }
        return out
    }

    // A filled box from q1 to q3 with an outline, a median line, whiskers with caps, and points for outliers.
    private fun boxes(plot: BuiltPlot, layer: BuiltLayer, lay: LayoutResult, anchors: MutableList<SceneItem>): List<SceneItem> {
        val boxes = layer.boxes ?: return emptyList()
        val xs = layer.x ?: return emptyList()
        val xScale = plot.x as? PositionScale.Category ?: return emptyList()
        if (lay.coords is Polar) return emptyList()
        val color = layer.seriesColor
        val rects = ArrayList<Float>()
        val lines = ArrayList<Float>()
        val starts = ArrayList<Int>()
        val medians = ArrayList<Float>()
        val medianStarts = ArrayList<Int>()
        val dots = ArrayList<Float>()
        val notched = (layer.spec.stat as? StatSpec.Box)?.notch == true
        val notchFill = if (notched) ScenePath.Builder() else null
        val buf = FloatArray(4)
        fun at(u: Double, value: Double, offset: Int) = lay.coords.forward(u, plot.y.edgeOf(value), lay.panel, buf, offset)
        fun segment(out: MutableList<Float>, outStarts: MutableList<Int>, u0: Double, v0: Double, u1: Double, v1: Double) {
            outStarts += out.size / 2
            at(u0, v0, 0); at(u1, v1, 2)
            out += buf[0]; out += buf[1]; out += buf[2]; out += buf[3]
        }
        for (i in 0 until layer.n) {
            if (plot.isHidden(layer, i)) continue
            val b = boxes[i]
            if (!b.median.isFinite()) continue
            val idx = xScale.indexOf(xs.categories?.get(i))
            if (idx < 0) continue
            var u0 = xScale.toWindow(xScale.band.start(idx) + xScale.band.bandwidth * 0.2)
            var u1 = xScale.toWindow(xScale.band.start(idx) + xScale.band.bandwidth * 0.8)
            if (xScale.reversed) { u0 = 1 - u0; u1 = 1 - u1 }
            if (max(u0, u1) < 0.0 || min(u0, u1) > 1.0) continue
            val uc = (u0 + u1) / 2
            val uq0 = uc - (uc - u0) / 2
            val uq1 = uc + (u1 - uc) / 2
            at(u0, b.q1, 0); at(u1, b.q3, 2)
            val l = min(buf[0], buf[2]); val r = max(buf[0], buf[2]); val t = min(buf[1], buf[3]); val bt = max(buf[1], buf[3])
            var medianInset = 0f
            if (notchFill != null) {
                // The notch outline: in from each side by a quarter of the box width at the median.
                at(uc, b.notchHigh.coerceAtMost(b.q3), 0); at(uc, b.notchLow.coerceAtLeast(b.q1), 2)
                val nt = min(buf[1], buf[3]); val nb = max(buf[1], buf[3])
                at(uc, b.median, 0)
                val my = buf[1]
                medianInset = (r - l) / 4
                val outline = floatArrayOf(l, t, r, t, r, nt, r - medianInset, my, r, nb, r, bt, l, bt, l, nb, l + medianInset, my, l, nt, l, t)
                starts += lines.size / 2
                for (v in outline) lines += v
                notchFill.moveTo(outline[0], outline[1])
                for (k in 1 until outline.size / 2) notchFill.lineTo(outline[2 * k], outline[2 * k + 1])
                notchFill.close()
            } else {
                rects += l; rects += t; rects += r; rects += bt
                // The outline, the whiskers and their caps.
                starts += lines.size / 2
                lines += l; lines += t; lines += r; lines += t; lines += r; lines += bt; lines += l; lines += bt; lines += l; lines += t
            }
            segment(lines, starts, uc, b.q3, uc, b.high)
            segment(lines, starts, uc, b.q1, uc, b.low)
            segment(lines, starts, uq0, b.high, uq1, b.high)
            segment(lines, starts, uq0, b.low, uq1, b.low)
            segment(medians, medianStarts, u0, b.median, u1, b.median)
            if (medianInset > 0f) {
                val k = medians.size - 4
                medians[k] += medianInset * (if (medians[k] < medians[k + 2]) 1 else -1)
                medians[k + 2] -= medianInset * (if (medians[k] < medians[k + 2]) 1 else -1)
            }
            for (o in b.outliers) if (plot.y.positionOf(o).isFinite()) { at(uc, o, 0); dots += buf[0]; dots += buf[1] }
            if (anchors.size < MAX_ANCHORS) anchors += SemanticAnchor(SceneRect(l, t, r, bt), "bar", rowText(plot, layer, i), layer.markKey(i), i)
        }
        if (rects.isEmpty() && starts.isEmpty()) return emptyList()
        val width = layer.spec.lineWidth ?: 1.2f
        val out = ArrayList<SceneItem>()
        val fill = color.withAlpha(0.3f * color.alpha / 255f)
        if (notchFill != null) out += PathItem(notchFill.build(), fill = fill) else out += RectBatch(rects.toFloatArray(), intArrayOf(fill.argb))
        out += PolylineBatch(lines.toFloatArray(), starts.toIntArray(), stroke(color, width))
        out += PolylineBatch(medians.toFloatArray(), medianStarts.toIntArray(), stroke(color, width * 2f))
        if (dots.isNotEmpty()) out += PointBatch(MarkerShape.Circle, dots.toFloatArray(), floatArrayOf(plot.theme.pointSize * 0.7f), intArrayOf(color.argb))
        return out
    }

    // The min and max of each bin of two device pixels, as one polyline that goes down and up in each bin. In
    // sweep mode the old samples after the gap draw shifted by one window, so they sit to the right of the new
    // ones.
    private fun stream(plot: BuiltPlot, layer: BuiltLayer, lay: LayoutResult): List<SceneItem> {
        val s = layer.spec.stream ?: return emptyList()
        if (lay.coords is Polar || layer.spec.name in plot.hidden || layer.n == 0) return emptyList()
        val t0 = plot.x.valueAt(0.0) ?: return emptyList()
        val t1 = plot.x.valueAt(1.0) ?: return emptyList()
        if (t1 <= t0) return emptyList()
        val panel = lay.panel
        val bins = max(1, kotlin.math.ceil(panel.width * pixelScale / 2f).toInt())
        val sweep = s.mode == io.github.yuroyami.kiteplot.StreamMode.Sweep
        // A sweep reads one window more on the left: the old samples that show after the gap.
        val from = if (sweep) t0 - s.window else t0
        val count = if (sweep) bins * 2 else bins
        val grid = StreamBins.align(floor(from).toLong(), kotlin.math.ceil(t1).toLong() + 1, count)
        val fromT = grid.from
        val step = grid.width.toDouble()
        val out = nextStreamBuffers(grid.count)
        val lo = out.lo
        val hi = out.hi
        s.ring.minMax(s.channel, fromT, fromT + grid.width * grid.count, grid.count, lo, hi)
        val now = layer.streamNow.toDouble()
        val gap = s.window / 20.0
        val pts = out.points
        val starts = out.starts
        var used = 0
        var lines = 0
        val buf = streamPoint
        var open = false
        var oldPart = true
        for (b in 0 until grid.count) {
            var t = fromT + (b + 0.5) * step
            if (sweep) {
                val isOld = t < t0
                if (isOld) {
                    t += s.window
                    if (t <= now + gap) { open = false; continue }
                } else if (oldPart) {
                    oldPart = false
                    open = false
                }
            }
            if (lo[b].isNaN()) { open = false; continue }
            val u = plot.x.positionOf(t)
            if (u < -0.01 || u > 1.01) { open = false; continue }
            if (!open) { starts[lines++] = used / 2; open = true }
            lay.coords.forward(u, plot.y.edgeOf(lo[b].toDouble()), panel, buf, 0)
            pts[used++] = buf[0]; pts[used++] = buf[1]
            if (hi[b] != lo[b]) {
                lay.coords.forward(u, plot.y.edgeOf(hi[b].toDouble()), panel, buf, 0)
                pts[used++] = buf[0]; pts[used++] = buf[1]
            }
        }
        if (lines == 0) return emptyList()
        val width = layer.spec.lineWidth ?: plot.theme.lineWidth
        val stroke = out.stroke?.takeIf { it.color == layer.seriesColor && it.width == width } ?: stroke(layer.seriesColor, width).also { out.stroke = it }
        return listOf(PolylineBatch(pts, starts, stroke, used / 2, lines))
    }

    private val streamPoint = FloatArray(2)

    // The two edges of a tile on one axis, as positions. Category tiles fill their whole step, so cells touch.
    private fun tileSpan(scale: PositionScale, r: Resolved, i: Int, lo: DoubleArray?, hi: DoubleArray?, out: DoubleArray): Boolean {
        if (scale is PositionScale.Category) {
            val idx = scale.indexOf(r.categories?.get(i))
            if (idx < 0) return false
            val c = scale.band.center(idx)
            var a = scale.toWindow(c - scale.band.step / 2)
            var b = scale.toWindow(c + scale.band.step / 2)
            if (scale.reversed) { a = 1 - a; b = 1 - b }
            out[0] = a; out[1] = b
            return true
        }
        if (lo == null || hi == null || !lo[i].isFinite() || !hi[i].isFinite()) return false
        out[0] = scale.positionOf(lo[i]); out[1] = scale.positionOf(hi[i])
        return out[0].isFinite() && out[1].isFinite()
    }

    private fun tiles(plot: BuiltPlot, layer: BuiltLayer, lay: LayoutResult, anchors: MutableList<SceneItem>): List<SceneItem> {
        if (lay.coords is Polar) return emptyList()
        val xs = layer.x ?: return emptyList()
        val ys = layer.y ?: return emptyList()
        val rects = ArrayList<Float>()
        val fills = ArrayList<Int>()
        val us = DoubleArray(2)
        val vs = DoubleArray(2)
        val buf = FloatArray(4)
        for (i in 0 until layer.n) {
            if (plot.isHidden(layer, i)) continue
            if (!tileSpan(plot.x, xs, i, layer.xStart, layer.xEnd, us) || !tileSpan(plot.y, ys, i, layer.yMin, layer.yMax, vs)) continue
            if (max(us[0], us[1]) < 0.0 || min(us[0], us[1]) > 1.0 || max(vs[0], vs[1]) < 0.0 || min(vs[0], vs[1]) > 1.0) continue
            lay.coords.forward(us[0], vs[0], lay.panel, buf, 0)
            lay.coords.forward(us[1], vs[1], lay.panel, buf, 2)
            val l = min(buf[0], buf[2]); val r = max(buf[0], buf[2]); val tp = min(buf[1], buf[3]); val bt = max(buf[1], buf[3])
            rects += l; rects += tp; rects += r; rects += bt
            fills += layer.colors[i]
            if (anchors.size < MAX_ANCHORS) anchors += SemanticAnchor(SceneRect(l, tp, r, bt), "bar", rowText(plot, layer, i), layer.markKey(i), i)
        }
        if (fills.isEmpty()) return emptyList()
        return listOf(RectBatch(rects.toFloatArray(), fills.toIntArray()))
    }

    // One image for the visible cells of the grid. Rows flip so the lowest y is at the bottom of the panel, and
    // the image turns with a flipped plot. Only the cells in view are copied, so a deep zoom stays small.
    private fun raster(plot: BuiltPlot, layer: BuiltLayer, lay: LayoutResult): List<SceneItem> {
        if (lay.coords is Polar || layer.spec.name in plot.hidden) return emptyList()
        val spec = layer.spec.raster ?: return emptyList()
        val pixels = layer.rasterPixels ?: return emptyList()
        val xr = layer.x?.numbers ?: return emptyList()
        val yr = layer.y?.numbers ?: return emptyList()
        val cols = spec.columns
        val rows = spec.rows
        // The visible range of cells, from the positions of the grid edges.
        val u0 = plot.x.positionOf(xr[0]); val u1 = plot.x.positionOf(xr[1])
        val v0 = plot.y.positionOf(yr[0]); val v1 = plot.y.positionOf(yr[1])
        if (!(u0.isFinite() && u1.isFinite() && v0.isFinite() && v1.isFinite()) || u0 == u1 || v0 == v1) return emptyList()
        fun cellRange(p0: Double, p1: Double, n: Int): IntArray? {
            val a = ((0.0 - p0) / (p1 - p0) * n); val b = ((1.0 - p0) / (p1 - p0) * n)
            val lo = floor(min(a, b)).toInt().coerceAtLeast(0)
            val hi = kotlin.math.ceil(max(a, b)).toInt().coerceAtMost(n)
            return if (lo >= hi) null else intArrayOf(lo, hi)
        }
        val cr = cellRange(u0, u1, cols) ?: return emptyList()
        val rr = cellRange(v0, v1, rows) ?: return emptyList()
        val c0 = cr[0]; val c1 = cr[1]; val r0 = rr[0]; val r1 = rr[1]
        val w = c1 - c0
        val h = r1 - r0
        // Corners of the visible block in scene units.
        val buf = FloatArray(4)
        lay.coords.forward(u0 + (u1 - u0) * c0 / cols, v0 + (v1 - v0) * r0 / rows, lay.panel, buf, 0)
        lay.coords.forward(u0 + (u1 - u0) * c1 / cols, v0 + (v1 - v0) * r1 / rows, lay.panel, buf, 2)
        // With a flipped plot, x runs down the screen and the image turns.
        val turned = abs(buf[2] - buf[0]) < abs(buf[3] - buf[1]) && (lay.coords as? Cartesian)?.flip == true
        val leftToRight = if (turned) buf[3] > buf[1] else buf[2] > buf[0]
        val bottomUp = if (turned) buf[2] > buf[0] else buf[3] < buf[1]
        val outW = if (turned) h else w
        val outH = if (turned) w else h
        val out = IntArray(outW * outH)
        for (r in 0 until h) {
            val src = (r0 + r) * cols + c0
            for (c in 0 until w) {
                val color = pixels[src + c]
                // Grid column c and row r in the visible block go to image column ox and image row oy.
                val along = if (leftToRight) c else w - 1 - c
                val up = if (bottomUp) h - 1 - r else r
                val ox: Int; val oy: Int
                if (turned) { ox = if (bottomUp) r else h - 1 - r; oy = if (leftToRight) c else w - 1 - c } else { ox = along; oy = up }
                out[oy * outW + ox] = color
            }
        }
        val dest = SceneRect(min(buf[0], buf[2]), min(buf[1], buf[3]), max(buf[0], buf[2]), max(buf[1], buf[3]))
        return listOf(RasterImage(out, outW, outH, dest, smooth = spec.smooth))
    }

    // A row of a hidden series has no position, so lines break there and points and bars skip it.
    private fun u(plot: BuiltPlot, layer: BuiltLayer, i: Int): Double =
        if (plot.isHidden(layer, i)) Double.NaN else layer.x?.let { plot.x.position(it, i) } ?: Double.NaN

    private fun v(plot: BuiltPlot, layer: BuiltLayer, i: Int): Double = layer.y?.let { plot.y.position(it, i) } ?: Double.NaN

    private fun jitter(layer: BuiltLayer, plot: BuiltPlot): Pair<DoubleArray, DoubleArray>? {
        val j = layer.spec.position as? PositionSpec.Jitter ?: return null
        val rnd = Random(j.seed)
        val bandX = (plot.x as? PositionScale.Category)?.band?.step ?: 0.02
        val bandY = (plot.y as? PositionScale.Category)?.band?.step ?: 0.02
        return DoubleArray(layer.n) { (rnd.nextDouble() - 0.5) * j.width * bandX } to DoubleArray(layer.n) { (rnd.nextDouble() - 0.5) * j.height * bandY }
    }

    // Offsets in window units. Each point takes the free sideways spot nearest the category center.
    private fun swarm(plot: BuiltPlot, layer: BuiltLayer, lay: LayoutResult): Pair<DoubleArray, DoubleArray>? {
        val sw = layer.spec.position as? PositionSpec.Swarm ?: return null
        val coords = lay.coords as? Cartesian ?: return null
        val side = DoubleArray(layer.n)
        val none = DoubleArray(layer.n)
        // The category axis runs across the screen, or down it when the plot is flipped.
        val acrossPx = if (coords.flip) lay.panel.height.toDouble() else lay.panel.width.toDouble()
        val alongPx = if (coords.flip) lay.panel.width.toDouble() else lay.panel.height.toDouble()
        val d = (layer.sizes?.maxOrNull() ?: plot.theme.pointSize).toDouble() + sw.gap
        val byCenter = (0 until layer.n).filter { u(plot, layer, it).isFinite() && v(plot, layer, it).isFinite() }.groupBy { u(plot, layer, it) }
        for (rows in byCenter.values) {
            val sorted = rows.sortedBy { v(plot, layer, it) }
            val placedY = DoubleArray(sorted.size)
            val placedX = DoubleArray(sorted.size)
            var from = 0
            for ((k, i) in sorted.withIndex()) {
                val y = v(plot, layer, i) * alongPx
                while (from < k && y - placedY[from] >= d) from++
                // Candidate spots: the center and both sides of each close neighbor.
                val cands = ArrayList<Double>()
                cands += 0.0
                for (j in from until k) {
                    val dy = y - placedY[j]
                    val dx = kotlin.math.sqrt(maxOf(0.0, d * d - dy * dy))
                    cands += placedX[j] + dx; cands += placedX[j] - dx
                }
                cands.sortBy { kotlin.math.abs(it) }
                val x = cands.first { c -> (from until k).all { j -> val dx = c - placedX[j]; val dy = y - placedY[j]; dx * dx + dy * dy >= d * d - 1e-6 } }
                placedY[k] = y; placedX[k] = x
                side[i] = x / acrossPx
            }
        }
        return side to none
    }

    private fun points(plot: BuiltPlot, layer: BuiltLayer, lay: LayoutResult, anchors: MutableList<SceneItem>): List<SceneItem> {
        if (layer.spec.name in lay.density) return density(plot, layer, lay)
        val buf = FloatArray(2)
        val xy = ArrayList<Float>()
        val fills = ArrayList<Int>()
        val sizes = ArrayList<Float>()
        val jit = jitter(layer, plot) ?: swarm(plot, layer, lay)
        val shape = (layer.spec.channels[Aes.Shape] as? ChannelSpec.Constant)?.value as? MarkerShape ?: MarkerShape.Circle
        val perRowSize = layer.sizes?.takeIf { it.size == layer.n && layer.n > 1 }
        for (i in 0 until layer.n) {
            var uu = u(plot, layer, i)
            var vv = v(plot, layer, i)
            if (!uu.isFinite() || !vv.isFinite()) continue
            jit?.let { uu += it.first[i]; vv += it.second[i] }
            // Points well outside a zoomed panel are not drawn and get no anchor.
            if (uu < -OUTSIDE || uu > 1 + OUTSIDE || vv < -OUTSIDE || vv > 1 + OUTSIDE) continue
            lay.coords.forward(uu, vv, lay.panel, buf, 0)
            xy += buf[0]; xy += buf[1]
            fills += layer.colors[i]
            val size = perRowSize?.get(i) ?: layer.sizes?.get(0) ?: plot.theme.pointSize
            sizes += size
            if (anchors.size < MAX_ANCHORS) {
                anchors += SemanticAnchor(SceneRect(buf[0] - size / 2, buf[1] - size / 2, buf[0] + size / 2, buf[1] + size / 2), "point", rowText(plot, layer, i), layer.markKey(i), i)
            }
        }
        if (fills.isEmpty()) return emptyList()
        val uniformSize = sizes.distinct().size == 1
        val uniformFill = fills.distinct().size == 1
        return listOf(
            PointBatch(
                shape, xy.toFloatArray(),
                if (uniformSize) floatArrayOf(sizes[0]) else sizes.toFloatArray(),
                if (uniformFill) intArrayOf(fills[0]) else fills.toIntArray(),
            ),
        )
    }

    // A count of points per bin of two device pixels, colored on a log scale. Empty bins stay clear.
    private fun density(plot: BuiltPlot, layer: BuiltLayer, lay: LayoutResult): List<SceneItem> {
        val panel = lay.panel
        val bw = max(1, kotlin.math.ceil(panel.width * pixelScale / 2f).toInt())
        val bh = max(1, kotlin.math.ceil(panel.height * pixelScale / 2f).toInt())
        val counts = IntArray(bw * bh)
        val xs = layer.x ?: return emptyList()
        val ys = layer.y ?: return emptyList()
        var most = 0
        for (i in 0 until layer.n) {
            val uu = plot.x.position(xs, i)
            if (uu !in 0.0..1.0) continue
            val vv = plot.y.position(ys, i)
            if (vv !in 0.0..1.0) continue
            val bx = min(bw - 1, (uu * bw).toInt())
            val by = min(bh - 1, ((1.0 - vv) * bh).toInt())
            val c = ++counts[by * bw + bx]
            if (c > most) most = c
        }
        if (most == 0) return emptyList()
        val colormap = plot.spec.colormap ?: plot.theme.colormap
        val logMost = kotlin.math.ln(1.0 + most)
        // One color per count, up to the largest count, so each bin is a table lookup.
        val table = IntArray(min(most, 65_536) + 1) { c -> if (c == 0) 0 else colormap.map(kotlin.math.ln(1.0 + c) / logMost).argb }
        val pixels = IntArray(counts.size) { k ->
            val c = counts[k]
            if (c < table.size) table[c] else colormap.map(kotlin.math.ln(1.0 + c) / logMost).argb
        }
        return listOf(RasterImage(pixels, bw, bh, panel, smooth = false))
    }

    /** The rows of each group, in x order. */
    private fun groupsInOrder(plot: BuiltPlot, layer: BuiltLayer): List<IntArray> {
        val byGroup = (0 until layer.n).groupBy { layer.groups.getOrElse(it) { 0 } }
        if (layer.path) return byGroup.values.map { it.toIntArray() }
        return byGroup.values.map { rows ->
            rows.sortedBy { i -> u(plot, layer, i).let { if (it.isNaN()) Double.MAX_VALUE else it } }.toIntArray()
        }
    }

    private fun lines(plot: BuiltPlot, layer: BuiltLayer, lay: LayoutResult, anchors: MutableList<SceneItem>): List<SceneItem> {
        val out = ArrayList<SceneItem>()
        if (layer.spec.mark == MarkKind.Line && layer.yMin != null && layer.yMax != null) out += bands(plot, layer, lay)
        val width = layer.spec.lineWidth ?: plot.theme.lineWidth
        val closed = radarAngles(plot, lay) && layer.spec.mark == MarkKind.Line
        val groups = lodRows(plot, layer, lay)?.let { listOf(it) } ?: groupsInOrder(plot, layer)
        val buf = FloatArray(2)
        val placed = ArrayList<FloatArray>()
        val texts = ArrayList<SceneItem>()
        for (rows in groups) {
            val pts = ArrayList<Float>()
            val starts = ArrayList<Int>()
            // A missing value breaks the line into runs.
            val run = ArrayList<Int>()
            fun flush() {
                if (run.size >= 2) {
                    starts += pts.size / 2
                    path(plot, layer, lay, run, layer.spec.curve, pts)
                }
                run.clear()
            }
            for (i in rows) {
                val uu = u(plot, layer, i)
                val vv = v(plot, layer, i)
                if (uu.isFinite() && vv.isFinite()) run += i else flush()
                // Each data row of a line is an anchor, so screen readers and keyboards can reach its values.
                if (layer.spec.mark == MarkKind.Line && uu.isFinite() && vv.isFinite() && uu in 0.0..1.0 && vv in 0.0..1.0 && anchors.size < MAX_ANCHORS) {
                    lay.coords.forward(uu, vv, lay.panel, buf, 0)
                    val r = width + 3f
                    anchors += SemanticAnchor(SceneRect(buf[0] - r, buf[1] - r, buf[0] + r, buf[1] + r), "point", rowText(plot, layer, i), layer.markKey(i), i)
                }
            }
            if (closed && run.size >= 3 && run.size == rows.size) run += run[0]
            flush()
            if (starts.isEmpty()) continue
            val color = PlotColor(layer.colors.getOrElse(rows.first()) { layer.seriesColor.argb })
            var points = pts.toFloatArray()
            var runStarts = starts.toIntArray()
            if (layer.spec.lineLabels) {
                val level = layer.colorKeys?.numbers?.getOrNull(rows.first())
                if (level != null && level.isFinite()) {
                    val style = plot.theme.typography.tickLabel.let { TextStyle(it.size * 0.9f, color, it.weight, it.family) }
                    val cut = lineLabels(points, runStarts, NumberFormat.significant(3).format(level), style, lay.panel, placed)
                    points = cut.first; runStarts = cut.second; texts += cut.third
                }
            }
            if (runStarts.isNotEmpty()) out += PolylineBatch(points, runStarts, Stroke(color, width, dash = layer.spec.dash, join = io.github.yuroyami.kiteplot.scene.LineJoin.Round, cap = io.github.yuroyami.kiteplot.scene.LineCap.Round))
        }
        // Labels draw over all lines of the layer.
        out += texts
        return out
    }

    // For each run, the straight stretch nearest its middle that holds the text gets the text, rotated with the
    // line and kept upright, and the run gets a gap there. A run too short or too curved, or a label that would
    // touch one placed before, keeps its line whole.
    private fun lineLabels(
        pts: FloatArray, starts: IntArray, text: String, style: TextStyle, panel: SceneRect, placed: MutableList<FloatArray>,
    ): Triple<FloatArray, IntArray, List<TextRun>> {
        val tw = layout.w(text, style)
        val th = layout.h(text, style)
        val gap = tw + 6f
        val outPts = ArrayList<Float>(pts.size + 8)
        val outStarts = ArrayList<Int>()
        val labels = ArrayList<TextRun>()
        for (k in starts.indices) {
            val from = starts[k]
            val to = if (k + 1 < starts.size) starts[k + 1] else pts.size / 2
            val m = to - from
            val s = FloatArray(m)
            for (j in 1 until m) s[j] = s[j - 1] + kotlin.math.hypot(pts[2 * (from + j)] - pts[2 * (from + j - 1)], pts[2 * (from + j) + 1] - pts[2 * (from + j - 1) + 1])
            val length = if (m > 0) s[m - 1] else 0f
            fun at(d: Float, out: FloatArray, o: Int) {
                var j = 1
                while (j < m - 1 && s[j] < d) j++
                val span = (s[j] - s[j - 1]).takeIf { it > 0f } ?: 1f
                val f = ((d - s[j - 1]) / span).coerceIn(0f, 1f)
                out[o] = pts[2 * (from + j - 1)] + f * (pts[2 * (from + j)] - pts[2 * (from + j - 1)])
                out[o + 1] = pts[2 * (from + j - 1) + 1] + f * (pts[2 * (from + j) + 1] - pts[2 * (from + j - 1) + 1])
            }
            var cutAt = -1f
            val ends = FloatArray(4)
            if (m >= 2 && length >= gap * 2.5f) {
                // Centers from the middle outward, in steps of 5% of the run.
                val order = (0..18).map { 0.5f + (if (it % 2 == 0) 1 else -1) * ((it + 1) / 2) * 0.05f }.filter { it in 0.05f..0.95f }
                for (f in order) {
                    val c = f * length
                    if (c - gap / 2 < 0f || c + gap / 2 > length) continue
                    at(c - gap / 2, ends, 0); at(c + gap / 2, ends, 2)
                    val cx = (ends[0] + ends[2]) / 2; val cy = (ends[1] + ends[3]) / 2
                    if (cx - gap / 2 < panel.left || cx + gap / 2 > panel.right || cy - th < panel.top || cy + th > panel.bottom) continue
                    // Straight enough: no point of the window is farther than a third of the text height from the chord.
                    val dx = ends[2] - ends[0]; val dy = ends[3] - ends[1]
                    val chord = kotlin.math.hypot(dx, dy).takeIf { it > 0f } ?: continue
                    var bent = false
                    for (j in 0 until m) {
                        if (s[j] <= c - gap / 2 || s[j] >= c + gap / 2) continue
                        val px = pts[2 * (from + j)] - ends[0]; val py = pts[2 * (from + j) + 1] - ends[1]
                        if (abs(px * dy - py * dx) / chord > th / 3) { bent = true; break }
                    }
                    if (bent) continue
                    val r = gap / 2 + th / 2
                    if (placed.any { kotlin.math.hypot(it[0] - cx, it[1] - cy) < it[2] + r }) continue
                    placed += floatArrayOf(cx, cy, r)
                    var angle = (kotlin.math.atan2(dy, dx) * 180.0 / kotlin.math.PI).toFloat()
                    if (angle > 90f) angle -= 180f
                    if (angle <= -90f) angle += 180f
                    labels += TextRun(text, cx, cy, style, TextAnchor.Center, rotation = angle)
                    cutAt = c
                    break
                }
            }
            fun copy(fromD: Float, toD: Float) {
                val first = outPts.size / 2
                if (fromD > 0f) { at(fromD, ends, 0); outPts += ends[0]; outPts += ends[1] }
                for (j in 0 until m) if (s[j] > fromD && s[j] < toD || (fromD == 0f && j == 0) || (toD == length && j == m - 1)) { outPts += pts[2 * (from + j)]; outPts += pts[2 * (from + j) + 1] }
                if (toD < length) { at(toD, ends, 0); outPts += ends[0]; outPts += ends[1] }
                if (outPts.size / 2 - first >= 2) outStarts += first else while (outPts.size / 2 > first) { outPts.removeAt(outPts.size - 1); outPts.removeAt(outPts.size - 1) }
            }
            if (cutAt < 0f) copy(0f, length) else { copy(0f, cutAt - gap / 2); copy(cutAt + gap / 2, length) }
        }
        return Triple(outPts.toFloatArray(), outStarts.toIntArray(), labels)
    }

    // The rows of a long sorted line after M4, with columns on the output pixel columns. Null means draw all rows.
    private fun lodRows(plot: BuiltPlot, layer: BuiltLayer, lay: LayoutResult): IntArray? {
        val coords = lay.coords as? Cartesian ?: return null
        if (layer.n <= lodThreshold || layer.groupCount > 1 || plot.x.reversed) return null
        val ys = layer.y?.takeIf { it.kind == ScaleKind.Continuous }?.numbers ?: return null
        val xr = layer.x ?: return null
        if (!layer.sortedX()) return null
        val index = layer.lodIndex ?: MinMaxIndex(ys).also { layer.lodIndex = it }
        // Screen pixel s = scale × (a + b × u). Column edges sit where s is a whole number.
        val p = lay.panel
        val ps = pixelScale.toDouble() * LOD_COLUMNS_PER_PIXEL
        val a = if (coords.flip) p.bottom.toDouble() else p.left.toDouble()
        val b = if (coords.flip) -p.height.toDouble() else p.width.toDouble()
        val firstPixel = if (b > 0) floor(ps * a) + 1 else kotlin.math.ceil(ps * a) - 1
        val firstEdge = (firstPixel / ps - a) / b
        val step = 1.0 / (ps * kotlin.math.abs(b))
        return M4.select(layer.n, { i -> plot.x.position(xr, i) }, index, firstEdge, step)
    }

    // Writes the screen points of a run of rows into [pts], following [curve].
    private fun path(plot: BuiltPlot, layer: BuiltLayer, lay: LayoutResult, run: List<Int>, curve: Curve, pts: MutableList<Float>) {
        val us = DoubleArray(run.size) { u(plot, layer, run[it]) }
        val vs = DoubleArray(run.size) { v(plot, layer, run[it]) }
        val buf = FloatArray(2)
        lay.coords.forward(us[0], vs[0], lay.panel, buf, 0)
        pts += buf[0]; pts += buf[1]
        val emit: (Float, Float) -> Unit = { x, y -> pts += x; pts += y }
        val chords = radarAngles(plot, lay)
        fun seg(u0: Double, v0: Double, u1: Double, v1: Double) {
            if (chords) {
                lay.coords.forward(u1, v1, lay.panel, buf, 0)
                emit(buf[0], buf[1])
            } else {
                lay.coords.line(u0, v0, u1, v1, lay.panel, Coordinates.DEFAULT_TOLERANCE, emit)
            }
        }
        when (curve) {
            Curve.Linear -> for (k in 1 until run.size) seg(us[k - 1], vs[k - 1], us[k], vs[k])
            Curve.StepAfter -> for (k in 1 until run.size) { seg(us[k - 1], vs[k - 1], us[k], vs[k - 1]); seg(us[k], vs[k - 1], us[k], vs[k]) }
            Curve.StepBefore -> for (k in 1 until run.size) { seg(us[k - 1], vs[k - 1], us[k - 1], vs[k]); seg(us[k - 1], vs[k], us[k], vs[k]) }
            Curve.StepMiddle -> for (k in 1 until run.size) {
                val m = (us[k - 1] + us[k]) / 2
                seg(us[k - 1], vs[k - 1], m, vs[k - 1]); seg(m, vs[k - 1], m, vs[k]); seg(m, vs[k], us[k], vs[k])
            }
            Curve.Monotone -> {
                val m = monotoneTangents(us, vs)
                for (k in 1 until run.size) {
                    val h = us[k] - us[k - 1]
                    var pu = us[k - 1]
                    var pv = vs[k - 1]
                    for (step in 1..8) {
                        val s = step / 8.0
                        val h00 = 2 * s * s * s - 3 * s * s + 1
                        val h10 = s * s * s - 2 * s * s + s
                        val h01 = -2 * s * s * s + 3 * s * s
                        val h11 = s * s * s - s * s
                        val nu = us[k - 1] + h * s
                        val nv = h00 * vs[k - 1] + h10 * h * m[k - 1] + h01 * vs[k] + h11 * h * m[k]
                        seg(pu, pv, nu, nv)
                        pu = nu; pv = nv
                    }
                }
            }
        }
    }

    // Category angles make a radar chart: data lines are straight chords between the spokes.
    private fun radarAngles(plot: BuiltPlot, lay: LayoutResult): Boolean {
        val polar = lay.coords as? Polar ?: return false
        return (if (polar.thetaFromV) plot.y else plot.x) is PositionScale.Category
    }

    private fun areas(plot: BuiltPlot, layer: BuiltLayer, lay: LayoutResult): List<SceneItem> {
        val out = ArrayList<SceneItem>()
        val stacked = layer.spec.position is PositionSpec.Stack
        val zero = baseline(plot)
        for (rows in groupsInOrder(plot, layer)) {
            val run = rows.filter { u(plot, layer, it).isFinite() && v(plot, layer, it).isFinite() }
            if (run.size < 2) continue
            val top = ArrayList<Float>()
            path(plot, layer, lay, run, layer.spec.curve, top)
            val buf = FloatArray(2)
            val b = ScenePath.Builder()
            b.moveTo(top[0], top[1])
            for (k in 2 until top.size step 2) b.lineTo(top[k], top[k + 1])
            // The lower edge, right to left.
            val lower = ArrayList<Float>()
            for (k in run.indices.reversed()) {
                val i = run[k]
                val vv = layer.yMin?.get(i)?.let { plot.y.edgeOf(it).coerceIn(0.0, 1.0) } ?: zero
                lay.coords.forward(u(plot, layer, i), vv, lay.panel, buf, 0)
                lower += buf[0]; lower += buf[1]
            }
            for (k in lower.indices step 2) b.lineTo(lower[k], lower[k + 1])
            b.close()
            val color = PlotColor(layer.colors.getOrElse(run.first()) { layer.seriesColor.argb })
            out += PathItem(b.build(), fill = color.withAlpha(color.alpha / 255f * (if (stacked) 0.85f else 0.3f)))
            val startsTop = intArrayOf(0)
            out += PolylineBatch(top.toFloatArray(), startsTop, Stroke(color, layer.spec.lineWidth ?: (plot.theme.lineWidth * 0.75f)))
        }
        return out
    }

    // A shaded band from yMin to yMax under each group of a line, as for the confidence band of a fit.
    private fun bands(plot: BuiltPlot, layer: BuiltLayer, lay: LayoutResult): List<SceneItem> {
        val lower = layer.yMin ?: return emptyList()
        val upper = layer.yMax ?: return emptyList()
        val out = ArrayList<SceneItem>()
        val buf = FloatArray(2)
        for (rows in groupsInOrder(plot, layer)) {
            val run = rows.filter { u(plot, layer, it).isFinite() && lower[it].isFinite() && upper[it].isFinite() }
            if (run.size < 2) continue
            val b = ScenePath.Builder()
            for ((k, i) in run.withIndex()) {
                lay.coords.forward(u(plot, layer, i), plot.y.edgeOf(upper[i]), lay.panel, buf, 0)
                if (k == 0) b.moveTo(buf[0], buf[1]) else b.lineTo(buf[0], buf[1])
            }
            for (i in run.asReversed()) {
                lay.coords.forward(u(plot, layer, i), plot.y.edgeOf(lower[i]), lay.panel, buf, 0)
                b.lineTo(buf[0], buf[1])
            }
            b.close()
            val color = PlotColor(layer.colors.getOrElse(run.first()) { layer.seriesColor.argb })
            out += PathItem(b.build(), fill = color.withAlpha(color.alpha / 255f * 0.2f))
        }
        return out
    }

    private fun baseline(plot: BuiltPlot): Double = (plot.y as? PositionScale.Continuous)?.let { s ->
        val p = s.scale.map(0.0)
        (if (p.isFinite()) p.coerceIn(0.0, 1.0) else 0.0).let { if (s.reversed) 1.0 - it else it }
    } ?: 0.0

    private fun bars(plot: BuiltPlot, layer: BuiltLayer, lay: LayoutResult, anchors: MutableList<SceneItem>): List<SceneItem> {
        val zero = baseline(plot)
        val dodge = layer.spec.position as? PositionSpec.Dodge
        val rects = ArrayList<Float>()
        val fills = ArrayList<Int>()
        val wedges = ArrayList<SceneItem>()
        val xs = layer.x ?: return emptyList()
        val resolution = resolution(plot, layer)
        val buf = FloatArray(4)
        for (i in 0 until layer.n) {
            val vTop = v(plot, layer, i)
            if (!vTop.isFinite() || plot.isHidden(layer, i)) continue
            var u0: Double
            var u1: Double
            val xScale = plot.x
            when {
                layer.xStart != null -> { u0 = xScale.edgeOf(layer.xStart!![i]); u1 = xScale.edgeOf(layer.xEnd!![i]) }
                xScale is PositionScale.Category -> {
                    val idx = xScale.indexOf(xs.categories?.get(i))
                    if (idx < 0) continue
                    var start = xScale.band.start(idx)
                    var width = xScale.band.bandwidth
                    if (dodge != null && layer.groupCount > 1) {
                        width /= layer.groupCount
                        start += width * layer.groups[i]
                        val pad = width * dodge.padding
                        start += pad / 2; width -= pad
                    }
                    u0 = xScale.toWindow(start); u1 = xScale.toWindow(start + width)
                    if (xScale.reversed) { u0 = 1 - u0; u1 = 1 - u1 }
                }
                else -> {
                    val c = u(plot, layer, i)
                    if (!c.isFinite()) continue
                    u0 = c - resolution * 0.4; u1 = c + resolution * 0.4
                    if (dodge != null && layer.groupCount > 1) {
                        val width = (u1 - u0) / layer.groupCount
                        val pad = width * dodge.padding / 2
                        // A reversed axis puts the first group on the right, as its categories do.
                        val slot = if (xScale.reversed) layer.groupCount - 1 - layer.groups[i] else layer.groups[i]
                        u0 += width * slot + pad
                        u1 = u0 + width - 2 * pad
                    }
                }
            }
            val vBase = layer.yMin?.get(i)?.let { if (it.isFinite()) plot.y.edgeOf(it).coerceIn(0.0, 1.0) else zero } ?: zero
            val vEnd = vTop.coerceIn(-0.05, 1.05)
            if (lay.coords is Polar) {
                wedges += PathItem(wedge(lay, u0, u1, vBase, vEnd), fill = PlotColor(layer.colors[i]))
                continue
            }
            lay.coords.forward(u0, vBase, lay.panel, buf, 0)
            lay.coords.forward(u1, vEnd, lay.panel, buf, 2)
            val l = min(buf[0], buf[2]); val r = max(buf[0], buf[2]); val tp = min(buf[1], buf[3]); val bt = max(buf[1], buf[3])
            rects += l; rects += tp; rects += r; rects += bt
            fills += layer.colors[i]
            if (anchors.size < MAX_ANCHORS && r >= lay.panel.left && l <= lay.panel.right) anchors += SemanticAnchor(SceneRect(l, tp, r, bt), "bar", rowText(plot, layer, i), layer.markKey(i), i)
        }
        if (wedges.isNotEmpty()) return wedges + pieLabels(plot, layer, lay)
        if (fills.isEmpty()) return emptyList()
        val radius = layer.spec.barRadius
        return listOf(
            RectBatch(
                rects.toFloatArray(),
                if (fills.distinct().size == 1) intArrayOf(fills[0]) else fills.toIntArray(),
                if (radius > 0f) floatArrayOf(radius) else null,
            ),
        )
    }

    // Inside: the percent at the middle of each slice wide enough for it. Outside: the name and percent beside the
    // pie, each side spread out so no two labels overlap, joined to its slice by a leader line.
    private fun pieLabels(plot: BuiltPlot, layer: BuiltLayer, lay: LayoutResult): List<SceneItem> {
        val mode = layer.spec.pieLabels
        val polar = lay.coords as? Polar ?: return emptyList()
        if (mode == PieLabels.None || !polar.thetaFromV) return emptyList()
        val style = plot.theme.typography.tickLabel
        val texts = pieLabelTexts(layer)
        if (texts.isEmpty()) return emptyList()
        val cx = polar.centerX(lay.panel); val cy = polar.centerY(lay.panel); val r = polar.radius(lay.panel)
        val lineH = layout.h("0", style)
        val out = ArrayList<SceneItem>()
        class Label(val i: Int, val text: String, val angle: Double, var y: Float)
        val labels = texts.mapNotNull { (i, text) ->
            val lo = layer.yMin?.get(i) ?: 0.0
            val hi = layer.y?.numbers?.get(i) ?: return@mapNotNull null
            if (!lo.isFinite() || !hi.isFinite() || hi <= lo) return@mapNotNull null
            Label(i, text, polar.angle(plot.y.positionOf((lo + hi) / 2)), 0f)
        }
        if (mode == PieLabels.Inside) {
            val inner = polar.innerRadius
            val at = r * (inner + (1 - inner) / 2).toFloat()
            for (l in labels) {
                val lo = layer.yMin?.get(l.i) ?: 0.0
                val share = (layer.y?.numbers?.get(l.i) ?: 0.0) - lo
                val percent = l.text.substringAfterLast(' ')
                // The arc at the label radius must hold the text with a little room.
                if (share * 2 * kotlin.math.PI * at < layout.w(percent, style) + 6f) continue
                val x = cx + at * kotlin.math.cos(l.angle).toFloat(); val y = cy + at * kotlin.math.sin(l.angle).toFloat()
                val ink = io.github.yuroyami.kiteplot.theme.ThemeValidator.inkOn(PlotColor(layer.colors[l.i]))
                out += TextRun(percent, x, y, TextStyle(style.size, ink, FontWeight.Bold, style.family), TextAnchor.Center)
            }
            return out
        }
        val leaders = ArrayList<Float>(); val starts = ArrayList<Int>()
        for (right in listOf(true, false)) {
            val side = labels.filter { (kotlin.math.cos(it.angle) >= 0) == right }.sortedBy { kotlin.math.sin(it.angle) }
            for (l in side) l.y = cy + (r + 8f) * kotlin.math.sin(l.angle).toFloat()
            // Neighbors that are closer than one line move apart by half the overlap each, inside the room
            // above and below the pie. Then one pass down and one pass up make the spacing exact.
            val top = lay.panel.top - lineH
            val floor = lay.panel.bottom + lineH
            repeat(60) {
                for (k in 1 until side.size) {
                    val overlap = side[k - 1].y + lineH - side[k].y
                    if (overlap > 0f) { side[k - 1].y -= overlap / 2; side[k].y += overlap / 2 }
                }
                for (l in side) l.y = l.y.coerceIn(top, floor)
            }
            for (k in 1 until side.size) side[k].y = max(side[k].y, side[k - 1].y + lineH)
            for (k in side.size - 2 downTo 0) side[k].y = min(side[k].y, side[k + 1].y - lineH)
            for (l in side) {
                val c = kotlin.math.cos(l.angle).toFloat(); val sn = kotlin.math.sin(l.angle).toFloat()
                val sign = if (right) 1f else -1f
                // The elbow sits on a ring just outside the pie, at the height of the label, so the line stays off
                // the other slices after the label moved.
                val ring = r + 8f
                val dy = l.y - cy
                val ex = if (abs(dy) < ring) cx + sign * kotlin.math.sqrt(ring * ring - dy * dy) else cx + ring * c
                val tx = cx + sign * (r + PIE_LEADER)
                starts += leaders.size / 2
                leaders += cx + r * c; leaders += cy + r * sn
                leaders += ex; leaders += l.y
                leaders += tx; leaders += l.y
                out += TextRun(l.text, tx + (if (right) 3f else -3f), l.y, style,
                    TextAnchor(if (right) TextAnchor.Horizontal.Start else TextAnchor.Horizontal.End, TextAnchor.Vertical.Middle))
            }
        }
        if (starts.isNotEmpty()) out.add(0, PolylineBatch(leaders.toFloatArray(), starts.toIntArray(), Stroke(style.color.withAlpha(0.55f), 0.8f)))
        return out
    }

    private fun wedge(lay: LayoutResult, u0: Double, u1: Double, v0: Double, v1: Double): ScenePath {
        val b = ScenePath.Builder()
        val buf = FloatArray(2)
        lay.coords.forward(u0, v1, lay.panel, buf, 0)
        b.moveTo(buf[0], buf[1])
        val emit: (Float, Float) -> Unit = { x, y -> b.lineTo(x, y) }
        val tol = Coordinates.DEFAULT_TOLERANCE
        lay.coords.line(u0, v1, u1, v1, lay.panel, tol, emit)
        lay.coords.line(u1, v1, u1, v0, lay.panel, tol, emit)
        lay.coords.line(u1, v0, u0, v0, lay.panel, tol, emit)
        // The fourth edge is curved too: the inner arc of a donut, or one point at the center of a pie.
        lay.coords.line(u0, v0, u0, v1, lay.panel, tol, emit)
        b.close()
        return b.build()
    }

    // The smallest gap between neighboring x positions, for bars on a continuous or time axis.
    private fun resolution(plot: BuiltPlot, layer: BuiltLayer): Double {
        return smallestStep(DoubleArray(layer.n) { u(plot, layer, it) }) ?: 0.1
    }

    private fun labels(plot: BuiltPlot, layer: BuiltLayer, lay: LayoutResult): List<SceneItem> {
        val out = ArrayList<SceneItem>()
        val buf = FloatArray(2)
        val base = plot.theme.typography.dataLabel
        val constant = (layer.spec.channels[Aes.Color] as? ChannelSpec.Constant)?.value as? PlotColor
        val size = (layer.spec.channels[Aes.Size] as? ChannelSpec.Constant)?.value as? Float
        for (i in 0 until layer.n) {
            val uu = u(plot, layer, i)
            val vv = v(plot, layer, i)
            if (!uu.isFinite() || !vv.isFinite()) continue
            val text = layer.labels?.get(i) ?: continue
            lay.coords.forward(uu, vv, lay.panel, buf, 0)
            val style = TextStyle(size ?: base.size, constant ?: base.color, base.weight, base.family)
            out += TextRun(text, buf[0], buf[1], style, TextAnchor.Center)
        }
        return out
    }

    private fun rule(plot: BuiltPlot, layer: BuiltLayer, lay: LayoutResult): List<SceneItem> {
        val value = layer.spec.ruleValue ?: return emptyList()
        val color = (layer.spec.channels[Aes.Color] as? ChannelSpec.Constant)?.value as? PlotColor ?: plot.theme.typography.axisTitle.color
        val pts = ArrayList<Float>()
        val buf = FloatArray(2)
        if (layer.spec.mark == MarkKind.HRule) {
            val vv = plot.y.positionOf(value)
            lay.coords.forward(0.0, vv, lay.panel, buf, 0)
            pts += buf[0]; pts += buf[1]
            lay.coords.line(0.0, vv, 1.0, vv, lay.panel, Coordinates.DEFAULT_TOLERANCE) { x, y -> pts += x; pts += y }
        } else {
            val uu = plot.x.positionOf(value)
            lay.coords.forward(uu, 0.0, lay.panel, buf, 0)
            pts += buf[0]; pts += buf[1]
            lay.coords.line(uu, 0.0, uu, 1.0, lay.panel, Coordinates.DEFAULT_TOLERANCE) { x, y -> pts += x; pts += y }
        }
        return listOf(PolylineBatch(pts.toFloatArray(), intArrayOf(0), Stroke(color, layer.spec.lineWidth ?: 1f, dash = layer.spec.dash ?: floatArrayOf(4f, 3f))))
    }

    private fun stroke(color: PlotColor, width: Float, dash: FloatArray? = null): Stroke = Stroke(color, width, dash = dash)

    private companion object {
        const val MAX_ANCHORS = 2000
        const val OUTSIDE = 0.05

        // One M4 column per pixel is exact only for thin lines with no antialiasing. With four, an antialiased
        // stroke differs from the full line by less than one pixel, measured in the raster tests.
        const val LOD_COLUMNS_PER_PIXEL = 4
    }
}

/** Fritsch and Carlson tangents: the curve through the points never overshoots them. */
internal fun monotoneTangents(x: DoubleArray, y: DoubleArray): DoubleArray {
    val n = x.size
    val m = DoubleArray(n)
    if (n < 2) return m
    val d = DoubleArray(n - 1) { (y[it + 1] - y[it]) / (x[it + 1] - x[it]).let { h -> if (h == 0.0) 1e-12 else h } }
    m[0] = d[0]
    m[n - 1] = d[n - 2]
    for (k in 1 until n - 1) m[k] = if (d[k - 1] * d[k] <= 0) 0.0 else (d[k - 1] + d[k]) / 2
    for (k in 0 until n - 1) {
        if (d[k] == 0.0) { m[k] = 0.0; m[k + 1] = 0.0; continue }
        val a = m[k] / d[k]
        val b = m[k + 1] / d[k]
        val s = a * a + b * b
        if (s > 9) {
            val t = 3 / kotlin.math.sqrt(s)
            m[k] = t * a * d[k]
            m[k + 1] = t * b * d[k]
        }
    }
    return m
}

/** The default count of visible points above which a scatter draws as a density image. */
internal const val DENSITY_THRESHOLD: Int = 200_000

/**
 * Bins of a stream on a grid of absolute time. Each bin is [width] time units wide, and [from] is a multiple of
 * the width, so a bin covers the same samples in every frame while the view scrolls.
 */
internal class StreamBins(val from: Long, val width: Long, val count: Int) {
    companion object {
        // About [bins] bins over [from, to), with edges on multiples of the bin width.
        fun align(from: Long, to: Long, bins: Int): StreamBins {
            val width = maxOf(1L, (to - from + bins - 1) / bins)
            val start = from.floorDiv(width) * width
            val count = ((to - start + width - 1) / width).toInt()
            return StreamBins(start, width, count)
        }
    }
}

