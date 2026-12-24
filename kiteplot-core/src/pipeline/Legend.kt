/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.pipeline

import io.github.yuroyami.kiteplot.Label
import io.github.yuroyami.kiteplot.PanelDrawScope
import io.github.yuroyami.kiteplot.color.PlotColor
import io.github.yuroyami.kiteplot.coord.Coordinates
import io.github.yuroyami.kiteplot.format.Decimal
import io.github.yuroyami.kiteplot.format.TickLabels
import io.github.yuroyami.kiteplot.mark.LegendKey
import io.github.yuroyami.kiteplot.mark.faded
import io.github.yuroyami.kiteplot.scale.DurationTransform
import io.github.yuroyami.kiteplot.scale.Ticks
import io.github.yuroyami.kiteplot.scene.Group
import io.github.yuroyami.kiteplot.scene.MarkerShape
import io.github.yuroyami.kiteplot.scene.PointBatch
import io.github.yuroyami.kiteplot.scene.PolylineBatch
import io.github.yuroyami.kiteplot.scene.RasterImage
import io.github.yuroyami.kiteplot.scene.RectBatch
import io.github.yuroyami.kiteplot.scene.SceneItem
import io.github.yuroyami.kiteplot.scene.SceneRect
import io.github.yuroyami.kiteplot.scene.SemanticAnchor
import io.github.yuroyami.kiteplot.scene.Stroke
import io.github.yuroyami.kiteplot.scene.TextAnchor
import io.github.yuroyami.kiteplot.scene.TextStyle
import io.github.yuroyami.kiteplot.scene.TriangleMesh
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/** One entry of a legend. */
internal class LegendEntry(
    val series: String, val color: PlotColor, val key: LegendKey, val shape: MarkerShape, val dash: FloatArray?, val lineWidth: Float,
    /** For a custom mark: the code that draws its legend key. */
    val custom: io.github.yuroyami.kiteplot.CustomMark<*>? = null,
    /** A note after the label, such as "density". */
    val note: String? = null,
    /** What the entry shows, with math marks. */
    val label: String = series,
    /** For an entry of the size legend: the size of its dot. Such an entry is no series, so it cannot be hidden. */
    val size: Float? = null,
) {
    /** A hidden series keeps its legend entry, dimmed, so it can be shown again. */
    var hidden: Boolean = false

    /** The text the legend shows. */
    val text: String get() = if (note == null) label else "$label ($note)"
}

internal class LegendModel(val entries: List<LegendEntry>, val colorbar: ColorScales.Continuous?) {
    val isEmpty: Boolean get() = entries.isEmpty() && colorbar == null
}

