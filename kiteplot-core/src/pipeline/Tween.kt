/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.pipeline

import io.github.yuroyami.kiteplot.CoordSpec
import io.github.yuroyami.kiteplot.ScaleKind
import io.github.yuroyami.kiteplot.color.PlotColor
import io.github.yuroyami.kiteplot.interact.Motion
import io.github.yuroyami.kiteplot.mark.Morph
import io.github.yuroyami.kiteplot.mark.shape
import io.github.yuroyami.kiteplot.scale.BandScale
import io.github.yuroyami.kiteplot.scale.ContinuousScale
import io.github.yuroyami.kiteplot.scale.Interval
import io.github.yuroyami.kiteplot.scale.TimeScale

/**
 * The plots between the built plots [a] and [b]. The rows are matched once, and [at] makes the plot at progress t
 * from 0 to 1. Scales and values both move in data space, so a mark on a tick stays on that tick while the axis moves.
 *
 * Rows match by key: the x value and the color level. A row only in the new plot fades in, and a row only in the
 * old plot fades out. A line morphs when both plots have the same keys, and cross-fades when they do not.
 * A layer of the old plot leaves at once when the new axes have no place for its values, such as dates on a number axis.
 */
internal class Tween(private val a: BuiltPlot, private val b: BuiltPlot) {
    private val old = a.layers.associateBy { it.spec.name }
    private val newNames = b.layers.map { it.spec.name }.toSet()
    private val matches: Map<String, Match> = buildMap {
        for (nb in b.layers) old[nb.spec.name]?.let { la -> match(la, nb)?.let { put(nb.spec.name, it) } }
    }

    /**
     * The rows of a morph. Row k comes from row `old[k]` of the old layer and row `new[k]` of the new one, or -1. In a staggered
     * animation it starts `rank[k]` steps after the first one.
     */
    private class Match(val old: IntArray, val new: IntArray, val rank: IntArray) {
        val size: Int get() = new.size

        /** The number of steps until the last row starts, at least 1. */
        val steps: Int = maxOf(1, rank.maxOrNull() ?: 0)
    }

    /** How far row k of a morph is. An interface, because a lambda makes an object for each number. */
    private fun interface RowProgress {
        fun at(k: Int): Double
    }

    /**
     * The plot at progress [t]. With [linear], the marks of a layer start one after another from left to right: [linear] is the
     * share of [Motion.MAX_STAGGER_MILLIS] that has passed, and [t] still moves the axes, the lines and the layers that fade.
     */
    fun at(t: Double, linear: Double? = null): BuiltPlot {
        if (t <= 0.0) return a
        if (t >= 1.0) return b
        val layers = ArrayList<BuiltLayer>()
        for (nb in b.layers) {
            if (nb.spec.shape.morph == Morph.None) { layers += nb; continue }
            val la = old[nb.spec.name]
            val rows = matches[nb.spec.name]
            when {
                la == null -> layers += faded(nb, t, layers.size)
                rows != null -> layers += morph(la, nb, rows, RowProgress { k -> if (linear == null || nb.spec.shape.morph != Morph.Rows) t else ownProgress(rows, k, linear) }, t, layers.size)
                else -> {
                    if (fits(la)) layers += faded(la, 1 - t, layers.size)
                    layers += faded(nb, t, layers.size)
                }
            }
        }
        for (la in a.layers) if (la.spec.name !in newNames && fits(la)) layers += faded(la, 1 - t, layers.size)
        val y2 = if (a.y2 != null && b.y2 != null) scale(a.y2, b.y2, t) else b.y2
        return BuiltPlot(b.spec, b.theme, layers, scale(a.x, b.x, t), scale(a.y, b.y, t), b.color, b.diagnostics, b.hidden, b.selection, y2, b.markers, b.locale)
    }

    // True when the axes of [b] can place the values of [layer], a layer of [a].
    private fun fits(layer: BuiltLayer): Boolean {
        val before = a.forLayer(layer)
        val after = b.forLayer(layer)
        return before.x.kind == after.x.kind && before.y.kind == after.y.kind && (a.spec.coord is CoordSpec.Polar) == (b.spec.coord is CoordSpec.Polar)
    }

