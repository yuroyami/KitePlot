/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.mark

import io.github.yuroyami.kiteplot.coord.Cartesian
import io.github.yuroyami.kiteplot.pipeline.Values
import io.github.yuroyami.kiteplot.pipeline.smallestStep

/** A wick from low to high and a body from open to close, or the two ticks of an OHLC bar. */
internal object CandleMark : BoxMark("candlestick") {
    override val inSharedTooltip get() = false

    // Candles at the ends need half a step of room so their bodies stay whole.
    override fun extentX(x: Values?): DoubleArray? {
        val v = x?.plainNumbers()?.filter { it.isFinite() } ?: return null
        val step = smallestStep(v.toDoubleArray()) ?: return null
        return doubleArrayOf(v.min() - step / 2, v.max() + step / 2)
    }

    // The body, or for an OHLC bar the whole bar.
    override fun MarkFrame.box(i: Int, out: FloatArray): Boolean {
        val coords = lay.coords as? Cartesian ?: return false
        val open = layer.opens?.get(i) ?: return false
        val close = layer.y?.numbers?.get(i) ?: return false
        val low = layer.yMin?.get(i) ?: return false
        val high = layer.yMax?.get(i) ?: return false
        val u = u(i)
        if (coords.flip || !open.isFinite() || !close.isFinite() || !low.isFinite() || !high.isFinite() || u !in -0.01..1.01) return false
        box(u, edge(if (spec.ohlc) low else open), u, edge(if (spec.ohlc) high else close), out)
        // As wide as 60% of the step between two candles.
        val half = (step * 0.3 * panel.width).toFloat().coerceIn(0.5f, 12f)
        out[0] -= half
        out[2] += half
        if (!spec.ohlc && out[3] - out[1] < 1f) out[3] = out[1] + 1f
        return true
    }

    override fun MarkFrame.draw(canvas: MarkCanvas) {
        val lines = ColoredLines()
        val bodies = Rects()
        val b = FloatArray(4)
        for (i in 0 until layer.n) {
            if (!box(i, b)) continue
            val u = u(i)
            val color = layer.colorOf(i)
            at(u, edge(layer.yMin!![i]))
            at(u, edge(layer.yMax!![i]), second = true)
            lines[color].segment(buf[0], buf[1], buf[2], buf[3])
            if (spec.ohlc) {
                at(u, edge(layer.opens!![i]))
                at(u, edge(layer.y!!.numbers!![i]), second = true)
                lines[color].segment(b[0], buf[1], buf[0], buf[1])
                lines[color].segment(buf[2], buf[3], b[2], buf[3])
            } else {
                bodies.add(b, color)
            }
            canvas.anchor(this, i, "bar", b)
        }
        lines.build { stroke(it, if (spec.ohlc) spec.lineWidth ?: 1.5f else 1f) }.forEach { canvas.add(it) }
        if (!bodies.isEmpty) canvas.add(bodies.build())
    }

    override fun MarkFrame.text(i: Int): String {
        val prices = listOf(layer.opens?.get(i), layer.yMax?.get(i), layer.yMin?.get(i), layer.y?.numbers?.get(i)).map { it ?: Double.NaN }
        // Prices of one candle stand next to each other, so 9.5 and 11.25 read 9.50 and 11.25.
        val (open, high, low, close) = plot.y.texts(prices, digits = 5)
        val words = plot.locale.words
        return sentence(
            xText(i), words.open(open), words.high(high),
            words.low(low), words.close(close),
        )
    }
}
