/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.pipeline

import io.github.yuroyami.kiteplot.scale.Interval
import io.github.yuroyami.kiteplot.MarkerScales
import io.github.yuroyami.kiteplot.Aes
import io.github.yuroyami.kiteplot.AxisSpec
import io.github.yuroyami.kiteplot.ExperimentalKitePlotApi
import io.github.yuroyami.kiteplot.FigureLegend
import io.github.yuroyami.kiteplot.FigurePanel
import io.github.yuroyami.kiteplot.FigureSpec
import io.github.yuroyami.kiteplot.Label
import io.github.yuroyami.kiteplot.LegendPosition
import io.github.yuroyami.kiteplot.PlotSpec
import io.github.yuroyami.kiteplot.ScaleKind
import io.github.yuroyami.kiteplot.Share
import io.github.yuroyami.kiteplot.coord.Cartesian
import io.github.yuroyami.kiteplot.interact.DrawingTool
import io.github.yuroyami.kiteplot.interact.PlotDrawing
import io.github.yuroyami.kiteplot.interact.FigureView
import io.github.yuroyami.kiteplot.interact.MarkKey
import io.github.yuroyami.kiteplot.interact.PlotAction
import io.github.yuroyami.kiteplot.interact.PlotAxes
import io.github.yuroyami.kiteplot.interact.PlotView
import io.github.yuroyami.kiteplot.interact.ViewRules
import io.github.yuroyami.kiteplot.lod.M4
import io.github.yuroyami.kiteplot.mark.MarkFrame
import io.github.yuroyami.kiteplot.scene.Layer
import io.github.yuroyami.kiteplot.scene.RectBatch
import io.github.yuroyami.kiteplot.scene.Scene
import io.github.yuroyami.kiteplot.scene.SceneItem
import io.github.yuroyami.kiteplot.scene.SceneRect
import io.github.yuroyami.kiteplot.scene.SemanticAnchor
import io.github.yuroyami.kiteplot.scene.Transform
import io.github.yuroyami.kiteplot.text.CachingTextShaper
import io.github.yuroyami.kiteplot.text.TextShaper
import io.github.yuroyami.kiteplot.format.PlotLocale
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
    /** The zoom and the selection of each panel that this frame shows. */
    public val view: FigureView,
    // The panels in drawing order, so the last one that holds a point is the one on top.
    private val placed: List<PlacedPanel>,
    private val sharedLegend: List<LegendItem>,
    private val spec: FigureSpec,
) {
    private fun legendAnchors(layer: String): List<SemanticAnchor> =
        Scene(scene.width, scene.height, scene.layers.filter { it.id == layer }).anchors().filter { it.role == "legend" }

    // The place of each legend entry in the figure, with its series.
    private val legendBoxes: List<Pair<SceneRect, String?>> by lazy(LazyThreadSafetyMode.PUBLICATION) {
        if (spec.legend == FigureLegend.Shared) legendAnchors("legend").map { it.bounds to it.series }
        else placed.flatMap { p -> legendAnchors("panel-${p.index}/semantics").map { it.bounds.moved(p.cell.left, p.cell.top) to it.series } }
    }

    /** The series whose legend entry is at the scene point ([x], [y]), or null. With [FigureLegend.PerPanel], [panelAt] gives its panel. */
    public fun legendAt(x: Float, y: Float): String? = legendBoxes.firstOrNull { it.first.contains(x, y) }?.second

    /** The entries of the legend that explains the panel with the index [panel]: its own, or the one of the figure. */
    public fun legendOf(panel: Int): List<LegendItem> =
        if (spec.legend == FigureLegend.Shared) sharedLegend else placed.firstOrNull { it.index == panel }?.legend.orEmpty()

    /** The marks that the scene describes for screen readers, panel by panel in the order of [panels]. See [PlotFrame.marks]. */
    public val marks: List<FigureHit> by lazy(LazyThreadSafetyMode.PUBLICATION) {
        placed.sortedBy { it.index }.flatMap { p ->
            scene.layers.filter { it.id.startsWith("panel-${p.index}/") }.let { Scene(scene.width, scene.height, it).anchors() }
                .mapNotNull { it.hit() }.map { FigureHit(p.index, it.moved(p.cell.left, p.cell.top)) }
        }
    }

    /** The index of the panel whose cell holds the scene point ([x], [y]), or null. An inset covers the panel below it. */
    public fun panelAt(x: Float, y: Float): Int? = placed.lastOrNull { it.cell.contains(x, y) }?.index

    /**
     * The view after [action] on the panel with the index [panel], kept inside [rules]. The panels that share an axis with it
     * take the same zoom on that axis. With [FigureSpec.shareSelection], a selection covers the same rows in every panel. An action
     * on a series, such as [PlotAction.ToggleSeries], counts for every panel when the figure has one legend. Pass the [ViewRules]
     * that the frame was made with.
     */
    public fun reduce(view: FigureView, panel: Int, action: PlotAction, rules: ViewRules = ViewRules.Default): FigureView {
        if (spec.legend == FigureLegend.Shared) when (action) {
            is PlotAction.HideOnly, is PlotAction.Highlight -> return placed.fold(view) { all, p -> all.with(p.index, all[p.index].reduce(action, p.axes, rules)) }
            is PlotAction.ToggleSeries -> {
                val hides = placed.none { action.series in view[it.index].hidden }
                return placed.filter { (action.series in view[it.index].hidden) != hides }.fold(view) { all, p -> all.with(p.index, all[p.index].reduce(action, p.axes, rules)) }
            }
            else -> Unit
        }
        val on = placed.firstOrNull { it.index == panel } ?: return view
        val was = view[panel]
        val now = was.reduce(action, on.axes, rules)
        var out = view.with(panel, now)
        if (now.x != was.x) for (k in on.sharesX) out = out.with(k, out[k].let { it.zoomedTo(now.x, it.y) })
        if (now.y != was.y) for (k in on.sharesY) out = out.with(k, out[k].let { it.zoomedTo(it.x, now.y) })
        if (spec.shareSelection && now.selection != was.selection) {
            val same = PlotAction.Select(on.full.rowIds(now.selection).mapTo(LinkedHashSet()) { MarkKey(MarkKey.ANY_SERIES, it) })
            for (p in placed) out = out.with(p.index, out[p.index].reduce(same, p.axes, rules))
        }
        return out
    }

    /** The marks of the panel with the index [panel] whose middle lies in [area], for a brush. */
    public fun marksIn(panel: Int, area: SceneRect): Set<MarkKey> {
        val on = placed.firstOrNull { it.index == panel } ?: return emptySet()
        return on.tester.within(area.moved(-on.cell.left, -on.cell.top))
    }

    /** The marks of the panel with the index [panel] whose middle lies inside of [outline], for a lasso. See [PlotFrame.marksInside]. */
    public fun marksInside(panel: Int, outline: FloatArray): Set<MarkKey> {
        val on = placed.firstOrNull { it.index == panel } ?: return emptySet()
        return on.tester.inside(FloatArray(outline.size) { outline[it] - if (it % 2 == 0) on.cell.left else on.cell.top })
    }

    /** Starts a drag with [tool] in the panel with the index [panel]. See [PlotFrame.drawingDrag]. */
    public fun drawingDrag(panel: Int, tool: DrawingTool, x: Float, y: Float, reach: Float = 8f): DrawingDrag? {
        val on = placed.firstOrNull { it.index == panel } ?: return null
        val space = on.space ?: return null
        if (!space.panel.contains(x - on.cell.left, y - on.cell.top)) return null
        return DrawingDrag(space, tool, view[panel].drawings, x - on.cell.left, y - on.cell.top, reach, on.cell.left, on.cell.top)
    }

    /** The places of the points of all drawings in figure units, as x, y pairs. See [PlotFrame.drawingHandles]. */
    public fun drawingHandles(): FloatArray = placed.fold(FloatArray(0)) { all, p ->
        val own = p.space?.handles(view[p.index].drawings) ?: return@fold all
        all + FloatArray(own.size) { own[it] + if (it % 2 == 0) p.cell.left else p.cell.top }
    }

    /**
     * The mark nearest to the scene point ([x], [y]), within [radius] scene units. Only the panel under the point
     * counts, and an inset covers the panel below it. When [previous] is a mark of the same panel, it stays the
     * result unless another mark is [hysteresis] units closer.
     */
    public fun nearest(x: Float, y: Float, radius: Float = 24f, previous: FigureHit? = null, hysteresis: Float = 2f): FigureHit? {
        val panel = placed.lastOrNull { it.cell.contains(x, y) } ?: return null
        val dx = panel.cell.left
        val dy = panel.cell.top
        val before = previous?.takeIf { it.panel == panel.index }?.mark?.moved(-dx, -dy)
        return panel.tester.nearest(x - dx, y - dy, radius, before, hysteresis)?.let { FigureHit(panel.index, it.moved(dx, dy)) }
    }
}

