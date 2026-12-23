/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.pipeline

import io.github.yuroyami.kiteplot.scale.Interval
import io.github.yuroyami.kiteplot.MarkerScales
import io.github.yuroyami.kiteplot.Aes
import io.github.yuroyami.kiteplot.ExperimentalKitePlotApi
import io.github.yuroyami.kiteplot.FigurePanel
import io.github.yuroyami.kiteplot.FigureSpec
import io.github.yuroyami.kiteplot.LegendPosition
import io.github.yuroyami.kiteplot.PlotSpec
import io.github.yuroyami.kiteplot.Share
import io.github.yuroyami.kiteplot.coord.Cartesian
import io.github.yuroyami.kiteplot.lod.M4
import io.github.yuroyami.kiteplot.scene.Layer
import io.github.yuroyami.kiteplot.scene.RectBatch
import io.github.yuroyami.kiteplot.scene.Scene
import io.github.yuroyami.kiteplot.scene.SceneItem
import io.github.yuroyami.kiteplot.scene.SceneRect
import io.github.yuroyami.kiteplot.scene.Transform
import io.github.yuroyami.kiteplot.text.CachingTextShaper
import io.github.yuroyami.kiteplot.text.TextShaper
import io.github.yuroyami.kiteplot.theme.Theme
import kotlin.math.max

/** One finished picture of a figure. A frame never changes, so any thread can read it. */
public class FigureFrame internal constructor(
    /** What a renderer draws. */
    @property:ExperimentalKitePlotApi
    public val scene: Scene,
    /** The plot area of each panel, in the order of [FigureSpec.panels], in figure units. */
    public val panels: List<SceneRect>,
    /** A text for screen readers: the figure title, then a summary of each panel, led by its title or subtitle. */
    public val summary: String,
)

/**
 * Turns a [FigureSpec] into one scene. It builds every panel, shares the scales that the figure asks for, lines
 * up the plot areas of each row and each column, and draws one legend for the whole figure.
 *
 * A pipeline is not thread-safe.
 */
@ExperimentalKitePlotApi
public class FigurePipeline(shaper: TextShaper = TextShaper.Monospace) {
    private val text = CachingTextShaper(io.github.yuroyami.kiteplot.text.math.MathAwareShaper(shaper))
    private val layoutEngine = LayoutEngine(text)

    /** The scene of [figure] at [width] by [height] scene units. A figure without a theme takes [theme], or the default theme that [dark] picks. */
    @ExperimentalKitePlotApi
    public fun scene(figure: FigureSpec, width: Float, height: Float, dark: Boolean = false, pixelScale: Float = 1f, theme: Theme? = null): Scene =
        frame(figure, width, height, dark, pixelScale, theme).scene

    /** The frame of [figure] at [width] by [height] scene units. A figure without a theme takes [theme], or the default theme that [dark] picks. */
    public fun frame(figure: FigureSpec, width: Float, height: Float, dark: Boolean = false, pixelScale: Float = 1f, theme: Theme? = null): FigureFrame =
        draw(figure, width, height, pixelScale, figure.theme ?: theme ?: Theme.default(dark))

