/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.pipeline

import io.github.yuroyami.kiteplot.Aes
import io.github.yuroyami.kiteplot.ChannelSpec
import io.github.yuroyami.kiteplot.CoordSpec
import io.github.yuroyami.kiteplot.LegendPosition
import io.github.yuroyami.kiteplot.PieLabels
import io.github.yuroyami.kiteplot.ScaleKind
import io.github.yuroyami.kiteplot.color.PlotColor
import io.github.yuroyami.kiteplot.coord.Cartesian
import io.github.yuroyami.kiteplot.coord.Coordinates
import io.github.yuroyami.kiteplot.coord.Polar
import io.github.yuroyami.kiteplot.guide.AxisTicks
import io.github.yuroyami.kiteplot.mark.PIE_LEADER
import io.github.yuroyami.kiteplot.mark.PointMark
import io.github.yuroyami.kiteplot.mark.pieLabelTexts
import io.github.yuroyami.kiteplot.mark.shape
import io.github.yuroyami.kiteplot.scene.MarkerShape
import io.github.yuroyami.kiteplot.scene.SceneRect
import io.github.yuroyami.kiteplot.scene.TextStyle
import io.github.yuroyami.kiteplot.text.TextShaper
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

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
            for (round in 0..2) {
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
                if (panel.width < 10f || panel.height < 10f) break
                val countBefore = maxBottomCount
                // [tickSpans] picks the tick count for a given length, so panels that share an axis get the same ticks.
                bt = if (bottomVisible) bottomScale!!.ticks(tickSpans?.get(0) ?: panel.width, true, maxBottomCount) else null
                lt = if (leftVisible) leftScale!!.ticks(tickSpans?.get(1) ?: panel.height, false) else null
                val newLeft = if (leftHidden) 0f else lt?.labels?.maxOfOrNull { w(it, t.tickLabel) } ?: 0f
                rt = rightScale?.let { it.ticks(tickSpans?.get(1) ?: panel.height, false) }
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
                // Long numbers get fewer ticks. They never turn, because a turned number is hard to read.
                if (b != null && !bottomHidden && bottomScale !is PositionScale.Category && b.labels.size > 2) {
                    val room = b.labels.maxOf { w(it, t.tickLabel) } + 8f
                    if (room * b.labels.size > panel.width) maxBottomCount = min(maxBottomCount, max(2, floor(panel.width / room).toInt()))
                }
                if (!bottomHidden) b?.context?.let { newBottom += labelH + 2f }
                if (newLeft <= leftLabelW && newBottom <= bottomLabelH && newRight <= rightLabelW && maxBottomCount == countBefore) break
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
            if (layer.spec.shape !== PointMark || layer.n <= densityThreshold || layer.spec.name in plot.hidden) continue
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
                entries += LegendEntry(level, keyed.keys.colorOf(level) ?: PlotColor.Black, layer.spec.shape.legendKey, MarkerShape.Circle, layer.spec.dash, layer.spec.lineWidth ?: theme.lineWidth)
            }
        }
        for (layer in plot.layers) {
            val dense = layer.spec.name in density
            if ((!layer.spec.showInLegend && !dense) || layer.colorKeys != null) continue
            val shape = (layer.spec.channels[Aes.Shape] as? ChannelSpec.Constant)?.value as? MarkerShape ?: MarkerShape.Circle
            entries += LegendEntry(
                layer.spec.name, layer.seriesColor, layer.spec.shape.legendKey, shape, layer.spec.dash, layer.spec.lineWidth ?: theme.lineWidth,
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

/** The default count of visible points above which a scatter draws as a density image. */
internal const val DENSITY_THRESHOLD: Int = 200_000