/**
 * A mark of a figure under or near the pointer.
 *
 * @property panel the index of the panel in [FigureSpec.panels].
 * @property mark the mark, with its position in figure units.
 */
public class FigureHit internal constructor(public val panel: Int, public val mark: PlotHit) {
    override fun toString(): String = "FigureHit(panel $panel, $mark)"
}

private fun SceneRect.moved(dx: Float, dy: Float) = SceneRect(left + dx, top + dy, right + dx, bottom + dy)

/** One drawn panel: its index in the spec, its cell in the figure, its marks, and the other panels that share an axis with it. */
internal class PlacedPanel(
    val index: Int, val cell: SceneRect, marks: List<MarkFrame>, viewed: BuiltPlot, lay: LayoutResult, val full: BuiltPlot, val sharesX: List<Int>, val sharesY: List<Int>,
    val legend: List<LegendItem>,
) {
    val axes by lazy(LazyThreadSafetyMode.PUBLICATION) { PlotAxes(full) }
    val space: DrawingSpace? = DrawingSpace.of(viewed, lay)
    val tester by lazy(LazyThreadSafetyMode.PUBLICATION) { HitTester(marks) }
}

/**
 * Turns a [FigureSpec] into one scene. It builds every panel, shares the scales that the figure asks for, lines
 * up the plot areas of each row and each column, and draws the legend. A new size or a new
 * [FigureView] does not read the data again.
 *
 * A pipeline is not thread-safe.
 */
