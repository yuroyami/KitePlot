/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.pipeline

import io.github.yuroyami.kiteplot.MarkKind
import io.github.yuroyami.kiteplot.ScaleKind
import io.github.yuroyami.kiteplot.color.PlotColor
import io.github.yuroyami.kiteplot.scale.BandScale
import io.github.yuroyami.kiteplot.scale.ContinuousScale
import io.github.yuroyami.kiteplot.scale.Interval
import io.github.yuroyami.kiteplot.scale.TimeScale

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
            val x = layer.x?.let { r -> r.categories?.get(i) ?: r.plain(i).toString() } ?: i.toString()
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
            val unit = b.scale.unit
            val start = timeOf(lerp(millisOf(a.scale.start, a.scale.unit), millisOf(b.scale.start, unit), t), unit)
            val end = timeOf(lerp(millisOf(a.scale.end, a.scale.unit), millisOf(b.scale.end, unit), t), unit)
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
        val n = rows.size
        // The value of a row from the new layer, or from the old one for a row that leaves.
        fun <V> newest(k: Int, new: (Int) -> V, old: (Int) -> V): V = rows[k].let { (i, j) -> if (j != null) new(j) else old(i!!) }
        val mixed = Rows(
            n = n,
            x = values(a.x, b.x, rows, t),
            y = values(a.y, b.y, rows, t),
            yMin = if (a.yMin == null && b.yMin == null) null else DoubleArray(n) { k -> mix(rows[k], { a.yMin?.get(it) ?: 0.0 }, { b.yMin?.get(it) ?: 0.0 }, t) },
            groups = IntArray(n) { k -> newest(k, { b.groups[it] }, { a.groups[it] }) },
            groupCount = maxOf(a.groupCount, b.groupCount),
            colorKeys = if (a.colorKeys?.categories == null && b.colorKeys?.categories == null) null
                else Values(Array(n) { k -> newest(k, { b.colorKeys?.categories?.get(it) }, { a.colorKeys?.categories?.get(it) }) }),
            labels = if (a.labels == null && b.labels == null) null else Array(n) { k -> newest(k, { b.labels?.get(it) }, { a.labels?.get(it) }) },
            ids = if (byId(a, b)) Array(n) { k -> newest(k, { b.ids!![it] }, { a.ids!![it] }) } else null,
            path = b.path,
        )
        val colors = IntArray(n) { k ->
            val (i, j) = rows[k]
            when {
                i != null && j != null -> mixColor(a.colorOf(i), b.colorOf(j), t).argb
                j != null -> fade(b.colorOf(j), t).argb
                else -> fade(a.colorOf(i!!), 1 - t).argb
            }
        }
        val sizes = if (a.sizes == null && b.sizes == null) null else FloatArray(n) { k ->
            mix(rows[k], { (sizeOf(a, it) ?: sizeOf(b, 0) ?: 0f).toDouble() }, { (sizeOf(b, it) ?: sizeOf(a, 0) ?: 0f).toDouble() }, t).toFloat()
        }
        return BuiltLayer(b.spec, index, mixed, b.position, paint = Paint(colors, mixColor(a.seriesColor, b.seriesColor, t), sizes))
    }

    private fun sizeOf(layer: BuiltLayer, i: Int): Float? = layer.sizes?.let { if (it.size == 1) it[0] else it.getOrNull(i) }

    private inline fun mix(row: Pair<Int?, Int?>, old: (Int) -> Double, new: (Int) -> Double, t: Double): Double {
        val (i, j) = row
        return if (i != null && j != null) lerp(old(i), new(j), t) else if (j != null) new(j) else old(i!!)
    }

    private fun values(a: Values?, b: Values?, rows: List<Pair<Int?, Int?>>, t: Double): Values? {
        if (a == null || b == null) return b ?: a
        return when (b.kind) {
            ScaleKind.Continuous -> Values(DoubleArray(rows.size) { k -> mix(rows[k], { a.numbers!![it] }, { b.numbers!![it] }, t) })
            ScaleKind.Time -> Values(LongArray(rows.size) { k ->
                val (i, j) = rows[k]
                val old = i?.takeIf { a.isValid(it) }
                val new = j?.takeIf { b.isValid(it) }
                if (old != null && new != null) timeOf(lerp(a.plain(old), b.plain(new), t), b.unit)
                else if (j != null) b.times!![j] else timeIn(a.times!![i!!], a.unit, b.unit)
            }, b.unit)
            ScaleKind.Category -> Values(Array(rows.size) { k -> rows[k].let { (i, j) -> if (j != null) b.categories!![j] else a.categories!![i!!] } }, b.order)
        }
    }

    // A copy of [layer] with every color at [alpha] times its own alpha.
    private fun faded(layer: BuiltLayer, alpha: Double, index: Int): BuiltLayer {
        val p = layer.paint
        val colors = IntArray(p.colors.size) { fade(PlotColor(p.colors[it]), alpha).argb }
        return BuiltLayer(layer.spec, index, layer.rows, layer.position, paint = Paint(colors, fade(p.seriesColor, alpha), p.sizes, p.pixels))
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