/** A legend with each of its rows in place, from its top left corner. */
internal class PlacedLegend(
    val model: LegendModel, val isVertical: Boolean, val width: Float, val height: Float, private val rows: List<Row>,
    private val text: LayoutEngine, private val style: TextStyle,
    /** The room for the keys and the height of a row. Large dots need more of both. */
    private val keyWidth: Float, private val lineHeight: Float,
    /** For a legend with a color bar and entries: the two parts, each with its left and top edge. */
    private val parts: List<Triple<PlacedLegend, Float, Float>> = emptyList(),
) {
    /** One row: an entry with the text it shows, or a note in place of the entries that have no room. */
    class Row(val entry: LegendEntry?, val text: String, val x: Float, val y: Float)

    /** Draws the legend with its corner at ([left], [top]), and gives each entry an anchor, so a host can toggle it. */
    fun draw(plot: BuiltPlot, coords: Coordinates, panel: SceneRect, left: Float, top: Float, out: MutableList<SceneItem>, anchors: MutableList<SceneItem>) {
        // From right to left, a row starts at the right with its key.
        val mirrored = plot.locale.isRightToLeft
        if (parts.isNotEmpty()) {
            for ((part, x, y) in parts) part.draw(plot, coords, panel, left + if (mirrored) width - x - part.width else x, top + y, out, anchors)
            return
        }
        model.colorbar?.let { return colorbar(it, left, top, mirrored, out) }
        fun word(row: Row, x: Float, y: Float, style: TextStyle) =
            text.place(row.text, x, y, style, if (mirrored) TextAnchor.MiddleEnd else TextAnchor.MiddleStart)
        for (row in rows) {
            val x = if (mirrored) left + width - row.x else left + row.x
            val y = top + row.y
            val e = row.entry
            if (e == null) {
                out += word(row, x, y + lineHeight / 2, style)
                continue
            }
            val share = if (e.hidden) 0.3f else 1f
            out += key(plot, coords, panel, e, if (mirrored) x - keyWidth else x, y + lineHeight / 2, e.color.faded(share))
            val lead = keyWidth + KEY_GAP
            val size = lead + text.w(row.text, style)
            if (e.size == null) anchors += SemanticAnchor(SceneRect(if (mirrored) x - size else x, y, if (mirrored) x else x + size, y + lineHeight), "legend", Label(e.text).toString() + if (e.hidden) ", hidden" else "", series = e.series)
            out += word(row, if (mirrored) x - lead else x + lead, y + lineHeight / 2, style.faded(share))
        }
    }

    private fun colorbar(bar: ColorScales.Continuous, left: Float, top: Float, mirrored: Boolean, out: MutableList<SceneItem>) {
        // The tips take their room from the ends of the bar.
        val before = if (bar.hasUnder) TIP else 0f
        val after = if (bar.hasOver) TIP else 0f
        val length = (if (isVertical) height else width) - before - after
        val labels = colorbarLabels(bar, length, isVertical)
        // Flat steps must not blur into each other.
        val steps = bar.edges?.let { it.size - 1 } ?: BAR_STEPS
        val isSmooth = bar.edges == null
        // Labels sit where the norm puts them, so they match the colors of a log or histogram norm.
        fun share(value: Double) = bar.scale.norm.normalize(value).toFloat()
        if (isVertical) {
            val x = if (mirrored) left + width - BAR else left
            val pixels = IntArray(steps) { bar.scale.colormap.map(1.0 - (it + 0.5) / steps).argb }
            val bottom = top + height - before
            out += RasterImage(pixels, 1, steps, SceneRect(x, top + after, x + BAR, bottom), smooth = isSmooth)
            if (bar.hasUnder) out += tip(bar.scale.colormap.under, x, bottom, x + BAR, bottom, x + BAR / 2, bottom + TIP)
            if (bar.hasOver) out += tip(bar.scale.colormap.over, x, top + TIP, x + BAR, top + TIP, x + BAR / 2, top)
            for ((v, label) in labels) {
                out += text.place(label, if (mirrored) x - BAR_GAP else x + BAR + BAR_GAP, bottom - share(v) * length, style, if (mirrored) TextAnchor.MiddleEnd else TextAnchor.MiddleStart)
            }
            return
        }
        val pixels = IntArray(steps) { bar.scale.colormap.map((it + 0.5) / steps).argb }
        val start = left + before
        val end = start + length
        out += RasterImage(pixels, steps, 1, SceneRect(start, top, end, top + BAR), smooth = isSmooth)
        if (bar.hasUnder) out += tip(bar.scale.colormap.under, start, top, start, top + BAR, left, top + BAR / 2)
        if (bar.hasOver) out += tip(bar.scale.colormap.over, end, top, end, top + BAR, end + TIP, top + BAR / 2)
        for ((v, label) in labels) {
            // A label near an end of the bar moves in, so it stays over the bar.
            val half = min(text.w(label, style), width) / 2
            out += text.place(label, (start + share(v) * length).coerceIn(left + half, left + width - half), top + BAR + 4f, style, TextAnchor.TopCenter)
        }
    }

    private fun tip(color: PlotColor, x1: Float, y1: Float, x2: Float, y2: Float, x3: Float, y3: Float) =
        TriangleMesh(floatArrayOf(x1, y1, x2, y2, x3, y3), IntArray(3) { color.argb })

    // A legend key draws the mark itself, so it always matches: a dashed line stays dashed.
    private fun key(plot: BuiltPlot, coords: Coordinates, panel: SceneRect, e: LegendEntry, x: Float, cy: Float, color: PlotColor): SceneItem {
        val draw = e.custom?.legendKey
        if (draw != null) {
            val items = ArrayList<SceneItem>()
            val scope = PanelDrawScope(plot, coords, panel, plot.theme, text.shaper, items)
            scope.color = color
            scope.draw(SceneRect(x, cy - 6f, x + keyWidth, cy + 6f))
            return Group(items)
        }
        return when (e.key) {
            LegendKey.Line -> PolylineBatch(floatArrayOf(x, cy, x + keyWidth, cy), intArrayOf(0), Stroke(color, e.lineWidth.coerceAtMost(4f), dash = e.dash))
            LegendKey.Dot -> PointBatch(e.shape, floatArrayOf(x + keyWidth / 2, cy), floatArrayOf(e.size ?: min(plot.theme.pointSize, 12f)), intArrayOf(color.argb))
            LegendKey.Block -> RectBatch(floatArrayOf(x + 2f, cy - 6f, x + keyWidth - 2f, cy + 6f), intArrayOf(color.argb), floatArrayOf(2f))
        }
    }

    companion object {
        private const val KEY_WIDTH = 18f
        private const val KEY_GAP = 6f
        private const val ENTRY_GAP = 12f
        private const val BAR = 12f
        private const val BAR_GAP = 6f
        private const val TIP = 9f
        private const val BAR_LENGTH = 160f
        private const val SHORTEST_BAR = 40f
        private const val BAR_STEPS = 64

        /**
         * Places the rows of [model] in at most [maxWidth] by [maxHeight]. A vertical legend stacks its entries and
         * starts a new column when one is full. A flat legend fills lines from left to right. The entries that find
         * no room become one row that counts them.
         */
        fun of(model: LegendModel, text: LayoutEngine, style: TextStyle, vertical: Boolean, maxWidth: Float, maxHeight: Float): PlacedLegend {
            if (model.colorbar != null && model.entries.isNotEmpty()) return both(model, text, style, vertical, maxWidth, maxHeight)
            val largest = model.entries.maxOfOrNull { it.size ?: 0f } ?: 0f
            val keyWidth = max(KEY_WIDTH, largest)
            val line = max(text.legendLine(style), if (largest > 0f) largest + 2f else 0f)
            fun placed(width: Float, height: Float, rows: List<Row> = emptyList()) = PlacedLegend(model, vertical, width, height, rows, text, style, keyWidth, line)
            if (model.colorbar != null) {
                val length = min(BAR_LENGTH, max(SHORTEST_BAR, maxHeight))
                val widest = colorbarLabels(model.colorbar, length, vertical).maxOfOrNull { text.w(it.second, style) } ?: 0f
                // At the top or bottom, the colorbar lies flat with its labels under it.
                return if (vertical) placed(BAR + BAR_GAP + widest, length) else placed(min(maxWidth, 240f), BAR + 4f + text.h("0", style))
            }
            if (model.entries.isEmpty()) return placed(0f, 0f)
            val lines = max(1, floor(maxHeight / line + 0.01f).toInt())
            val lead = keyWidth + KEY_GAP
            val texts = model.entries.map { text.fit(it.text, style, max(line, maxWidth - lead)) }
            val sizes = texts.map { lead + text.w(it, style) }
            // Places the first [count] entries, and a note about the others when there are any. Null when they do not fit.
            fun flow(count: Int): PlacedLegend? {
                val rest = model.entries.size - count
                val note = "+$rest"
                val rows = ArrayList<Row>()
                var x = 0f
                var at = 0
                var column = 0f
                var widest = 0f
                for (k in 0 until count + (if (rest > 0) 1 else 0)) {
                    val size = if (k < count) sizes[k] else text.w(note, style)
                    if (vertical) {
                        if (at == lines) { x += column + ENTRY_GAP; at = 0; column = 0f }
                        column = max(column, size)
                        widest = max(widest, x + column)
                        if (widest > maxWidth + 0.5f && x > 0f) return null
                    } else {
                        if (x > 0f && x + size + ENTRY_GAP > maxWidth) { x = 0f; at++ }
                        if (at >= lines) return null
                        widest = max(widest, x + size + ENTRY_GAP)
                    }
                    rows += Row(model.entries.getOrNull(k).takeIf { k < count }, if (k < count) texts[k] else note, x, at * line)
                    if (vertical) at++ else x += size + ENTRY_GAP
                }
                return placed(min(widest, maxWidth), (rows.maxOf { it.y } + line), rows)
            }
            for (count in model.entries.size downTo 1) flow(count)?.let { return it }
            return flow(0) ?: placed(0f, 0f)
        }

        // The color bar comes first, with the entries under it, or next to it in a flat legend that is wide enough.
        private fun both(model: LegendModel, text: LayoutEngine, style: TextStyle, vertical: Boolean, maxWidth: Float, maxHeight: Float): PlacedLegend {
            val onlyBar = LegendModel(emptyList(), model.colorbar)
            val onlyEntries = LegendModel(model.entries, null)
            fun joined(bar: PlacedLegend, entries: PlacedLegend, x: Float, y: Float) = PlacedLegend(
                model, vertical, max(bar.width, x + entries.width), max(bar.height, y + entries.height), emptyList(), text, style, 0f, 0f,
                listOf(Triple(bar, 0f, 0f), Triple(entries, x, y)),
            )
            if (vertical) {
                val entries = of(onlyEntries, text, style, true, maxWidth, maxHeight - SHORTEST_BAR - ENTRY_GAP)
                val bar = of(onlyBar, text, style, true, maxWidth, maxHeight - entries.height - ENTRY_GAP)
                return joined(bar, entries, 0f, bar.height + ENTRY_GAP)
            }
            val bar = of(onlyBar, text, style, false, maxWidth, maxHeight)
            val beside = maxWidth - bar.width - 2 * ENTRY_GAP
            val entries = of(onlyEntries, text, style, false, beside, maxHeight)
            if (beside >= bar.width / 2 && entries.rows.none { it.entry == null }) return joined(bar, entries, bar.width + 2 * ENTRY_GAP, 0f)
            return joined(bar, of(onlyEntries, text, style, false, maxWidth, maxHeight - bar.height - ENTRY_GAP), 0f, bar.height + ENTRY_GAP)
        }
    }
}