    private fun draw(figure: FigureSpec, width: Float, height: Float, pixelScale: Float, theme: Theme): FigureFrame {
        require(width > 0f && height > 0f) { "a figure needs a positive size, got $width by $height" }
        val s = theme.spacing
        val grid = figure.panels.filter { !it.isInset }
        val specs = shared(figure, grid, theme)

        // One legend stands for the whole figure: the entries of every panel, each label once. Shared color levels
        // and series names make a label the same color in every panel.
        var top = 0f
        val title = ArrayList<SceneItem>()
        figure.title?.let { top = layoutEngine.title(it.markup, theme, width, title) + s / 2 }
        val withLegend = specs.filter { it.legend != LegendPosition.None }.map { spec ->
            spec.copy(legend = LegendPosition.Right).let { Builder.build(it, it.theme ?: theme) }
        }
        val models = withLegend.map { layoutEngine.legendOf(it) }
        val entries = models.flatMap { it.entries }.distinctBy { it.label to it.size }
        val colorbar = models.firstNotNullOfOrNull { it.colorbar }
        val sourceIndex = models.indexOfFirst { !it.isEmpty }
        var legendLayer: Layer? = null
        var right = width
        if (sourceIndex >= 0) {
            val legend = PlacedLegend.of(LegendModel(entries, colorbar), layoutEngine, theme.typography.legend, vertical = true, width / 3, height - top - 2 * s)
            right = width - legend.width - 2 * s
            val items = ArrayList<SceneItem>()
            val anchors = ArrayList<SceneItem>()
            legend.draw(withLegend[sourceIndex], Cartesian(), SceneRect(0f, 0f, right, height), right + s, top + s, items, anchors)
            legendLayer = Layer("legend", items + anchors)
        }

        // The cell edges of the grid area.
        val area = SceneRect(0f, top, right, height)
        val xs = edges(area.left, area.right, figure.widths, figure.gap)
        val ys = edges(area.top, area.bottom, figure.heights, figure.gap)
        fun cell(p: FigurePanel): SceneRect = SceneRect(xs[p.column * 2], ys[p.row * 2], xs[(p.column + p.columnSpan - 1) * 2 + 1], ys[(p.row + p.rowSpan - 1) * 2 + 1])

        // First pass: each panel alone. Second pass: the widest margins of each row and column, so plot areas line up.
        val builts = grid.indices.map { i -> specs[i].copy(legend = LegendPosition.None).let { Builder.build(it, it.theme ?: theme) } }
        val first = grid.indices.map { i -> val c = cell(grid[i]); layoutEngine.layout(builts[i], c.width, c.height) }
        val leftOf = FloatArray(figure.columns); val rightOf = FloatArray(figure.columns)
        val topOf = FloatArray(figure.rows); val bottomOf = FloatArray(figure.rows)
        for ((i, p) in grid.withIndex()) {
            val c = cell(p); val panel = first[i].panel
            leftOf[p.column] = max(leftOf[p.column], panel.left)
            rightOf[p.column + p.columnSpan - 1] = max(rightOf[p.column + p.columnSpan - 1], c.width - panel.right)
            topOf[p.row] = max(topOf[p.row], panel.top)
            bottomOf[p.row + p.rowSpan - 1] = max(bottomOf[p.row + p.rowSpan - 1], c.height - panel.bottom)
        }
        // Panels that share an axis take their ticks from the shortest panel of the group, so the ticks match.
        val second = grid.indices.map { i ->
            val p = grid[i]; val c = cell(p)
            layoutEngine.layout(builts[i], c.width, c.height, floatArrayOf(leftOf[p.column], topOf[p.row], rightOf[p.column + p.columnSpan - 1], bottomOf[p.row + p.rowSpan - 1]))
        }
        val xGroups = groups(grid, figure.shareX)
        val yGroups = groups(grid, figure.shareY)
        val spans = grid.indices.map { i ->
            val flip = (builts[i].spec.coord as? io.github.yuroyami.kiteplot.CoordSpec.Cartesian)?.flip == true
            fun along(k: Int, x: Boolean) = if (x != flip) second[k].panel.width else second[k].panel.height
            val sx = xGroups[i]?.minOf { along(it, true) } ?: along(i, true)
            val sy = yGroups[i]?.minOf { along(it, false) } ?: along(i, false)
            if (flip) floatArrayOf(sy, sx) else floatArrayOf(sx, sy)
        }
        val layers = ArrayList<Layer>()
        if (theme.background.alpha > 0) layers += Layer("figure-background", listOf(RectBatch(floatArrayOf(0f, 0f, width, height), intArrayOf(theme.background.argb))))
        val areas = ArrayList<SceneRect>()
        for ((i, p) in grid.withIndex()) {
            val c = cell(p)
            val insets = floatArrayOf(leftOf[p.column], topOf[p.row], rightOf[p.column + p.columnSpan - 1], bottomOf[p.row + p.rowSpan - 1])
            val lay = layoutEngine.layout(builts[i], c.width, c.height, insets, spans[i])
            areas += SceneRect(c.left + lay.panel.left, c.top + lay.panel.top, c.left + lay.panel.right, c.top + lay.panel.bottom)
            layers += placed(write(builts[i], lay, pixelScale), i, c)
        }
        for ((k, p) in figure.panels.withIndex()) {
            val box = p.insetBox ?: continue
            val c = SceneRect(area.left + box[0] * area.width, area.top + box[1] * area.height, area.left + box[2] * area.width, area.top + box[3] * area.height)
            val built = Builder.build(p.spec.copy(legend = LegendPosition.None), p.spec.theme ?: theme)
            val lay = layoutEngine.layout(built, c.width, c.height)
            areas += SceneRect(c.left + lay.panel.left, c.top + lay.panel.top, c.left + lay.panel.right, c.top + lay.panel.bottom)
            layers += placed(write(built, lay, pixelScale), k, c)
        }
        if (title.isNotEmpty()) layers += Layer("figure-title", title)
        legendLayer?.let { layers += it }
        val summary = buildString {
            append((figure.title ?: "Figure").toString()).append(", ").append(figure.panels.size).append(if (figure.panels.size == 1) " panel." else " panels.")
            for ((i, b) in builts.withIndex()) {
                val name = (b.spec.title ?: b.spec.subtitle ?: "Panel ${i + 1}").toString()
                append(' ').append(name).append(": ").append(Summary.of(b))
            }
        }
        return FigureFrame(Scene(width, height, layers), areas, summary)
    }

