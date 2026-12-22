/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.finance

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Indicators over a series of prices, in time order. Each result has one value for each price. A value is NaN until there
 * are enough prices for it, so a line starts where the indicator starts. Prices that are NaN at the start are skipped, and
 * later prices must be finite. The numbers follow TA-Lib, the library that most trading tools agree with.
 */
public object Indicators {
    /** The simple moving average: the mean of the last [period] prices. */
    public fun sma(prices: DoubleArray, period: Int): DoubleArray = windowed(prices, period) { from, to -> mean(prices, from, to) }

    /** The exponential moving average. It starts with the mean of the first [period] prices and has a weight of 2 / (period + 1). */
    public fun ema(prices: DoubleArray, period: Int): DoubleArray = ema(prices, checked(period), first(prices))

    // The average starts at the row [start], with the mean of the rows from there.
    private fun ema(prices: DoubleArray, period: Int, start: Int): DoubleArray {
        val out = DoubleArray(prices.size) { Double.NaN }
        val seed = start + period - 1
        if (seed >= prices.size) return out
        val k = 2.0 / (period + 1)
        out[seed] = mean(prices, start, seed + 1)
        for (i in seed + 1 until prices.size) out[i] = out[i - 1] + k * (prices[i] - out[i - 1])
        return out
    }

    /** A middle line with a band around it. */
    public class Bands(public val middle: DoubleArray, public val lower: DoubleArray, public val upper: DoubleArray)

    /** Bollinger bands: the simple moving average, and [width] standard deviations below and above it. */
    public fun bollinger(prices: DoubleArray, period: Int = 20, width: Double = 2.0): Bands {
        val middle = sma(prices, period)
        val spread = windowed(prices, period) { from, to ->
            val m = mean(prices, from, to)
            var sum = 0.0
            for (i in from until to) sum += (prices[i] - m) * (prices[i] - m)
            width * sqrt(sum / period)
        }
        return Bands(middle, DoubleArray(prices.size) { middle[it] - spread[it] }, DoubleArray(prices.size) { middle[it] + spread[it] })
    }

    /** The relative strength index of Wilder, from 0 to 100. Prices that do not move give 0, as in TA-Lib. */
    public fun rsi(prices: DoubleArray, period: Int = 14): DoubleArray {
        val start = first(prices)
        val out = DoubleArray(prices.size) { Double.NaN }
        if (start + checked(period) >= prices.size) return out
        var gain = 0.0
        var loss = 0.0
        for (i in start + 1 until prices.size) {
            val d = prices[i] - prices[i - 1]
            val k = i - start
            if (k <= period) {
                gain += max(d, 0.0) / period
                loss += max(-d, 0.0) / period
            } else {
                gain = (gain * (period - 1) + max(d, 0.0)) / period
                loss = (loss * (period - 1) + max(-d, 0.0)) / period
            }
            if (k >= period) out[i] = if (gain + loss == 0.0) 0.0 else 100 * gain / (gain + loss)
        }
        return out
    }

    /** The result of [macd]. [histogram] is [line] minus [signal]. */
    public class Macd(public val line: DoubleArray, public val signal: DoubleArray, public val histogram: DoubleArray)

    /** The difference of a fast and a slow exponential moving average, and the average of that difference. */
    public fun macd(prices: DoubleArray, fast: Int = 12, slow: Int = 26, signal: Int = 9): Macd {
        require(fast in 1 until slow) { "the fast period must be smaller than the slow one, got $fast and $slow" }
        val start = first(prices)
        val slowLine = ema(prices, slow, start)
        // Both averages get their first value on the same row, as in TA-Lib.
        val fastLine = ema(prices, fast, start + slow - fast)
        val raw = DoubleArray(prices.size) { fastLine[it] - slowLine[it] }
        val average = ema(raw, checked(signal), first(raw))
        // The line starts together with its signal.
        val line = DoubleArray(prices.size) { if (average[it].isNaN()) Double.NaN else raw[it] }
        return Macd(line, average, DoubleArray(prices.size) { line[it] - average[it] })
    }

    /** The average true range of Wilder: how far a price moves in one step, with gaps. */
    public fun atr(high: DoubleArray, low: DoubleArray, close: DoubleArray, period: Int = 14): DoubleArray {
        sameSize(high, low, close)
        val out = DoubleArray(close.size) { Double.NaN }
        var sum = 0.0
        for (i in 1 until close.size) {
            val range = max(high[i] - low[i], max(abs(high[i] - close[i - 1]), abs(low[i] - close[i - 1])))
            when {
                i <= checked(period) -> { sum += range; if (i == period) out[i] = sum / period }
                else -> out[i] = (out[i - 1] * (period - 1) + range) / period
            }
        }
        return out
    }

