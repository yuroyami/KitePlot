/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.pipeline

import io.github.yuroyami.kiteplot.mark.SignalMark
import io.github.yuroyami.kiteplot.Aes
import io.github.yuroyami.kiteplot.AxisSpec
import io.github.yuroyami.kiteplot.ChannelSpec
import io.github.yuroyami.kiteplot.CoordSpec
import io.github.yuroyami.kiteplot.LegendPosition
import io.github.yuroyami.kiteplot.PieLabels
import io.github.yuroyami.kiteplot.ScaleKind
import io.github.yuroyami.kiteplot.color.PlotColor
import io.github.yuroyami.kiteplot.coord.Cartesian
import io.github.yuroyami.kiteplot.coord.Coordinates
import io.github.yuroyami.kiteplot.coord.Polar
import io.github.yuroyami.kiteplot.format.Decimal
import io.github.yuroyami.kiteplot.format.TickLabels
import io.github.yuroyami.kiteplot.format.UnitFormat
import io.github.yuroyami.kiteplot.guide.AxisTicks
import io.github.yuroyami.kiteplot.mark.LegendKey
import io.github.yuroyami.kiteplot.mark.PIE_LEADER
import io.github.yuroyami.kiteplot.mark.PointMark
import io.github.yuroyami.kiteplot.mark.pieLabelTexts
import io.github.yuroyami.kiteplot.mark.shape
import io.github.yuroyami.kiteplot.scale.Ticks
import io.github.yuroyami.kiteplot.scene.MarkerShape
import io.github.yuroyami.kiteplot.scene.SceneItem
import io.github.yuroyami.kiteplot.scene.SceneRect
import io.github.yuroyami.kiteplot.scene.TextAnchor
import io.github.yuroyami.kiteplot.scene.TextStyle
import io.github.yuroyami.kiteplot.text.TextShaper
import io.github.yuroyami.kiteplot.text.fit
import io.github.yuroyami.kiteplot.text.lines
import io.github.yuroyami.kiteplot.text.place
import io.github.yuroyami.kiteplot.theme.Theme
import kotlin.math.max
import kotlin.math.min

/** The output of the layout stage: every part of the plot in its place. */
internal class LayoutResult(
    val width: Float,
    val height: Float,
    /** The plot area, inside the axes. */
    val panel: SceneRect,
    val coords: Coordinates,
    /** The axes that show, for a Cartesian plot. */
    val axes: List<Axis>,
    /** The grid and the labels of a polar plot, or of a coordinate system that a user wrote. */
    val polar: BentAxes?,
    val legend: PlacedLegend,
    /** Where the legend sits, or null when the plot shows none. */
    val legendBox: SceneRect?,
    /** The title, the subtitle and the caption. */
    val header: List<SceneItem>,
    /** The point layers with more visible rows than the density limit. They draw as a density image. */
    val density: Set<String>,
) {
    /** The room to the left, top, right and bottom of the plot area. */
    val margins: FloatArray get() = floatArrayOf(panel.left, panel.top, width - panel.right, height - panel.bottom)

    fun axis(side: Side): Axis? = axes.firstOrNull { it.side == side }

    /** The same layout in a frame of an animation, with the ticks of [ticksOf] on each axis. */
    fun withTicks(ticksOf: (Axis) -> AxisTicks?): LayoutResult =
        LayoutResult(width, height, panel, coords, axes.map { it.with(ticksOf(it)) }, polar, legend, legendBox, header, density)
}

/** What a small plot leaves out, one step after another, so its marks keep their room. */
private enum class Detail {
    /** The plot shows everything. */
    Full,

    /** No axis titles, and a legend that picks its own place goes under the plot. */
    NoAxisTitles,

    /** Also no legend, subtitle or caption. */
    NoLegend,

    /** Also no title. */
    NoTitle,

    /** Only the marks, with a thin margin. */
    MarksOnly,
}

