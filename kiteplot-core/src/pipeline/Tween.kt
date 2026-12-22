/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.pipeline

import io.github.yuroyami.kiteplot.MarkKind
import io.github.yuroyami.kiteplot.ScaleKind
import io.github.yuroyami.kiteplot.color.PlotColor
import io.github.yuroyami.kiteplot.scale.BandScale
import io.github.yuroyami.kiteplot.scale.ContinuousScale
import io.github.yuroyami.kiteplot.scale.Interval
import io.github.yuroyami.kiteplot.scale.TimeScale
import kotlin.math.roundToLong

/**
 * A plot between two built plots, at progress t from 0 to 1. Scales and values both move in data space, so a
 * mark on a tick stays on that tick while the axis moves.
 *
 * Rows match by key: the x value and the color level. A row only in the new plot fades in, and a row only in the
 * old plot fades out. A line morphs when both plots have the same keys, and cross-fades when they do not.
 */
internal object Tween {
    fun between(a: BuiltPlot, b: BuiltPlot, t: Double): BuiltPlot {
        if (t <= 0.0) return a
        if (t >= 1.0) return b
        val layers = ArrayList<BuiltLayer>()
        val old = a.layers.associateBy { it.spec.name }
        val newNames = b.layers.map { it.spec.name }.toSet()
        for (nb in b.layers) {
            // Grids do not morph: the new one shows at once.
            if (nb.spec.mark == MarkKind.Raster || nb.spec.mark == MarkKind.Tile || nb.spec.mark == MarkKind.Stream ||
                nb.spec.mark == MarkKind.Box || nb.spec.mark == MarkKind.Violin ||
                nb.spec.mark == MarkKind.Range || nb.spec.mark == MarkKind.Hex ||
                nb.spec.mark == MarkKind.Mesh || nb.spec.mark == MarkKind.Polygon || nb.spec.mark == MarkKind.Candle ||
                    nb.spec.mark == MarkKind.Segment || nb.spec.mark == MarkKind.Trail
            ) { layers += nb; continue }
            val la = old[nb.spec.name]
            when {
                la == null -> layers += faded(nb, t, layers.size)
                canMorph(la, nb) -> layers += morph(la, nb, t, layers.size)
                else -> {
                    layers += faded(la, 1 - t, layers.size)
                    layers += faded(nb, t, layers.size)
                }
            }
        }
        for (la in a.layers) if (la.spec.name !in newNames) layers += faded(la, 1 - t, layers.size)
        val y2 = if (a.y2 != null && b.y2 != null) scale(a.y2, b.y2, t) else b.y2
        return BuiltPlot(b.spec, b.theme, layers, scale(a.x, b.x, t), scale(a.y, b.y, t), b.color, b.diagnostics, b.hidden, b.selection, y2)
    }

    private fun canMorph(a: BuiltLayer, b: BuiltLayer): Boolean {
        if (a.x?.kind != b.x?.kind || a.y?.kind != b.y?.kind || a.xStart != null || b.xStart != null ||
            a.extentX != null || b.extentX != null
        ) return false
        // A custom mark draws from its own data rows, and a mixed layer has none.
        if (b.spec.mark == MarkKind.Custom) return false
        if (b.spec.mark != MarkKind.Line && b.spec.mark != MarkKind.Area) return true
        return keys(a, byId(a, b)).toSet() == keys(b, byId(a, b)).toSet()
    }

    private fun byId(a: BuiltLayer, b: BuiltLayer): Boolean = a.ids != null && b.ids != null

    // Row keys: the id from `key { }` when both layers have one, else the x value and the color level. A repeated
    // key gets a count so it stays unique.
    private fun keys(layer: BuiltLayer, byId: Boolean): List<String> {
        val seen = HashMap<String, Int>()
        return List(layer.n) { i ->
            val x = layer.x?.let { r ->
                when (r.kind) {
                    ScaleKind.Continuous -> r.numbers!![i].toString()
                    ScaleKind.Time -> r.epochMillis!![i].toString()
                    ScaleKind.Category -> r.categories!![i].toString()
                }
            } ?: i.toString()
            val base = if (byId) layer.ids!![i] else "$x|${layer.colorKeys?.categories?.get(i) ?: ""}|${layer.groups.getOrElse(i) { 0 }}"
            val k = seen.getOrElse(base) { 0 }
            seen[base] = k + 1
            if (k == 0) base else "$base#$k"
        }
    }

