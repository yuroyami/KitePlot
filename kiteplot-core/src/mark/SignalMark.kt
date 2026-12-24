/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.mark

import io.github.yuroyami.kiteplot.SignalSpec
import io.github.yuroyami.kiteplot.coord.Cartesian
import io.github.yuroyami.kiteplot.data.Signal
import io.github.yuroyami.kiteplot.interact.MarkKey
import io.github.yuroyami.kiteplot.lod.SignalCounts
import io.github.yuroyami.kiteplot.pipeline.HitTester
import io.github.yuroyami.kiteplot.pipeline.PlotHit
import io.github.yuroyami.kiteplot.pipeline.PositionScale
import io.github.yuroyami.kiteplot.scene.LineCap
import io.github.yuroyami.kiteplot.scene.LineJoin
import io.github.yuroyami.kiteplot.scene.Stroke
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * A line or a density image of evenly spaced samples. The layer has four rows only: the first, the lowest, the highest and the
 * last sample. The rest comes from the index of the [Signal].
 */
internal object SignalMark : Mark("line") {
    override val legendKey get() = LegendKey.Line
    override val hasRows get() = false
    override val hasTrend get() = false
    override val hasLastValue get() = true

    override fun MarkFrame.draw(canvas: MarkCanvas) {
        val s = spec.signal ?: return
        if (isHidden) return
        val places = Places(s.signal, plot.x)
        val from = places.firstAt(0.0)
        val to = places.firstAt(1.0, isAfter = true)
        if (spec.name in lay.density && !isBent && plot.y.isEven && places.isEven) density(canvas, s, places, from, to) else line(canvas, s.signal, places, from, to)
    }

    private fun MarkFrame.line(canvas: MarkCanvas, s: Signal, places: Places, from: Int, to: Int) {
        val lines = Lines()
        var isOpen = false
        fun add(u: Double, value: Float) {
            if (!isOpen) lines.start()
            isOpen = true
            at(u, edge(value.toDouble()))
            lines.points.add(buf[0], buf[1])
        }
        val across = if ((lay.coords as? Cartesian)?.flip == true) panel.height else panel.width
        val columns = max(1, (across * canvas.pixelScale).toInt() * COLUMNS_PER_PIXEL)
        // The neighbors outside of the view take the line to the edge.
        val first = max(0, from - 1)
        val end = min(s.size, to + 1)
        if (to - from <= columns * 4L) {
            for (i in first until end) if (s.samples[i].isNaN()) isOpen = false else add(places.shown(i), s.samples[i])
        } else {
            val q = FloatArray(2)
            var i = from
            if (first < from && !s.samples[first].isNaN()) add(places.shown(first), s.samples[first])
            for (c in 1..columns) {
                val next = if (c == columns) to else places.firstAt(c.toDouble() / columns)
                if (next <= i) continue
                s.index.query(i, next, q)
                if (q[0] > q[1]) {
                    isOpen = false
                } else {
                    val u = places.shown(i + (next - i) / 2)
                    val a = s.samples[i]
                    val b = s.samples[next - 1]
                    if (!a.isNaN()) add(u, a)
                    add(u, q[0])
                    if (q[1] != q[0]) add(u, q[1])
                    if (!b.isNaN()) add(u, b)
                }
                i = next
            }
            if (end > to && !s.samples[to].isNaN()) add(places.shown(to), s.samples[to])
        }
        if (!lines.isEmpty) canvas.add(lines.build(Stroke(layer.seriesColor, spec.lineWidth ?: plot.theme.lineWidth, join = LineJoin.Round, cap = LineCap.Round)))
    }

    private fun MarkFrame.density(canvas: MarkCanvas, s: SignalSpec, places: Places, from: Int, to: Int) {
        val a = plot.y.valueAt(0.0) ?: return
        val b = plot.y.valueAt(1.0) ?: return
        val low = min(a, b)
        val high = max(a, b)
        val isFlipped = (lay.coords as? Cartesian)?.flip == true
        val wide = max(1f, (if (isFlipped) panel.height else panel.width) * canvas.pixelScale / CELL)
        val tall = max(1f, (if (isFlipped) panel.width else panel.height) * canvas.pixelScale / CELL)
        if (to <= from || !(high > low)) return
        // Cells of a power of two sit at the same samples in each view, so a pan counts only the samples that come into it.
        var shift = 0
        while (shift < 30 && (to - from) / (2L shl shift).toFloat() >= wide) shift++
        val grid = s.signal.countsIn(from, to, shift, SignalCounts.powerBelow((high - low) / tall), low, high)
        val c0 = from ushr shift
        val columns = ((to - 1) ushr shift) - c0 + 1
        val r0 = kotlin.math.floor(low / grid.rowHeight).toLong()
        val rows = (kotlin.math.floor(high / grid.rowHeight).toLong() - r0 + 1).toInt()
        val counts = IntArray(columns * rows) { k -> grid.at(c0 + k % columns, r0 + k / columns) }
        val pixels = CountColors.of(counts, plot.spec.colormap ?: plot.theme.colormap, s.density!!) ?: return
        // A sample sits in the middle of its step.
        val u0 = places.shownAt((c0.toLong() shl shift) - 0.5)
        val u1 = places.shownAt(((c0 + columns).toLong() shl shift) - 0.5)
        canvas.add(imageOf(pixels, columns, rows, u0, plot.y.positionOf(r0 * grid.rowHeight), u1, plot.y.positionOf((r0 + rows) * grid.rowHeight), smooth = false))
    }