/** Measures text and gives every part of a plot its place: title, legend, axes and panel. */
internal class LayoutEngine(internal val shaper: TextShaper, private val densityThreshold: Int = DENSITY_THRESHOLD) {
    /**
     * Lays out [plot] in [width] by [height]. A small plot leaves out text step by step until the panel has room.
     *
     * [minInsets] holds the smallest left, top, right and bottom margins around the panel. A figure passes the
     * widest margins of a row or a column, so the plot areas of its panels line up. [tickSpans] holds the lengths
     * along x and y of the screen that pick the number of ticks, so panels that share an axis get the same ticks.
     *
     * A small plot has no axis titles. With [keepsTitles] it has them while the panel has room, because in a grid of
     * plots they can be the only names of the data.
     */
    fun layout(
        plot: BuiltPlot, width: Float, height: Float, minInsets: FloatArray? = null, tickSpans: FloatArray? = null, keepsTitles: Boolean = false,
    ): LayoutResult {
        val density = densityLayers(plot)
        val model = legendModel(plot, density)
        val first = if (!keepsTitles && (width < 200f || height < 120f)) Detail.NoAxisTitles else Detail.Full
        var best = attempt(plot, width, height, minInsets, tickSpans, first, model, density)
        for (detail in Detail.entries) {
            if (best.panel.width >= MIN_WIDTH && best.panel.height >= MIN_HEIGHT) break
            if (detail <= first) continue
            val next = attempt(plot, width, height, minInsets, tickSpans, detail, model, density)
            // In a figure the margins of the other panels can fix the panel. Then leaving out more text gains nothing.
            if (next.panel.width > best.panel.width || next.panel.height > best.panel.height) best = next
        }
        return best
    }