    private fun scale(a: PositionScale, b: PositionScale, t: Double): PositionScale = when {
        a is PositionScale.Continuous && b is PositionScale.Continuous && a.scale.transform == b.scale.transform -> {
            val tr = b.scale.transform
            fun mix(x: Double, y: Double) = tr.inverse(lerp(tr.forward(x), tr.forward(y), t))
            val d = Interval(mix(a.scale.domain.start, b.scale.domain.start), mix(a.scale.domain.end, b.scale.domain.end))
            runCatching { PositionScale.Continuous(ContinuousScale(tr, d), b.reversed) }.getOrDefault(b)
        }
        a is PositionScale.Time && b is PositionScale.Time -> {
            val start = lerp(a.scale.start.toDouble(), b.scale.start.toDouble(), t).roundToLong()
            val end = lerp(a.scale.end.toDouble(), b.scale.end.toDouble(), t).roundToLong()
            if (end > start) PositionScale.Time(TimeScale(start, end, b.scale.unit, b.scale.zone), b.reversed) else b
        }
        a is PositionScale.Category && b is PositionScale.Category && a.band.levels != b.band.levels -> {
            // Levels that leave stay on the band until the end, after the new levels.
            val levels = b.band.levels + a.band.levels.filter { it !in b.band.levels }
            PositionScale.Category(BandScale(levels, b.band.paddingInner, b.band.paddingOuter), b.reversed, b.window)
        }
        else -> b
    }

    private fun morph(a: BuiltLayer, b: BuiltLayer, t: Double, index: Int): BuiltLayer {
        val ka = keys(a, byId(a, b))
        val kb = keys(b, byId(a, b))
        val inA = ka.withIndex().associate { it.value to it.index }
        val inB = kb.toSet()
        // The new rows in their order, then the rows that leave.
        val rows = kb.indices.map { j -> inA[kb[j]] to j } + ka.indices.filter { ka[it] !in inB }.map { it to null }
        val out = BuiltLayer(b.spec, index)
        out.n = rows.size
        out.x = resolved(a.x, b.x, rows, t)
        out.y = resolved(a.y, b.y, rows, t)
        if (a.yMin != null || b.yMin != null) {
            out.yMin = DoubleArray(rows.size) { k ->
                val (i, j) = rows[k]
                val from = i?.let { a.yMin?.get(it) ?: 0.0 }
                val to = j?.let { b.yMin?.get(it) ?: 0.0 }
                if (from != null && to != null) lerp(from, to, t) else from ?: to!!
            }
        }
        out.colors = IntArray(rows.size) { k ->
            val (i, j) = rows[k]
            when {
                i != null && j != null -> mixColor(PlotColor(a.colors[i]), PlotColor(b.colors[j]), t).argb
                j != null -> fade(PlotColor(b.colors[j]), t).argb
                else -> fade(PlotColor(a.colors[i!!]), 1 - t).argb
            }
        }
        val sa = a.sizes
        val sb = b.sizes
        if (sa != null || sb != null) {
            fun sizeOf(s: FloatArray?, i: Int?): Float? = if (s == null || i == null) null else if (s.size == 1) s[0] else s[i]
            out.sizes = FloatArray(rows.size) { k ->
                val (i, j) = rows[k]
                val from = sizeOf(sa, i)
                val to = sizeOf(sb, j)
                if (from != null && to != null) (from + (to - from) * t.toFloat()) else from ?: to ?: 0f
            }
        }
        if (byId(a, b)) out.ids = Array(rows.size) { k -> rows[k].second?.let { b.ids!![it] } ?: a.ids!![rows[k].first!!] }
        out.labels = if (a.labels != null || b.labels != null) Array(rows.size) { k -> rows[k].second?.let { b.labels?.get(it) } ?: rows[k].first?.let { a.labels?.get(it) } } else null
        out.groups = IntArray(rows.size) { k -> rows[k].second?.let { b.groups.getOrElse(it) { 0 } } ?: rows[k].first?.let { a.groups.getOrElse(it) { 0 } } ?: 0 }
        out.groupCount = maxOf(a.groupCount, b.groupCount)
        out.colorKeys = if (a.colorKeys != null || b.colorKeys != null) {
            Resolved(ScaleKind.Category, categories = Array(rows.size) { k -> rows[k].second?.let { b.colorKeys?.categories?.get(it) } ?: rows[k].first?.let { a.colorKeys?.categories?.get(it) } })
        } else null
        out.seriesColor = mixColor(a.seriesColor, b.seriesColor, t)
        return out
    }