@ExperimentalKitePlotApi
public class FigurePipeline(shaper: TextShaper = TextShaper.Monospace) {
    private val text = CachingTextShaper(io.github.yuroyami.kiteplot.text.math.MathAwareShaper(shaper))
    private val layoutEngine = LayoutEngine(text)
    private var prepared: Prepared? = null

    /** How much the margins of all panels hold still while the view moves, from 0 to 1. See [PlotPipeline.marginHold]. */
    public var marginHold: Float = 0f
    private val margins = HeldMargins()
    private var lastMargins: Pair<List<Any>, FloatArray>? = null

    /** How many times the figure was built from its data. A test reads it to check the caching. */
    internal var buildRuns: Int = 0
        private set

    /** The scene of [figure] at [width] by [height] scene units. A figure without a theme takes [theme], or the default theme that [dark] picks. [locale] writes the labels of a panel that has none. */
    @ExperimentalKitePlotApi
    public fun scene(figure: FigureSpec, width: Float, height: Float, dark: Boolean = false, pixelScale: Float = 1f, theme: Theme? = null): Scene =
        frame(figure, width, height, dark, pixelScale, theme).scene

    /** The frame of [figure] at [width] by [height] scene units. A figure without a theme takes [theme], or the default theme that [dark] picks. [locale] writes the labels of a panel that has none. */
    public fun frame(
        figure: FigureSpec, width: Float, height: Float, dark: Boolean = false, pixelScale: Float = 1f, theme: Theme? = null,
        view: FigureView = FigureView.Initial, rules: ViewRules = ViewRules.Default, locale: PlotLocale = PlotLocale.English,
    ): FigureFrame {
        require(width > 0f && height > 0f) { "a figure needs a positive size, got $width by $height" }
        val from = figure.theme ?: theme ?: Theme.default(dark)
        return draw(kept(figure, from, locale) ?: Steps.now { build(it, figure, from, locale) }, width, height, pixelScale, view, rules)
    }