    private fun attempt(
        plot: BuiltPlot, width: Float, height: Float, minInsets: FloatArray?, tickSpans: FloatArray?, detail: Detail, model: LegendModel, density: Set<String>,
    ): LayoutResult {
        val theme = plot.theme
        val t = theme.typography
        val isBare = detail == Detail.MarksOnly
        val s = if (isBare) min(theme.spacing, min(width, height) / 10) else theme.spacing
        val coords: Coordinates = when (val c = plot.spec.coord) {
            is CoordSpec.Cartesian -> Cartesian(c.flip)
            is CoordSpec.Polar -> Polar(c.startDegrees, c.clockwise, c.innerRadius, c.thetaFromY)
            is CoordSpec.Custom -> c.system
        }

        val mirrored = plot.locale.isRightToLeft
        val header = ArrayList<SceneItem>()
        var top = s
        if (detail < Detail.NoTitle) plot.spec.title?.let { top = block(it.markup, s, top, width - 2 * s, t.title, header, mirrored) + s / 2 }
        if (detail < Detail.NoLegend) plot.spec.subtitle?.let { top = block(it.markup, s, top, width - 2 * s, t.subtitle, header, mirrored) + s / 2 }
        var bottom = height - s
        if (detail < Detail.NoLegend) plot.spec.caption?.let {
            val room = h(it.markup, t.caption) * shaper.lines(it.markup, t.caption, width - 2 * s).size
            block(it.markup, s, bottom - room, width - 2 * s, t.caption, header, mirrored)
            bottom -= room + s / 2
        }

        val position = when {
            model.isEmpty || detail >= Detail.NoLegend -> LegendPosition.None
            plot.spec.legend == LegendPosition.Auto -> if (detail > Detail.Full || width < 360f) LegendPosition.Bottom else if (mirrored) LegendPosition.Left else LegendPosition.Right
            else -> plot.spec.legend
        }
        val isBeside = position == LegendPosition.Right || position == LegendPosition.Left || position == LegendPosition.Inside
        // The room of an inside legend is known only with the panel.
        var legend = PlacedLegend.of(if (position == LegendPosition.None) LegendModel(emptyList(), null) else model, this, t.legend, isBeside,
            if (isBeside) width / 3 else width - 2 * s, if (isBeside) bottom - top else (bottom - top) * LEGEND_SHARE)
        var left = s
        var right = width - s
        var legendBox: SceneRect? = null
        when (position) {
            LegendPosition.Right -> {
                right -= legend.width + s
                legendBox = SceneRect(right + s, top, right + s + legend.width, top + legend.height)
            }
            LegendPosition.Left -> {
                legendBox = SceneRect(s, top, s + legend.width, top + legend.height)
                left += legend.width + s
            }
            LegendPosition.Bottom -> {
                bottom -= legend.height + s
                val x = if (mirrored) width - s - legend.width else s
                legendBox = SceneRect(x, bottom + s, x + legend.width, bottom + s + legend.height)
            }
            LegendPosition.Top -> {
                val x = if (mirrored) width - s - legend.width else s
                legendBox = SceneRect(x, top, x + legend.width, top + legend.height)
                top += legend.height + s
            }
            else -> Unit
        }

        var axes = emptyList<Axis>()
        var polarAxes: BentAxes? = null
        var panel: SceneRect
        if (coords is Polar) {
            val polar = PolarAxes(plot, coords, this, plot.spec.x.visible && theme.axisLabels && !isBare)
            polarAxes = polar
            // Outside slice labels need room for the widest label and its leader line on each side.
            val beside = plot.layers.filter { it.spec.pieLabels == PieLabels.Outside }.flatMap { pieLabelTexts(it) }
                .maxOfOrNull { w(it.second, t.tickLabel) }?.let { it + PIE_LEADER + 4f } ?: 0f
            val above = if (beside > 0f) h("0", t.tickLabel) else 0f
            val pad = if (coords.thetaFromV && !isBare) h("0", t.tickLabel) + s else 0f
            panel = polar.panel(SceneRect(left + pad + beside, top + pad + above, right - pad - beside, bottom - pad - above))
        } else if (coords !is Cartesian) {
            val warped = WarpedAxes(plot, coords, this, theme.axisLabels && !isBare)
            polarAxes = warped
            panel = warped.panel(SceneRect(left, top, right, bottom))
        } else {
            axes = axes(plot, coords.flip, detail, width, height)
            val bottomAxis = axes.firstOrNull { it.side == Side.Bottom }
            val upright = axes.filter { it.side != Side.Bottom }
            val halfLine = if (upright.isEmpty()) 0f else h("0", t.tickLabel) / 2
            fun inside(): SceneRect {
                val r = SceneRect(
                    left + (axes.firstOrNull { it.side == Side.Left }?.depth ?: 0f),
                    top + halfLine + (upright.maxOfOrNull { it.headRoom } ?: 0f),
                    // The last label of the bottom axis is centered on the edge of the panel, so it needs a little room too.
                    right - (if (isBare) 0f else s) - (axes.firstOrNull { it.side == Side.Right }?.depth ?: 0f),
                    bottom - (bottomAxis?.depth ?: 0f),
                )
                if (minInsets == null) return r
                return SceneRect(max(r.left, minInsets[0]), max(r.top, minInsets[1]), min(r.right, width - minInsets[2]), min(r.bottom, height - minInsets[3]))
            }
            panel = inside()
            // More room for labels makes the panel smaller, which can pick other ticks. That settles after a few rounds.
            for (round in 1..4) {
                if (panel.width < 1f || panel.height < 1f) break
                var isSettled = true
                for (a in axes) {
                    val length = if (a.side == Side.Bottom) tickSpans?.get(0) ?: panel.width else tickSpans?.get(1) ?: panel.height
                    if (!a.fit(length)) isSettled = false
                }
                panel = inside()
                if (isSettled) break
            }
            if ((plot.spec.coord as? CoordSpec.Cartesian)?.equalAspect == true) {
                val fitted = equalAspect(panel, plot)
                for (a in axes) a.shift = fitted.left - panel.left
                panel = fitted
            }
        }
        if (position == LegendPosition.Inside) {
            legend = PlacedLegend.of(model, this, t.legend, true, panel.width / 2, panel.height - 2 * s)
            val x = if (mirrored) panel.left + s else panel.right - legend.width - s
            legendBox = SceneRect(x, panel.top + s, x + legend.width, panel.top + s + legend.height)
        }
        // The panel of a plot that is smaller than its margins still has a size, so nothing divides by zero.
        panel = SceneRect(panel.left, panel.top, max(panel.right, panel.left + 1f), max(panel.bottom, panel.top + 1f))
        return LayoutResult(width, height, panel, coords, axes, polarAxes, legend, legendBox, header, density)
    }

    // The axes that show. A flipped plot has its x axis on the left. From right to left, left and right change places.
    private fun axes(plot: BuiltPlot, flip: Boolean, detail: Detail, width: Float, height: Float): List<Axis> {
        val theme = plot.theme
        if (detail == Detail.MarksOnly) return emptyList()
        val mirrored = plot.locale.isRightToLeft
        val main = if (mirrored) Side.Right else Side.Left
        fun axis(side: Side, scale: PositionScale, spec: AxisSpec, default: String?, isSecond: Boolean = false): Axis? {
            if (!spec.visible) return null
            val title = when {
                detail > Detail.Full || spec.labelsHidden -> null
                else -> spec.title?.markup ?: default.takeIf { theme.axisLabels } ?: "".takeIf { theme.axisLabels && (scale as? PositionScale.Continuous)?.titledFormat != null }
            }
            // Without a title, each label names the unit.
            val labeled = if (title != null && scale is PositionScale.Continuous) scale.titled() else scale
            return Axis(side, labeled, spec.ticks, title, theme.axisLabels && !spec.labelsHidden, this, theme, width, height, spec.hasGrid && !isSecond, mirrored)
        }
        val x = axis(if (flip) main else Side.Bottom, plot.x, plot.spec.x, plot.defaultTitle(Aes.X))
        val y = axis(if (flip) Side.Bottom else main, plot.y, plot.spec.y, plot.defaultTitle(Aes.Y))
        val second = plot.y2?.takeIf { !flip }?.let { axis(if (mirrored) Side.Left else Side.Right, it, plot.spec.y2 ?: AxisSpec.Default, null, isSecond = true) }
        return listOfNotNull(x, y, second)
    }