    /** The lowest and the highest sample of [signal] in the view of [x], or null when it shows none. */
    fun rangeIn(signal: Signal, x: PositionScale): Pair<Double, Double>? {
        val places = Places(signal, x)
        val q = FloatArray(2)
        signal.index.query(places.firstAt(0.0), places.firstAt(1.0, isAfter = true), q)
        return if (q[0] <= q[1]) q[0].toDouble() to q[1].toDouble() else null
    }

    /** How many samples of [signal] the view of [x] shows. */
    fun countIn(signal: Signal, x: PositionScale): Int = Places(signal, x).let { it.firstAt(1.0, isAfter = true) - it.firstAt(0.0) }

    /** The sample at the pointer, or the range of the samples that share its pixel. */
    override fun MarkFrame.hit(tester: HitTester, px: Float, py: Float, radius: Float): PlotHit? = hitAt(px, py)?.takeIf { it.distance <= radius }

    /** The hit at scene x [px]. Without [py], it sits on the highest sample of the pixel. */
    fun MarkFrame.hitAt(px: Float, py: Float?): PlotHit? {
        val s = spec.signal?.signal ?: return null
        if (isBent) return null
        val (u, v) = lay.coords.inverse(px, py ?: panel.top, panel) ?: return null
        if (u !in 0.0..1.0) return null
        val places = Places(s, plot.x)
        val half = 0.5 / (if ((lay.coords as Cartesian).flip) panel.height else panel.width)
        val target = places.ascending(u)
        val near = places.firstAt(target).let { i -> if (i > 0 && (i == s.size || target - places.at(i - 1) < places.at(i) - target)) i - 1 else i }
        val from = min(near, places.firstAt(target - half))
        val to = max(near + 1, places.firstAt(target + half))
        val q = FloatArray(2)
        s.index.query(from, to, q)
        if (q[0] > q[1]) return null
        val lowV = plot.y.positionOf(q[0].toDouble())
        val highV = plot.y.positionOf(q[1].toDouble())
        at(places.shown(near), if (py == null) highV else v.coerceIn(min(lowV, highV), max(lowV, highV)))
        val distance = if (py == null) abs(buf[0] - px) else kotlin.math.hypot(buf[0] - px, buf[1] - py)
        val values = if (q[0] == q[1]) plot.y.text(q[0].toDouble()) else plot.locale.words.range("", plot.y.text(q[0].toDouble()), plot.y.text(q[1].toDouble())).trim()
        return PlotHit(MarkKey(spec.name, near), near, buf[0], buf[1], distance, sentence(plot.x.text(places.xAt(near)), values))
    }
}

/** Where the samples of a signal sit on the x axis. The places go up with the sample number, also on a reversed axis. */
private class Places(private val signal: Signal, private val x: PositionScale) {
    private val n = signal.size
    private val start = ascending(x.positionOf(signal.xAt(0)))
    private val end = ascending(x.positionOf(signal.xAt(n - 1)))

    /** True when equal steps in x are equal steps on the axis. That is not so on a log axis or with a trading calendar. */
    val isEven: Boolean = n < 3 || listOf(0.137, 0.31, 0.5, 0.72, 0.91).all { f ->
        val i = (f * (n - 1)).toInt()
        abs(ascending(x.positionOf(signal.xAt(i))) - even(i.toDouble())) <= 1e-6 * abs(end - start)
    }

    private fun even(i: Double): Double = if (n < 2) start else start + (end - start) * i / (n - 1)

    fun ascending(u: Double): Double = if (x.reversed) 1.0 - u else u
    fun xAt(i: Int): Double = signal.xAt(i)
    fun at(i: Int): Double = if (isEven) even(i.toDouble()) else ascending(x.positionOf(signal.xAt(i)))
    fun shown(i: Int): Double = ascending(at(i))

    /** The place on an even axis between two samples. */
    fun shownAt(i: Double): Double = ascending(if (n < 2) start else even(i))

    /** The first sample at [target] or later, or later than it with [isAfter]. */
    fun firstAt(target: Double, isAfter: Boolean = false): Int {
        var lo = 0
        var hi = n
        while (lo < hi) {
            val mid = (lo + hi) ushr 1
            val p = at(mid)
            if (p < target || (isAfter && p == target)) lo = mid + 1 else hi = mid
        }
        return lo
    }
}

private const val COLUMNS_PER_PIXEL = 4

/** The largest side of a density cell in device pixels. */
private const val CELL = 2