    // The rows of [a] and [b] that belong together, or null when the layer can only cross-fade.
    private fun match(a: BuiltLayer, b: BuiltLayer): Match? {
        val morph = b.spec.shape.morph
        if (morph == Morph.None || morph == Morph.Fade || a.x?.kind != b.x?.kind || a.y?.kind != b.y?.kind || a.xStart != null || b.xStart != null ||
            a.extentX != null || b.extentX != null
        ) return null
        val ka = keys(a, byId(a, b))
        val kb = keys(b, byId(a, b))
        // Keys are unique, so equal sets have equal sizes.
        val inA = HashMap<String, Int>(ka.size * 2)
        ka.forEachIndexed { i, k -> inA[k] = i }
        val both = IntArray(kb.size) { inA[kb[it]] ?: -1 }
        val kept = BooleanArray(ka.size)
        for (i in both) if (i >= 0) kept[i] = true
        // The new rows in their order, then the rows that leave.
        val gone = ka.indices.filter { !kept[it] }.toIntArray()
        if (morph == Morph.Line && (gone.isNotEmpty() || both.any { it < 0 })) return null
        val old = both + gone
        val new = IntArray(old.size) { if (it < kb.size) it else -1 }
        val place = DoubleArray(old.size) { k -> if (new[k] >= 0) placeOf(this.b, b, new[k]) else placeOf(this.a, a, old[k]) }
        val rank = IntArray(old.size)
        // Marks at one x start together.
        var last = Double.NaN
        var steps = -1
        for (k in place.indices.sortedBy { place[it] }) {
            if (steps < 0 || place[k] != last) steps++
            last = place[k]
            rank[k] = steps
        }
        return Match(old, new, rank)
    }

    private fun placeOf(plot: BuiltPlot, layer: BuiltLayer, i: Int): Double = layer.x?.let { plot.x.position(it, i) }?.takeIf { it.isFinite() } ?: 0.0

    // The steps are STEP_MILLIS long, or shorter when the last mark would end after the limit.
    private fun ownProgress(rows: Match, k: Int, linear: Double): Double {
        val room = (Motion.MAX_STAGGER_MILLIS - Motion.DURATION_MILLIS).toDouble()
        val step = minOf(STEP_MILLIS, room / rows.steps)
        return Motion.fastOutSlowIn((linear * Motion.MAX_STAGGER_MILLIS - rows.rank[k] * step) / Motion.DURATION_MILLIS)
    }

    private fun byId(a: BuiltLayer, b: BuiltLayer): Boolean = a.ids != null && b.ids != null

    // Row keys: the id from `key { }` when both layers have one, else the x value and the color level. A repeated
    // key gets a count so it stays unique.
    private fun keys(layer: BuiltLayer, byId: Boolean): List<String> {
        val seen = HashMap<String, Int>()
        return List(layer.n) { i ->
            val x = layer.x?.let { r -> r.categories?.get(i) ?: r.plain(i).toString() } ?: i.toString()
            val base = if (byId) layer.ids!![i] else "$x|${layer.colorKeys?.categories?.get(i) ?: ""}|${layer.rows.groupOf(i)}"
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
            runCatching { b.with(ContinuousScale(tr, d)) }.getOrDefault(b)
        }
        a is PositionScale.Time && b is PositionScale.Time -> {
            val unit = b.scale.unit
            val start = timeOf(lerp(millisOf(a.scale.start, a.scale.unit), millisOf(b.scale.start, unit), t), unit)
            val end = timeOf(lerp(millisOf(a.scale.end, a.scale.unit), millisOf(b.scale.end, unit), t), unit)
            if (end > start) b.with(b.scale.withDomain(start, end)) else b
        }
        a is PositionScale.Category && b is PositionScale.Category && a.band.levels != b.band.levels -> {
            // Levels that leave stay on the band until the end, after the new levels.
            val levels = b.band.levels + a.band.levels.filter { it !in b.band.levels }
            PositionScale.Category(BandScale(levels, b.band.paddingInner, b.band.paddingOuter), b.reversed, b.window, b.locale)
        }
        else -> b
    }

    // The value of row k from the new layer, or from the old one for a row that leaves.
    private inline fun <V> Match.newest(k: Int, new: (Int) -> V, old: (Int) -> V): V = if (this.new[k] >= 0) new(this.new[k]) else old(this.old[k])

