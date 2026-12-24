/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.three

import io.github.yuroyami.kiteplot.color.Colormap
import io.github.yuroyami.kiteplot.color.PlotColor
import io.github.yuroyami.kiteplot.format.NumberFormat
import io.github.yuroyami.kiteplot.format.NumberSymbols
import io.github.yuroyami.kiteplot.scale.ContinuousScale
import io.github.yuroyami.kiteplot.scale.Interval
import io.github.yuroyami.kiteplot.scale.ScaleTransform
import io.github.yuroyami.kiteplot.scale.Ticks
import io.github.yuroyami.kiteplot.scene.MarkerShape
import io.github.yuroyami.kiteplot.scene.PointBatch
import io.github.yuroyami.kiteplot.scene.PolylineBatch
import io.github.yuroyami.kiteplot.scene.RasterImage
import io.github.yuroyami.kiteplot.scene.RectBatch
import io.github.yuroyami.kiteplot.scene.SceneItem
import io.github.yuroyami.kiteplot.scene.SceneRect
import io.github.yuroyami.kiteplot.scene.Stroke
import io.github.yuroyami.kiteplot.scene.TextRun
import io.github.yuroyami.kiteplot.text.TextShaper
import io.github.yuroyami.kiteplot.theme.Theme

/** The colors of the marks, the legend on the right and the panel that is left for the axis box. */
internal class Layout3D(private val spec: Plot3DSpec, width: Float, height: Float, private val theme: Theme, private val shaper: TextShaper, private val symbols: NumberSymbols) {
    /** One row of the legend. */
    private class Entry(val text: String, val color: PlotColor, val layer: Layer3D)

    private class Bar(val title: String?, val colormap: Colormap, scale: ContinuousScale, format: NumberFormat?, symbols: NumberSymbols) {
        /** The place of each label from 0 to 1 with its text. */
        val labels: List<Pair<Double, String>>

        init {
            val ticks = Ticks.linear(scale.domain.low, scale.domain.high, 4).filter { scale.map(it.toDouble()) in -1e-9..1 + 1e-9 }
            labels = ticks.map { scale.map(it.toDouble()) }.zip((format?.inLocale(symbols) ?: NumberFormat.fixed(symbols = symbols)).formatAll(ticks))
        }
    }

    private val style = theme.typography.legend
    private val line = shaper.measure("Ag", style).height
    private val entries = ArrayList<Entry>()
    private val bars = ArrayList<Bar>()

    /** The color of each layer, or null for a layer that is colored by a value. */
    private val plain: List<PlotColor?>
    private val levels = LinkedHashMap<String, PlotColor>()

    /** All points that are colored by a number share one scale, so equal colors mean equal numbers. */
    private val values: ContinuousScale

    init {
        var series = 0
        plain = spec.layers.map { layer ->
            when (layer) {
                is Layer3D.Triangles -> layer.color
                is Layer3D.Volume -> null
                is Layer3D.Line -> layer.color ?: theme.palette[series++]
                is Layer3D.Points -> if (layer.values != null || layer.levels != null) null else layer.color ?: theme.palette[series++]
            }
        }
        values = ContinuousScale(ScaleTransform.Linear, spec.valueDomain)
        for ((i, layer) in spec.layers.withIndex()) {
            val color = plain[i]
            if (layer.name != null && color != null) entries += Entry(layer.name, color, layer)
            if (layer is Layer3D.Points) {
                layer.levels?.forEach { level ->
                    if (level != null && level !in levels) {
                        levels[level] = theme.palette[series++]
                        entries += Entry(level, levels.getValue(level), layer)
                    }
                }
                val map = layer.colormap ?: theme.colormap
                if (layer.values != null && bars.none { it.colormap == map }) bars += Bar(layer.name, map, values, null, symbols)
            }
            if (layer is Layer3D.Volume && layer.colorbar) {
                val range = ContinuousScale(ScaleTransform.Linear, Interval(layer.low, layer.high))
                bars += Bar(layer.name, layer.colormap ?: theme.colormap, range, null, symbols)
            }
            if (layer is Layer3D.Triangles && layer.colorbar && color == null) {
                val z = spec.axes[2]
                bars += Bar(layer.name ?: z.title, layer.colormap ?: theme.colormap, ContinuousScale(ScaleTransform.Linear, spec.domains[2]), z.format, symbols)
            }
        }
    }