    /** Reads the data of [figure], so the next [frame] of it only has to draw. It calls [pause] after each small step. See [PlotPipeline.prepare]. */
    public suspend fun prepare(figure: FigureSpec, dark: Boolean = false, theme: Theme? = null, locale: PlotLocale = PlotLocale.English, pause: suspend () -> Unit) {
        val from = figure.theme ?: theme ?: Theme.default(dark)
        if (kept(figure, from, locale) == null) build(Steps(pause), figure, from, locale)
    }

    /** What a figure needs from its data, the same for every size and every view. The lists follow the grid panels. */
    private class Prepared(
        val figure: FigureSpec, val theme: Theme, val locale: PlotLocale, val grid: List<FigurePanel>, val gridIndex: List<Int>, val builts: List<BuiltPlot>,
        val insets: Map<Int, BuiltPlot>, val withLegend: List<BuiltPlot>, val models: List<LegendModel>, val sharesX: List<List<Int>>, val sharesY: List<List<Int>>,
    )

    private fun kept(figure: FigureSpec, theme: Theme, locale: PlotLocale): Prepared? = prepared?.takeIf { it.figure === figure && it.theme == theme && it.locale == locale }

    private suspend fun build(steps: Steps, figure: FigureSpec, theme: Theme, locale: PlotLocale): Prepared {
        val grid = figure.panels.filter { !it.isInset }
        val gridIndex = figure.panels.indices.filter { !figure.panels[it].isInset }
        val joined = shared(steps, figure, grid, theme, locale)
        val hasOneLegend = figure.legend == FigureLegend.Shared
        val withLegend = (if (hasOneLegend) joined.specs else emptyList()).filter { it.legend != LegendPosition.None }.map { spec ->
            spec.copy(legend = LegendPosition.Right).let { Builder.buildIn(steps, it, it.theme ?: theme, null, locale) }
        }
        val insets = figure.panels.withIndex().filter { it.value.isInset }
            .associate { (k, p) -> k to Builder.buildIn(steps, p.spec.copy(legend = LegendPosition.None), p.spec.theme ?: theme, null, locale) }
        fun others(groups: List<List<Int>?>) = groups.mapIndexed { i, group -> group.orEmpty().filter { it != i }.map { gridIndex[it] } }
        val made = Prepared(
            figure, theme, locale, grid, gridIndex, joined.specs.map { spec -> (if (hasOneLegend) spec.copy(legend = LegendPosition.None) else spec).let { Builder.buildIn(steps, it, it.theme ?: theme, null, locale) } },
            insets, withLegend, withLegend.map { layoutEngine.legendOf(it) }, others(joined.xGroups), others(joined.yGroups),
        )
        for (built in made.builts) for (layer in built.layers) layer.prepare(steps)
        // The rows of a stream change while its spec stays the same.
        buildRuns++
        prepared = made.takeIf { figure.panels.none { p -> p.spec.layers.any { it.stream != null } } }
        return made
    }