    private fun morph(a: BuiltLayer, b: BuiltLayer, rows: Match, of: RowProgress, all: Double, index: Int): BuiltLayer {
        val n = rows.size
        val mixed = Rows(
            n = n,
            x = values(a.x, b.x, rows, of),
            y = values(a.y, b.y, rows, of),
            yMin = if (a.yMin == null && b.yMin == null) null else DoubleArray(n) { k -> mix(rows, k, { a.yMin?.get(it) ?: 0.0 }, { b.yMin?.get(it) ?: 0.0 }, of.at(k)) },
            groups = IntArray(n) { k -> rows.newest(k, { b.rows.groupOf(it) }, { a.rows.groupOf(it) }) },
            groupCount = maxOf(a.groupCount, b.groupCount),
            colorKeys = if (a.colorKeys?.categories == null && b.colorKeys?.categories == null) null
                else Values(Array(n) { k -> rows.newest(k, { b.colorKeys?.categories?.get(it) }, { a.colorKeys?.categories?.get(it) }) }),
            labels = if (a.labels == null && b.labels == null) null else Array(n) { k -> rows.newest(k, { b.labels?.get(it) }, { a.labels?.get(it) }) },
            ids = if (byId(a, b)) Array(n) { k -> rows.newest(k, { b.ids!![it] }, { a.ids!![it] }) } else null,
            shapeKeys = if (a.rows.shapeKeys == null && b.rows.shapeKeys == null) null
                else Values(Array(n) { k -> rows.newest(k, { b.rows.shapeKeys?.categories?.get(it) }, { a.rows.shapeKeys?.categories?.get(it) }) }),
            path = b.path,
        )
        val colors = IntArray(n) { k ->
            val i = rows.old[k]
            val j = rows.new[k]
            val t = of.at(k)
            when {
                i >= 0 && j >= 0 -> mixColor(a.colorOf(i), b.colorOf(j), t).argb
                j >= 0 -> fade(b.colorOf(j), t).argb
                else -> fade(a.colorOf(i), 1 - t).argb
            }
        }
        val sizes = if (a.sizes == null && b.sizes == null) null else FloatArray(n) { k ->
            mix(rows, k, { (sizeOf(a, it) ?: sizeOf(b, 0) ?: 0f).toDouble() }, { (sizeOf(b, it) ?: sizeOf(a, 0) ?: 0f).toDouble() }, of.at(k)).toFloat()
        }
        val shapes = if (a.paint.shapes == null && b.paint.shapes == null) null else List(n) { k -> rows.newest(k, { b.shapeOf(it) }, { a.shapeOf(it) }) }
        return BuiltLayer(b.spec, index, mixed, b.position, paint = Paint(colors, mixColor(a.seriesColor, b.seriesColor, all), sizes, shapes = shapes))
    }

    private fun sizeOf(layer: BuiltLayer, i: Int): Float? = layer.sizes?.let { if (it.size == 1) it[0] else it.getOrNull(i) }

    private inline fun mix(rows: Match, k: Int, old: (Int) -> Double, new: (Int) -> Double, t: Double): Double {
        val i = rows.old[k]
        val j = rows.new[k]
        return if (i >= 0 && j >= 0) lerp(old(i), new(j), t) else if (j >= 0) new(j) else old(i)
    }

    private fun values(a: Values?, b: Values?, rows: Match, of: RowProgress): Values? {
        if (a == null || b == null) return b ?: a
        return when (b.kind) {
            ScaleKind.Continuous -> Values(DoubleArray(rows.size) { k -> mix(rows, k, { a.numbers!![it] }, { b.numbers!![it] }, of.at(k)) })
            ScaleKind.Time -> Values(LongArray(rows.size) { k ->
                val i = rows.old[k]
                val j = rows.new[k]
                if (i >= 0 && j >= 0 && a.isValid(i) && b.isValid(j)) timeOf(lerp(a.plain(i), b.plain(j), of.at(k)), b.unit)
                else if (j >= 0) b.times!![j] else timeIn(a.times!![i], a.unit, b.unit)
            }, b.unit)
            ScaleKind.Category -> Values(Array(rows.size) { k -> rows.newest(k, { b.categories!![it] }, { a.categories!![it] }) }, b.order, b.ranks)
        }
    }

    // A copy of [layer] with every color at [alpha] times its own alpha.
    private fun faded(layer: BuiltLayer, alpha: Double, index: Int): BuiltLayer {
        val p = layer.paint
        val colors = IntArray(p.colors.size) { fade(PlotColor(p.colors[it]), alpha).argb }
        return BuiltLayer(layer.spec, index, layer.rows, layer.position, paint = Paint(colors, fade(p.seriesColor, alpha), p.sizes, p.pixels, p.shapes))
    }

    private fun fade(c: PlotColor, alpha: Double): PlotColor = c.withAlpha((c.alpha / 255.0 * alpha).toFloat())

    // Colors move through OKLab, so the middle of two colors is not muddy.
    private fun mixColor(a: PlotColor, b: PlotColor, t: Double): PlotColor {
        if (a == b) return a
        val alpha = lerp(a.alpha.toDouble(), b.alpha.toDouble(), t).toInt().coerceIn(0, 255)
        return a.toOklab().lerp(b.toOklab(), t).toColor(alpha)
    }

    private fun lerp(a: Double, b: Double, t: Double): Double = a + (b - a) * t

    private companion object {
        const val STEP_MILLIS = 30.0
    }
}