    /** The color of point [row] of a point layer, or of a whole line. */
    fun colorOf(index: Int, row: Int): PlotColor {
        plain[index]?.let { return it }
        val layer = spec.layers[index] as Layer3D.Points
        val missing = layer.color ?: PlotColor.rgb(0x9E9E9E)
        val number = layer.values?.get(row)
        return when {
            number == null -> levels[layer.levels?.get(row)] ?: missing
            number.isFinite() -> (layer.colormap ?: theme.colormap).map(values.map(number))
            else -> missing
        }
    }

    private val top = theme.spacing + if (spec.title == null) 0f else shaper.measure(spec.title, theme.typography.title).height + theme.spacing
    private val legendWidth = maxOf(
        entries.maxOfOrNull { KEY + GAP + width(it.text) } ?: 0f,
        bars.maxOfOrNull { bar -> maxOf(bar.title?.let(::width) ?: 0f, BAR + GAP + (bar.labels.maxOfOrNull { width(it.second) } ?: 0f)) } ?: 0f,
    )

    // A legend that would take more than two fifths of the width is left out, so the plot stays readable.
    private val hasLegend = legendWidth > 0f && legendWidth + theme.spacing < width * 0.4f
    private val legendLeft = width - theme.spacing - legendWidth
    private val bottom = maxOf(top + 1f, height - MARGIN)

    val panel: SceneRect = SceneRect(MARGIN, top, maxOf(MARGIN + 1f, if (hasLegend) minOf(width - MARGIN, legendLeft - theme.spacing) else width - MARGIN), bottom)

    private fun width(text: String) = shaper.measure(text, style).width

    /** Adds the legend to [items]: a key for each name, then a colorbar for each scale. What finds no room is left out. */
    fun legend(items: MutableList<SceneItem>) {
        if (!hasLegend) return
        var y = top
        for (e in entries) {
            if (y + line > bottom) return
            val cy = y + line / 2
            items += when (val layer = e.layer) {
                is Layer3D.Points -> PointBatch(MarkerShape.Circle, floatArrayOf(legendLeft + KEY / 2, cy), floatArrayOf(minOf(layer.size ?: theme.pointSize, 12f)), intArrayOf(e.color.argb))
                is Layer3D.Line -> PolylineBatch(floatArrayOf(legendLeft, cy, legendLeft + KEY, cy), intArrayOf(0), Stroke(e.color, minOf(layer.width ?: theme.lineWidth, 4f)))
                is Layer3D.Triangles, is Layer3D.Volume -> RectBatch(floatArrayOf(legendLeft + 2f, cy - 6f, legendLeft + KEY - 2f, cy + 6f), intArrayOf(e.color.argb), floatArrayOf(2f))
            }
            items += text(e.text, legendLeft + KEY + GAP, cy)
            y += line + 4f
        }
        if (entries.isNotEmpty()) y += theme.spacing
        for (bar in bars) {
            val head = if (bar.title == null) line / 2 else line * 1.5f + 4f
            val length = minOf(BAR_LENGTH, bottom - y - head - line / 2)
            if (length < line * 3) return
            bar.title?.let { items += text(it, legendLeft, y + line / 2) }
            y += head
            val pixels = IntArray(STEPS) { bar.colormap.map(1.0 - (it + 0.5) / STEPS).argb }
            items += RasterImage(pixels, 1, STEPS, SceneRect(legendLeft, y, legendLeft + BAR, y + length), smooth = true)
            for ((place, label) in bar.labels) items += text(label, legendLeft + BAR + GAP, y + length * (1 - place.toFloat()))
            y += length + line / 2 + theme.spacing
        }
    }

    // [text] from [x] on, with its middle at [middle].
    private fun text(text: String, x: Float, middle: Float): TextRun {
        val m = shaper.measure(text, style)
        return TextRun(text, x, middle + (m.ascent - m.descent) / 2, style, m)
    }

    private companion object {
        /** The room for tick labels around the panel. */
        const val MARGIN = 36f
        const val KEY = 18f
        const val GAP = 6f
        const val BAR = 12f
        const val BAR_LENGTH = 160f
        const val STEPS = 64
    }
}