/** The round values along a colorbar of [length], with their labels. A bar in steps has a label at each edge that finds room. */
internal fun colorbarLabels(bar: ColorScales.Continuous, length: Float, isVertical: Boolean): List<Pair<Double, String>> {
    bar.edges?.let { edges ->
        val every = ceil(edges.size * (if (isVertical) 16f else 36f) / length).toInt().coerceAtLeast(1)
        val shown = edges.filterIndexed { i, _ -> i % every == 0 }
        // Edges such as quantiles have many digits. As many stay as it takes to tell the edges apart.
        val exact = shown.map { Decimal.significant(it, 12) }
        val values = if (exact.all { it.digits.length <= 5 }) exact
            else (3..12).map { n -> shown.map { Decimal.significant(it, n) } }.first { it.distinct().size == shown.size || it.any { d -> d.digits.length >= 12 } }
        return shown.zip(bar.format?.formatAll(values) ?: TickLabels.of(values, bar.symbols))
    }
    val d = bar.domain
    val norm = bar.scale.norm
    val count = (length / 36f).toInt().coerceIn(2, 5)
    // The value at a share of the bar, found by bisection, so it fits any norm.
    fun valueAt(share: Double): Double {
        var lo = d.low
        var hi = d.high
        repeat(60) {
            val m = (lo + hi) / 2
            if (norm.normalize(m) < share) lo = m else hi = m
        }
        // The search ends next to zero, not on it.
        return hi.let { if (abs(it) < (d.high - d.low) * 1e-12) 0.0 else it }
    }
    val ticks = if (bar.countsTime) DurationTransform.ticks(d.low, d.high, count).filter { it.toDouble() in d.low..d.high } else Ticks.alongBar(d.low, d.high, count, bar.whole, ::valueAt) { norm.normalize(it) }
    return ticks.map { it.toDouble() }.zip(bar.format?.formatAll(ticks) ?: TickLabels.of(ticks, bar.symbols))
}