    // Writes [markup] in lines from ([x], [y]) down, and returns the y under the last one. A [mirrored] text ends at the right.
    private fun block(markup: String, x: Float, y: Float, width: Float, style: TextStyle, out: MutableList<SceneItem>, mirrored: Boolean): Float {
        val anchor = TextAnchor(if (mirrored) TextAnchor.Horizontal.End else TextAnchor.Horizontal.Start, TextAnchor.Vertical.Top)
        val height = h(markup, style)
        val lines = shaper.lines(markup, style, width)
        lines.forEachIndexed { i, line -> out += place(line, if (mirrored) x + width else x, y + i * height, style, anchor) }
        return y + lines.size * height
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

    // Point layers with more rows in view than the limit. Only a layer with more rows than the limit is counted.
    private fun densityLayers(plot: BuiltPlot): Set<String> {
        if (plot.spec.coord !is CoordSpec.Cartesian) return emptySet()
        val out = HashSet<String>()
        for (layer in plot.layers) {
            val signal = layer.spec.signal
            if (signal?.density != null && layer.spec.name !in plot.hidden && plot.x.isEven && plot.y.isEven && SignalMark.countIn(signal.signal, plot.x) > densityThreshold) out += layer.spec.name
            if (layer.spec.shape !== PointMark || layer.n <= densityThreshold || layer.spec.name in plot.hidden) continue
            val xs = layer.x ?: continue
            val ys = layer.y ?: continue
            var visible = 0
            val ex = plot.x.evenSteps()
            val ey = plot.y.evenSteps()
            val xn = xs.numbers
            val yn = ys.numbers
            if (ex != null && ey != null && xn != null && yn != null) {
                val byX = layer.rows.byX
                val inX = if (byX == null) 0 until layer.n else byX.between(plot.x)
                val xn = byX?.xs ?: xn
                val yn = byX?.ys ?: yn
                if (inX.last - inX.first >= densityThreshold) for (i in inX) {
                    val u = (xn[i] - ex[0]) * ex[1]
                    val v = (yn[i] - ey[0]) * ey[1]
                    if (u >= 0.0 && u <= 1.0 && v >= 0.0 && v <= 1.0 && ++visible > densityThreshold) break
                }
            } else for (i in 0 until layer.n) {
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
        val markers = plot.markers
        val keyed = plot.color.keyed?.takeIf {
            plot.layers.none { it.spec.pieLabels == PieLabels.Outside } && plot.layers.any { it.spec.keysInLegend && it.colorKeys?.kind == ScaleKind.Category }
        }
        // Colors and shapes of the same levels share their entries.
        val merged = keyed != null && markers.levels.isNotEmpty() && keyed.levels.toSet() == markers.levels.toSet()
        // Lines show their level as a dash, and points as a shape.
        val shaped = plot.layers.filter { it.spec.keysInLegend && it.rows.shapeKeys != null }
        val hasDashes = shaped.any { it.spec.shape.dashesByLevel }
        if (keyed != null) {
            val layer = plot.layers.first { it.spec.keysInLegend && it.colorKeys?.kind == ScaleKind.Category }
            for (level in keyed.levels) {
                entries += LegendEntry(level, keyed.keys.colorOf(level) ?: PlotColor.Black, layer.spec.shape.legendKey, if (merged) markers.shapeOf(level, theme) else MarkerShape.Circle, if (merged && hasDashes) markers.dashOf(level) else layer.spec.dash, layer.spec.lineWidth ?: theme.lineWidth)
            }
        }
        for (layer in plot.layers) {
            val dense = layer.spec.name in density
            if ((!layer.spec.showInLegend && !dense) || layer.colorKeys != null) continue
            entries += LegendEntry(
                layer.spec.name, layer.seriesColor, layer.spec.shape.legendKey, layer.markerShape, layer.spec.dash ?: layer.spec.shape.dash, layer.spec.lineWidth ?: theme.lineWidth,
                note = if (dense) "density" else null, custom = layer.spec.custom, label = layer.spec.legendLabel?.markup ?: layer.spec.name,
            )
        }
        val ink = theme.typography.legend.color
        val levelKey = if (shaped.all { it.spec.shape.dashesByLevel }) LegendKey.Line else LegendKey.Dot
        if (!merged && shaped.isNotEmpty()) for (level in markers.levels) entries += LegendEntry(level, ink, levelKey, markers.shapeOf(level, theme), markers.dashOf(level).takeIf { hasDashes }, theme.lineWidth)
        val sized = markers.sizes?.takeIf { plot.layers.any { it.spec.keysInLegend && it.rows.sizeValues != null } }
        if (sized != null) {
            // Round values show how size grows. Ask for more of them until at least two lie in the range.
            val values = if (sized.high > sized.low) {
                (3..8).firstNotNullOfOrNull { count -> Ticks.linear(sized.low, sized.high, count).filter { it.toDouble() in sized.low..sized.high }.takeIf { it.size >= 2 } }
                    ?: listOf(sized.low, sized.high).map { Decimal.significant(it, 3) }
            } else listOf(Decimal.significant(sized.low, 3))
            for ((value, label) in values.zip(markers.sizeUnit?.let { UnitFormat(it, even = true, symbols = plot.locale.numbers).formatAll(values) } ?: TickLabels.of(values, plot.locale.numbers))) {
                entries += LegendEntry(label, ink, LegendKey.Dot, MarkerShape.Circle, null, theme.lineWidth, size = markers.sizeOf(value.toDouble(), theme))
            }
        }
        for (e in entries) e.hidden = e.size == null && e.series in plot.hidden
        val bar = plot.color.continuous
        // One series alone needs no legend, unless the legend must say that it shows density. Next to a layer of another
        // color, such as a mean over candles, the reader needs its name.
        val only = entries.singleOrNull()
        val stands = only != null && plot.layers.any {
            it.n > 0 && it.spec.name != only.series && !it.spec.shape.isRule && (it.colors.firstOrNull() ?: it.seriesColor.argb) != only.color.argb
        }
        val show = keyed != null || sized != null || markers.levels.isNotEmpty() || entries.size >= 2 || stands || density.isNotEmpty()
        return LegendModel(if (show) entries else emptyList(), bar)
    }

    fun w(text: String, style: TextStyle): Float = shaper.measure(text, style).width
    fun h(text: String, style: TextStyle): Float = shaper.measure(text, style).height

    /** The text item for [markup] with its point [anchor] at ([x], [y]), turned by [rotation] degrees around that point. */
    fun place(markup: String, x: Float, y: Float, style: TextStyle, anchor: TextAnchor, rotation: Float = 0f): SceneItem =
        shaper.place(markup, x, y, style, anchor, rotation)

    /** [markup] cut to [width] with an ellipsis. */
    fun fit(markup: String, style: TextStyle, width: Float): String = shaper.fit(markup, style, width)

    /** Writes the title of a figure and returns the y under it. */
    fun title(markup: String, theme: Theme, width: Float, out: MutableList<SceneItem>, mirrored: Boolean): Float =
        block(markup, theme.spacing, theme.spacing, width - 2 * theme.spacing, theme.typography.title, out, mirrored)

    /** The height of one line of a legend: its text or its key, whichever is taller. */
    fun legendLine(style: TextStyle): Float = max(h("Ag", style), 14f) + 4f

    private companion object {
        /** The smallest panel that a plot accepts before it leaves out more text. */
        const val MIN_WIDTH = 32f
        const val MIN_HEIGHT = 20f

        /** The most of the height that a legend above or under the plot can take. */
        const val LEGEND_SHARE = 0.4f
    }
}

/** The default count of visible points above which a scatter draws as a density image. */
internal const val DENSITY_THRESHOLD: Int = 200_000

/** The title of an axis with no title of its own: the name of the first column that it shows. The columns of a grid, an image and a signal have names that the library made. */
internal fun BuiltPlot.defaultTitle(aes: Aes): String? = spec.layers.firstNotNullOfOrNull { l -> (l.channels[aes] as? ChannelSpec.Scaled)?.column?.takeIf { l.signal == null && l.raster == null } }