    private fun draw(plan: Prepared, width: Float, height: Float, pixelScale: Float, view: FigureView, rules: ViewRules): FigureFrame {
        val figure = plan.figure
        val theme = plan.theme
        val grid = plan.grid
        val s = theme.spacing
        fun seen(built: BuiltPlot, own: PlotView, sharesY: Boolean): BuiltPlot = when {
            own == PlotView.Initial -> built
            // A y axis that fits the data of one panel would not be the same axis as in the other panels.
            sharesY -> ViewStage.apply(built, own, ViewRules(rules.axes, rules.minSpan, rules.bounded, fitY = false))
            else -> ViewStage.apply(built, own, rules)
        }

        // One legend stands for the whole figure: the entries of every panel, each label once. Shared color levels
        // and series names make a label the same color in every panel.
        var top = 0f
        val title = ArrayList<SceneItem>()
        figure.title?.let { top = layoutEngine.title(it.markup, theme, width, title, plan.locale.isRightToLeft) + s / 2 }
        val models = plan.models
        val entries = models.flatMap { it.entries }.distinctBy { it.label to it.size }
        val colorbar = models.firstNotNullOfOrNull { it.colorbar }
        val sourceIndex = models.indexOfFirst { !it.isEmpty }
        var legendLayer: Layer? = null
        var left = 0f
        var right = width
        val mirrored = plan.locale.isRightToLeft
        val hidden = figure.panels.indices.flatMapTo(HashSet()) { view[it].hidden }
        for (e in entries) e.hidden = e.size == null && e.series in hidden
        if (sourceIndex >= 0) {
            val legend = PlacedLegend.of(LegendModel(entries, colorbar), layoutEngine, theme.typography.legend, vertical = true, width / 3, height - top - 2 * s)
            if (mirrored) left = legend.width + 2 * s else right = width - legend.width - 2 * s
            val items = ArrayList<SceneItem>()
            val anchors = ArrayList<SceneItem>()
            legend.draw(plan.withLegend[sourceIndex], Cartesian(), SceneRect(left, 0f, right, height), if (mirrored) s else right + s, top + s, items, anchors)
            legendLayer = Layer("legend", items + anchors)
        }

        // The cell edges of the grid area.
        val area = SceneRect(left, top, right, height)
        val xs = edges(area.left, area.right, figure.widths, figure.gap)
        val ys = edges(area.top, area.bottom, figure.heights, figure.gap)
        fun cell(p: FigurePanel): SceneRect = SceneRect(xs[p.column * 2], ys[p.row * 2], xs[(p.column + p.columnSpan - 1) * 2 + 1], ys[(p.row + p.rowSpan - 1) * 2 + 1])

        // First pass: each panel alone. Second pass: the widest margins of each row and column, so plot areas line up.
        val builts = grid.indices.map { i -> seen(plan.builts[i], view[plan.gridIndex[i]], plan.sharesY[i].isNotEmpty()) }
        val first = grid.indices.map { i -> val c = cell(grid[i]); layoutEngine.layout(builts[i], c.width, c.height, keepsTitles = true) }
        val leftOf = FloatArray(figure.columns); val rightOf = FloatArray(figure.columns)
        val topOf = FloatArray(figure.rows); val bottomOf = FloatArray(figure.rows)
        for ((i, p) in grid.withIndex()) {
            val c = cell(p); val panel = first[i].panel
            leftOf[p.column] = max(leftOf[p.column], panel.left)
            rightOf[p.column + p.columnSpan - 1] = max(rightOf[p.column + p.columnSpan - 1], c.width - panel.right)
            topOf[p.row] = max(topOf[p.row], panel.top)
            bottomOf[p.row + p.rowSpan - 1] = max(bottomOf[p.row + p.rowSpan - 1], c.height - panel.bottom)
        }
        val key = listOf<Any>(plan, width, height)
        val needed = leftOf + rightOf + topOf + bottomOf
        val held = margins.of(needed, marginHold, key, lastMargins?.takeIf { it.first == key }?.second)
        lastMargins = key to held
        held.copyInto(leftOf, 0, 0, figure.columns)
        held.copyInto(rightOf, 0, figure.columns, 2 * figure.columns)
        held.copyInto(topOf, 0, 2 * figure.columns, 2 * figure.columns + figure.rows)
        held.copyInto(bottomOf, 0, 2 * figure.columns + figure.rows, held.size)
        // Panels that share an axis take their ticks from the shortest panel of the group, so the ticks match.
        val second = grid.indices.map { i ->
            val p = grid[i]; val c = cell(p)
            layoutEngine.layout(builts[i], c.width, c.height, floatArrayOf(leftOf[p.column], topOf[p.row], rightOf[p.column + p.columnSpan - 1], bottomOf[p.row + p.rowSpan - 1]), keepsTitles = true)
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
        val areas = arrayOfNulls<SceneRect>(figure.panels.size)
        val plots = arrayOfNulls<BuiltPlot>(figure.panels.size)
        val placed = ArrayList<PlacedPanel>()
        fun add(index: Int, full: BuiltPlot, built: BuiltPlot, lay: LayoutResult, c: SceneRect, sharesX: List<Int> = emptyList(), sharesY: List<Int> = emptyList()) {
            val marks = MarkFrame.all(built, lay)
            areas[index] = SceneRect(c.left + lay.panel.left, c.top + lay.panel.top, c.left + lay.panel.right, c.top + lay.panel.bottom)
            plots[index] = built
            placed += PlacedPanel(index, c, marks, built, lay, full, sharesX, sharesY, items(lay.legend.model.entries))
            layers += moved(write(built, lay, pixelScale, marks, view[index].drawings), index, c)
        }
        for ((i, p) in grid.withIndex()) {
            val c = cell(p)
            val insets = floatArrayOf(leftOf[p.column], topOf[p.row], rightOf[p.column + p.columnSpan - 1], bottomOf[p.row + p.rowSpan - 1])
            val lay = layoutEngine.layout(builts[i], c.width, c.height, insets, spans[i], keepsTitles = true)
            add(plan.gridIndex[i], plan.builts[i], builts[i], lay, c, plan.sharesX[i], plan.sharesY[i])
        }
        for ((k, p) in figure.panels.withIndex()) {
            val box = p.insetBox ?: continue
            val c = SceneRect(area.left + box[0] * area.width, area.top + box[1] * area.height, area.left + box[2] * area.width, area.top + box[3] * area.height)
            val full = plan.insets.getValue(k)
            val built = seen(full, view[k], sharesY = false)
            add(k, full, built, layoutEngine.layout(built, c.width, c.height), c)
        }
        if (title.isNotEmpty()) layers += Layer("figure-title", title)
        legendLayer?.let { layers += it }
        val summary = buildString {
            append((figure.title ?: plan.locale.words.figure).toString()).append(", ").append(plan.locale.words.panels(figure.panels.size)).append(".")
            for ((i, b) in plots.filterNotNull().withIndex()) {
                val name = (b.spec.title ?: b.spec.subtitle ?: plan.locale.words.panel(i + 1)).toString()
                append(' ').append(name).append(": ").append(Summary.of(b))
            }
        }
        return FigureFrame(Scene(width, height, layers), areas.filterNotNull(), summary, view, placed, items(entries), figure)
    }

    private fun items(entries: List<LegendEntry>): List<LegendItem> = entries.filter { it.size == null }.map { LegendItem(it.series, Label(it.text), it.color, it.hidden) }

    // Each panel has a writer of its own, so the live layers of two panels never share a buffer.
    private fun write(plot: BuiltPlot, lay: LayoutResult, pixelScale: Float, marks: List<MarkFrame>, drawings: List<PlotDrawing>): Scene =
        SceneWriter(layoutEngine, M4.THRESHOLD).write(plot, lay, pixelScale, marks, drawings)

    // The layers of one panel, moved to its cell. Each id gets the panel index, so ids stay unique.
    private fun moved(scene: Scene, index: Int, cell: SceneRect): List<Layer> {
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
    private suspend fun shared(steps: Steps, figure: FigureSpec, grid: List<FigurePanel>, theme: Theme, locale: PlotLocale): Joined {
        if (grid.isEmpty()) return Joined(emptyList(), emptyList(), emptyList())
        val built = grid.map { Builder.buildIn(steps, it.spec, it.spec.theme ?: theme, null, PlotLocale.English) }
        val layers = built.flatMap { it.layers }
        fun arranged(levels: List<String>, values: List<Values>) = LevelRanks.arrange(levels.distinct(), values, null, isNatural = false)
        val colorLevels = arranged(built.flatMap { it.color.keyed?.levels.orEmpty() }, layers.mapNotNull { l -> l.colorKeys?.takeIf { it.kind == ScaleKind.Category } })
        val shapeLevels = arranged(built.flatMap { it.markers.levels }, layers.mapNotNull { it.rows.shapeKeys })
        val sizes = built.mapNotNull { it.markers.sizes }
        val markers = MarkerScales(
            colorLevels.takeIf { it.toSet() == shapeLevels.toSet() } ?: shapeLevels,
            if (sizes.isEmpty()) null else Interval(sizes.minOf { it.low }, sizes.maxOf { it.high }),
            built.mapNotNull { it.markers.sizeUnit }.distinct().singleOrNull(),
        )
        // One colorbar stands for all panels, so they train one color scale. Panels that ask for different scales keep their own.
        val byNumber = built.filter { it.color.continuous != null }
        val sharedColor = if (byNumber.size < 2 || byNumber.distinctBy { listOf(it.spec.colorRange, it.spec.colormap ?: it.theme.colormap, it.color.continuous!!.format) }.size > 1) null
            else byNumber.first().let { b ->
                val numbers = byNumber.flatMap { it.layers }.filter { it.colorKeys?.kind == ScaleKind.Continuous }
                val symbols = (b.spec.locale ?: locale).numbers
                ColorTraining.train(numbers, b.spec.colormap ?: b.theme.colormap, b.spec.colorRange, symbols, b.color.continuous!!.unit, b.color.continuous.isDuration)
            }
        // Named series take palette colors by name over the whole figure, so two panels never give two names one
        // color, and one name keeps its color in every panel. An unnamed series keeps the color it has alone.
        val seriesNames = grid.flatMap { p -> p.spec.layers.filter { it.channels[Aes.Color] == null && it.showInLegend && !it.sharesColor }.map { it.name } }.distinct()
            .takeIf { it.size > 1 }
        val xGroups = groups(grid, figure.shareX)
        val yGroups = groups(grid, figure.shareY)
        val xs = grid.indices.map { i -> union(xGroups[i]?.map { built[it].x }) }
        val ys = grid.indices.map { i -> union(yGroups[i]?.map { built[it].y }) }
        // A panel hides the labels of a shared axis only when a panel below it, or beside it, on the side of the axis, shows them.
        fun labelsBelow(p: FigurePanel) = grid.any { it.row >= p.row + p.rowSpan && p.column in it.column until it.column + it.columnSpan && it.spec.x.visible }
        fun labelsBeside(p: FigurePanel) = grid.any { (if (locale.isRightToLeft) it.column >= p.column + p.columnSpan else it.column + it.columnSpan <= p.column) && p.row in it.row until it.row + it.rowSpan && it.spec.y.visible }
        val specs = grid.mapIndexed { i, p ->
            val spec = p.spec
            val flipped = (spec.coord as? io.github.yuroyami.kiteplot.CoordSpec.Cartesian)?.flip == true
            // Each panel can hold some of the categories, so the levels of all panels are sorted again.
            fun shared(axis: AxisSpec, domain: Domain, group: List<Int>, values: (BuiltLayer) -> Values?) = axis.shared(domain.min, domain.max, domain.levels?.let { levels ->
                LevelRanks.arrange(levels, group.flatMap { built[it].layers.mapNotNull(values) }, axis.levels, axis.isNatural)
            })
            var x = xs[i]?.let { shared(spec.x, it, xGroups[i]!!) { l -> l.x } } ?: spec.x
            var y = ys[i]?.let { shared(spec.y, it, yGroups[i]!!) { l -> l.y.takeIf { !l.spec.secondaryY } } } ?: spec.y
            if (!flipped) {
                // A shared axis shows its labels once: x under the bottom row, y left of the first column.
                // Only a scale that is really shared hides them: scales of different kinds stay apart.
                if (xs[i] != null && figure.shareX in setOf(Share.Column, Share.All) && labelsBelow(p)) x = x.withLabelsHidden()
                if (ys[i] != null && figure.shareY in setOf(Share.Row, Share.All) && labelsBeside(p)) y = y.withLabelsHidden()
            }
            if (figure.legend == FigureLegend.PerPanel) spec.copy(x = x, y = y)
            else spec.copy(x = x, y = y, colorLevels = colorLevels.ifEmpty { null }, seriesNames = seriesNames, markers = markers, sharedColor = sharedColor)
        }
        return Joined(specs, xGroups.whereShared(xs), yGroups.whereShared(ys))
    }

    /** The specs of the grid panels, and for each one the panels whose x or y scale is the same as its own. */
    private class Joined(val specs: List<PlotSpec>, val xGroups: List<List<Int>?>, val yGroups: List<List<Int>?>)

    // A group whose scales are of different kinds has no domain, and shares nothing.
    private fun List<List<Int>?>.whereShared(domains: List<Domain?>): List<List<Int>?> = mapIndexed { i, group -> group.takeIf { domains[i] != null } }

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
    view: FigureView = FigureView.Initial,
): Scene = FigurePipeline(shaper).frame(this, width, height, dark, pixelScale, view = view).scene