    // Each panel has a writer of its own, so the live layers of two panels never share a buffer.
    private fun write(plot: BuiltPlot, lay: LayoutResult, pixelScale: Float): Scene = SceneWriter(layoutEngine, M4.THRESHOLD).write(plot, lay, pixelScale)

    // The layers of one panel, moved to its cell. Each id gets the panel index, so ids stay unique.
    private fun placed(scene: Scene, index: Int, cell: SceneRect): List<Layer> {
        val move = Transform.translate(cell.left, cell.top)
        return scene.layers.map { l ->
            Layer("panel-$index/${l.id}", l.items, l.clip, if (l.transform.isIdentity) move else l.transform.then(move), l.opacity, l.blend, l.volatile, l.version)
        }
    }

    // The start and end of each cell along one side, as pairs: [start0, end0, start1, end1, ...].
    private fun edges(from: Float, to: Float, weights: FloatArray, gap: Float): FloatArray {
        val total = weights.sum()
        val room = (to - from) - gap * (weights.size - 1)
        val out = FloatArray(weights.size * 2)
        var at = from
        for (i in weights.indices) {
            val size = room * weights[i] / total
            out[i * 2] = at
            out[i * 2 + 1] = at + size
            at += size + gap
        }
        return out
    }

    // The specs of the grid panels with shared domains, shared category and color levels, and the inner labels hidden.
    private fun shared(figure: FigureSpec, grid: List<FigurePanel>, theme: Theme): List<PlotSpec> {
        if (grid.isEmpty()) return emptyList()
        val built = grid.map { Builder.build(it.spec, it.spec.theme ?: theme) }
        val colorLevels = LinkedHashSet<String>()
        for (b in built) b.color.keyed?.let { colorLevels += it.levels }
        val shapeLevels = built.flatMap { it.markers.levels }.distinct()
        val sizes = built.mapNotNull { it.markers.sizes }
        val markers = MarkerScales(
            colorLevels.toList().takeIf { it.toSet() == shapeLevels.toSet() } ?: shapeLevels,
            if (sizes.isEmpty()) null else Interval(sizes.minOf { it.low }, sizes.maxOf { it.high }),
        )
        // Named series take palette colors by name over the whole figure, so two panels never give two names one
        // color, and one name keeps its color in every panel. An unnamed series keeps the color it has alone.
        val seriesNames = grid.flatMap { p -> p.spec.layers.filter { it.channels[Aes.Color] == null && it.showInLegend }.map { it.name } }.distinct()
            .takeIf { it.size > 1 }
        val xGroups = groups(grid, figure.shareX)
        val yGroups = groups(grid, figure.shareY)
        val xs = grid.indices.map { i -> union(xGroups[i]?.map { built[it].x }) }
        val ys = grid.indices.map { i -> union(yGroups[i]?.map { built[it].y }) }
        val bottomRow = IntArray(figure.columns) { -1 }
        for (p in grid) for (c in p.column until p.column + p.columnSpan) bottomRow[c] = max(bottomRow[c], p.row + p.rowSpan - 1)
        return grid.mapIndexed { i, p ->
            val spec = p.spec
            val flipped = (spec.coord as? io.github.yuroyami.kiteplot.CoordSpec.Cartesian)?.flip == true
            var x = xs[i]?.let { spec.x.shared(it.min, it.max, it.levels) } ?: spec.x
            var y = ys[i]?.let { spec.y.shared(it.min, it.max, it.levels) } ?: spec.y
            if (!flipped) {
                // A shared axis shows its labels once: x under the bottom row, y left of the first column.
                // Only a scale that is really shared hides them: scales of different kinds stay apart.
                if (xs[i] != null && figure.shareX in setOf(Share.Column, Share.All) && p.row + p.rowSpan - 1 < bottomRow[p.column]) x = x.withLabelsHidden()
                if (ys[i] != null && figure.shareY in setOf(Share.Row, Share.All) && p.column > 0) y = y.withLabelsHidden()
            }
            spec.copy(x = x, y = y, colorLevels = colorLevels.toList().ifEmpty { null }, seriesNames = seriesNames, markers = markers)
        }
    }