    private fun resolved(a: Resolved?, b: Resolved?, rows: List<Pair<Int?, Int?>>, t: Double): Resolved? {
        if (a == null || b == null) return b ?: a
        return when (b.kind) {
            ScaleKind.Continuous -> Resolved(ScaleKind.Continuous, numbers = DoubleArray(rows.size) { k ->
                val (i, j) = rows[k]
                val from = i?.let { a.numbers!![it] }
                val to = j?.let { b.numbers!![it] }
                if (from != null && to != null) lerp(from, to, t) else from ?: to!!
            })
            ScaleKind.Time -> Resolved(ScaleKind.Time, epochMillis = LongArray(rows.size) { k ->
                val (i, j) = rows[k]
                val from = i?.let { a.epochMillis!![it] }
                val to = j?.let { b.epochMillis!![it] }
                if (from != null && to != null && from != Long.MIN_VALUE && to != Long.MIN_VALUE) lerp(from.toDouble(), to.toDouble(), t).roundToLong() else to ?: from!!
            })
            ScaleKind.Category -> Resolved(ScaleKind.Category, categories = Array(rows.size) { k ->
                rows[k].second?.let { b.categories!![it] } ?: rows[k].first?.let { a.categories!![it] }
            }, order = b.order)
        }
    }

    // A copy of [layer] with every color at [alpha] times its own alpha.
    private fun faded(layer: BuiltLayer, alpha: Double, index: Int): BuiltLayer {
        val out = BuiltLayer(layer.spec, index)
        out.n = layer.n
        out.x = layer.x
        out.y = layer.y
        out.yMin = layer.yMin
        out.xStart = layer.xStart
        out.xEnd = layer.xEnd
        out.yMax = layer.yMax
        out.path = layer.path
        out.hexSize = layer.hexSize
        out.meshes = layer.meshes
        out.opens = layer.opens
        out.toX = layer.toX
        out.toY = layer.toY
        out.extentX = layer.extentX
        out.extentY = layer.extentY
        out.rasterPixels = layer.rasterPixels
        out.colorKeys = layer.colorKeys
        out.colors = IntArray(layer.colors.size) { fade(PlotColor(layer.colors[it]), alpha).argb }
        out.sizes = layer.sizes
        out.labels = layer.labels
        out.ids = layer.ids
        out.groups = layer.groups
        out.groupCount = layer.groupCount
        out.seriesColor = fade(layer.seriesColor, alpha)
        return out
    }

    private fun fade(c: PlotColor, alpha: Double): PlotColor = c.withAlpha((c.alpha / 255.0 * alpha).toFloat())

    // Colors move through OKLab, so the middle of two colors is not muddy.
    private fun mixColor(a: PlotColor, b: PlotColor, t: Double): PlotColor {
        if (a == b) return a
        val alpha = lerp(a.alpha.toDouble(), b.alpha.toDouble(), t).toInt().coerceIn(0, 255)
        return a.toOklab().lerp(b.toOklab(), t).toColor(alpha)
    }

    private fun lerp(a: Double, b: Double, t: Double): Double = a + (b - a) * t
}