    /** The lines of [ichimoku]. The leading spans have [shift] more values than there are prices, because they reach into the future. */
    public class Ichimoku(
        public val conversion: DoubleArray, public val base: DoubleArray, public val leadingA: DoubleArray, public val leadingB: DoubleArray,
        /** The close, [shift] steps back in time. */
        public val lagging: DoubleArray, public val shift: Int,
    )

    /** The Ichimoku cloud. Each line is the middle between the highest and the lowest price of its period. */
    public fun ichimoku(high: DoubleArray, low: DoubleArray, close: DoubleArray, conversion: Int = 9, base: Int = 26, span: Int = 52, shift: Int = 26): Ichimoku {
        sameSize(high, low, close)
        require(shift >= 0) { "the shift must be 0 or more, got $shift" }
        val n = close.size
        fun middle(period: Int) = DoubleArray(n) { i ->
            if (i < checked(period) - 1) Double.NaN else {
                var top = Double.NEGATIVE_INFINITY
                var bottom = Double.POSITIVE_INFINITY
                for (k in i - period + 1..i) { top = max(top, high[k]); bottom = min(bottom, low[k]) }
                (top + bottom) / 2
            }
        }
        val c = middle(conversion)
        val b = middle(base)
        val s = middle(span)
        return Ichimoku(
            c, b, DoubleArray(n + shift) { if (it < shift) Double.NaN else (c[it - shift] + b[it - shift]) / 2 },
            DoubleArray(n + shift) { if (it < shift) Double.NaN else s[it - shift] }, DoubleArray(n) { if (it + shift < n) close[it + shift] else Double.NaN }, shift,
        )
    }

    private fun checked(period: Int): Int = period.also { require(it >= 1) { "a period must be 1 or more, got $it" } }

    private fun sameSize(vararg columns: DoubleArray) = require(columns.all { it.size == columns[0].size }) { "the columns must have one length, got ${columns.map { it.size }}" }

    private fun first(prices: DoubleArray): Int = prices.indexOfFirst { !it.isNaN() }.let { if (it < 0) prices.size else it }

    // Each mean is summed on its own, so an error in one window does not travel into the next ones.
    private fun mean(v: DoubleArray, from: Int, to: Int): Double {
        var sum = 0.0
        for (i in from until to) sum += v[i]
        return sum / (to - from)
    }

    private inline fun windowed(prices: DoubleArray, period: Int, value: (Int, Int) -> Double): DoubleArray {
        val start = first(prices) + checked(period) - 1
        return DoubleArray(prices.size) { if (it < start) Double.NaN else value(it - period + 1, it + 1) }
    }
}

/** The prices of one step in time. */
public class Candle(public val open: Double, public val high: Double, public val low: Double, public val close: Double) {
    override fun equals(other: Any?): Boolean = other is Candle && other.open == open && other.high == high && other.low == low && other.close == close
    override fun hashCode(): Int = ((open.hashCode() * 31 + high.hashCode()) * 31 + low.hashCode()) * 31 + close.hashCode()
    override fun toString(): String = "Candle($open, $high, $low, $close)"
}

/** Heikin-Ashi candles: averaged candles that show a trend with less noise. They are not real prices. */
public fun heikinAshi(candles: List<Candle>): List<Candle> {
    val out = ArrayList<Candle>(candles.size)
    for (c in candles) {
        val close = (c.open + c.high + c.low + c.close) / 4
        val open = out.lastOrNull()?.let { (it.open + it.close) / 2 } ?: ((c.open + c.close) / 2)
        out += Candle(open, maxOf(c.high, open, close), minOf(c.low, open, close), close)
    }
    return out
}

/** One brick of a Renko chart. [row] is the price that completed it. */
public class RenkoBrick(public val row: Int, public val from: Double, public val to: Double) {
    public val isRising: Boolean get() = to > from
}

/**
 * The bricks of a Renko chart: a new brick each time the close moves by [size]. A turn needs a move of two sizes, because
 * a brick never covers the one before it. The chart has no time axis.
 */
public fun renko(close: DoubleArray, size: Double): List<RenkoBrick> {
    require(size > 0 && size.isFinite()) { "the size of a brick must be positive, got $size" }
    val out = ArrayList<RenkoBrick>()
    if (close.isEmpty()) return out
    // Whole bricks from the first price, so the edges do not collect rounding errors.
    val start = close[0]
    var bottom = 0L
    var top = 0L
    for (i in 1 until close.size) {
        val steps = (close[i] - start) / size
        while (steps >= top + 1) { out += RenkoBrick(i, start + top * size, start + (top + 1) * size); top++; bottom = top - 1 }
        while (steps <= bottom - 1) { out += RenkoBrick(i, start + bottom * size, start + (bottom - 1) * size); bottom--; top = bottom + 1 }
    }
    return out
}