    // For each panel, the indices of the panels it shares a scale with, or null for its own scale.
    private fun groups(grid: List<FigurePanel>, share: Share): List<List<Int>?> = grid.mapIndexed { i, p ->
        when (share) {
            Share.None -> null
            Share.All -> grid.indices.toList()
            Share.Row -> grid.indices.filter { grid[it].row == p.row }
            Share.Column -> grid.indices.filter { grid[it].column == p.column }
        }
    }

    private class Domain(val min: Double?, val max: Double?, val levels: List<String>?)

    // The union of the domains of the given scales. Scales of different kinds are left as they are.
    private fun union(scales: List<PositionScale>?): Domain? {
        if (scales == null || scales.size < 2) return null
        return when {
            scales.all { it is PositionScale.Continuous } -> {
                val d = scales.map { (it as PositionScale.Continuous).scale.domain }
                Domain(d.minOf { it.low }, d.maxOf { it.high }, null)
            }
            scales.all { it is PositionScale.Time } -> {
                val d = scales.map { (it as PositionScale.Time).scale }
                Domain(d.minOf { millisOf(it.start, it.unit) }, d.maxOf { millisOf(it.end, it.unit) }, null)
            }
            scales.all { it is PositionScale.Category } -> {
                val levels = LinkedHashSet<String>()
                scales.forEach { levels += (it as PositionScale.Category).band.levels }
                Domain(null, null, levels.toList())
            }
            else -> null
        }
    }
}

/** The scene of this figure at [width] by [height] scene units. */
@ExperimentalKitePlotApi
public fun FigureSpec.toScene(
    width: Float,
    height: Float,
    dark: Boolean = false,
    shaper: TextShaper = TextShaper.Monospace,
    pixelScale: Float = 1f,
): Scene = FigurePipeline(shaper).scene(this, width, height, dark, pixelScale)
