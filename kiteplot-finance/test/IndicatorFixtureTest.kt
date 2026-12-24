/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.finance

import io.github.yuroyami.kiteplot.finance.fixtures.taLib
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Compares [Indicators] with TA-Lib. */
class IndicatorFixtureTest {
    private class Prices(val high: DoubleArray, val low: DoubleArray, val close: DoubleArray)

    // The same numbers as prices() in tools/fixtures/indicators.py.
    private fun prices(k: Int): Prices {
        var s = k + 1L
        fun next(): Double { s = (s * 1103515245 + 12345) % (1L shl 31); return s.toDouble() / (1L shl 31) }
        val n = listOf(30, 60, 120, 250)[k]
        val step = listOf(0.02, 0.05, 0.01, 0.002)[k]
        val out = Prices(DoubleArray(n), DoubleArray(n), DoubleArray(n))
        var p = listOf(100.0, 0.004, 27000.0, 1.1)[k]
        for (i in 0 until n) {
            val open = p
            p *= 1 + (next() - 0.5) * step
            out.close[i] = p
            out.high[i] = max(open, p) * (1 + next() * step / 4)
            out.low[i] = min(open, p) * (1 - next() * step / 4)
        }
        return out
    }

    private fun Prices.indicator(name: String): DoubleArray = when (name) {
        "sma5" -> Indicators.sma(close, 5)
        "sma20" -> Indicators.sma(close, 20)
        "ema5" -> Indicators.ema(close, 5)
        "ema20" -> Indicators.ema(close, 20)
        "rsi2" -> Indicators.rsi(close, 2)
        "rsi14" -> Indicators.rsi(close, 14)
        "atr2" -> Indicators.atr(high, low, close, 2)
        "atr14" -> Indicators.atr(high, low, close, 14)
        "upper" -> Indicators.bollinger(close).upper
        "lower" -> Indicators.bollinger(close).lower
        "macdLine" -> Indicators.macd(close).line
        "macdSignal" -> Indicators.macd(close).signal
        "macdHistogram" -> Indicators.macd(close).histogram
        "fastLine" -> Indicators.macd(close, 3, 10, 4).line
        "fastSignal" -> Indicators.macd(close, 3, 10, 4).signal
        "fastHistogram" -> Indicators.macd(close, 3, 10, 4).histogram
        else -> error(name)
    }

    @Test
    fun theIndicatorsHaveTheValuesOfTaLib() {
        assertEquals(4 * 16, taLib.size)
        for (row in taLib) {
            val (k, name, first, values) = row.split(' ')
            val prices = prices(k.toInt())
            val got = prices.indicator(name)
            val want = if (values.isEmpty()) emptyList() else values.split(',').map { it.toDouble() }
            assertEquals(first.toInt(), got.indexOfFirst { !it.isNaN() }.let { if (it < 0) got.size else it }, "series $k, $name: the first value")
            // TA-Lib adds and subtracts along the series, so its last digits drift with the size of the prices.
            val room = 1e-9 * if (name.startsWith("rsi")) 100.0 else prices.close.max()
            for ((i, v) in want.withIndex()) assertTrue(abs(got[first.toInt() + i] - v) <= room, "series $k, $name, row ${first.toInt() + i}: ${got[first.toInt() + i]} is not $v")
        }
    }
}
