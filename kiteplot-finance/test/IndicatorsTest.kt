/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.finance

import kotlin.math.abs
import kotlin.math.pow
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

// Each test compares an indicator with its definition, written out as a plain sum.
class IndicatorsTest {
    private val rnd = Random(7)
    private val close = DoubleArray(200).also { p -> var v = 100.0; for (i in p.indices) { v += rnd.nextDouble(-2.0, 2.1); p[i] = v } }
    private val high = DoubleArray(200) { close[it] + rnd.nextDouble(0.0, 2.0) }
    private val low = DoubleArray(200) { close[it] - rnd.nextDouble(0.0, 2.0) }

    private fun check(actual: DoubleArray, firstRow: Int, expected: (Int) -> Double) {
        for (i in actual.indices) {
            if (i < firstRow) assertTrue(actual[i].isNaN(), "row $i has no value yet") else assertEquals(expected(i), actual[i], 1e-9, "row $i")
        }
    }

    // A weighted mean with the weight w for the newest value, which starts with the plain mean of the first values.
    private fun smoothed(v: DoubleArray, start: Int, period: Int, w: Double, i: Int): Double {
        val seed = start + period - 1
        val steps = i - seed
        return (start..seed).sumOf { v[it] } / period * (1 - w).pow(steps) + (seed + 1..i).sumOf { v[it] * w * (1 - w).pow(i - it) }
    }

    @Test
    fun movingAveragesMatchTheirDefinition() {
        assertContentEquals(doubleArrayOf(Double.NaN, 1.5, 2.5, 3.5), Indicators.sma(doubleArrayOf(1.0, 2.0, 3.0, 4.0), 2))
        assertContentEquals(doubleArrayOf(Double.NaN, Double.NaN, 2.0, 3.0, 5.0), Indicators.ema(doubleArrayOf(1.0, 2.0, 3.0, 4.0, 7.0), 3))
        check(Indicators.sma(close, 20), 19) { i -> (i - 19..i).sumOf { close[it] } / 20 }
        check(Indicators.ema(close, 20), 19) { i -> smoothed(close, 0, 20, 2.0 / 21, i) }
        val late = DoubleArray(200) { if (it < 5) Double.NaN else close[it] }
        check(Indicators.ema(late, 20), 24) { i -> smoothed(close, 5, 20, 2.0 / 21, i) }
    }

    @Test
    fun bollingerBandsUseTheDeviationOfTheWholeWindow() {
        // The values 2, 4, 4, 4, 5, 5, 7, 9 have a mean of 5 and a deviation of 2.
        val b = Indicators.bollinger(doubleArrayOf(2.0, 4.0, 4.0, 4.0, 5.0, 5.0, 7.0, 9.0), 8, 2.0)
        assertEquals(listOf(1.0, 5.0, 9.0), listOf(b.lower.last(), b.middle.last(), b.upper.last()))
    }

    @Test
    fun rsiMatchesItsDefinition() {
        val up = DoubleArray(200) { if (it == 0) 0.0 else maxOf(0.0, close[it] - close[it - 1]) }
        val down = DoubleArray(200) { if (it == 0) 0.0 else maxOf(0.0, close[it - 1] - close[it]) }
        check(Indicators.rsi(close, 14), 14) { i ->
            val gain = smoothed(up, 1, 14, 1.0 / 14, i)
            100 - 100 / (1 + gain / smoothed(down, 1, 14, 1.0 / 14, i))
        }
        assertEquals(100.0, Indicators.rsi(DoubleArray(20) { it.toDouble() }).last())
        assertEquals(0.0, Indicators.rsi(DoubleArray(20) { 5.0 }).last())
    }

    @Test
    fun macdStartsItsLinesTogether() {
        val m = Indicators.macd(close)
        fun line(i: Int) = smoothed(close, 14, 12, 2.0 / 13, i) - smoothed(close, 0, 26, 2.0 / 27, i)
        val lines = DoubleArray(200) { if (it < 25) 0.0 else line(it) }
        check(m.line, 33) { lines[it] }
        check(m.signal, 33) { i -> smoothed(lines, 25, 9, 0.2, i) }
        check(m.histogram, 33) { i -> m.line[i] - m.signal[i] }
    }

    @Test
    fun theTrueRangeSeesAGap() {
        val a = Indicators.atr(doubleArrayOf(10.0, 21.0, 22.0), doubleArrayOf(9.0, 20.0, 21.0), doubleArrayOf(9.5, 20.5, 21.5), 1)
        assertContentEquals(doubleArrayOf(Double.NaN, 11.5, 1.5), a)
        val ranges = DoubleArray(200) { if (it == 0) 0.0 else maxOf(high[it], close[it - 1]) - minOf(low[it], close[it - 1]) }
        check(Indicators.atr(high, low, close), 14) { i -> smoothed(ranges, 1, 14, 1.0 / 14, i) }
    }

    @Test
    fun theIchimokuCloudReachesIntoTheFuture() {
        val c = Indicators.ichimoku(high, low, close)
        fun middle(period: Int, i: Int) = ((i - period + 1..i).maxOf { high[it] } + (i - period + 1..i).minOf { low[it] }) / 2
        check(c.conversion, 8) { middle(9, it) }
        check(c.base, 25) { middle(26, it) }
        assertEquals(226, c.leadingA.size)
        check(c.leadingA, 51) { (middle(9, it - 26) + middle(26, it - 26)) / 2 }
        check(c.leadingB, 77) { middle(52, it - 26) }
        assertEquals(close[126], c.lagging[100])
        assertTrue(c.lagging.last().isNaN())
    }

    @Test
    fun aShortSeriesGivesNoValues() {
        for (n in 0..3) {
            val p = DoubleArray(n) { 1.0 }
            val all = listOf(Indicators.sma(p, 5), Indicators.ema(p, 5), Indicators.rsi(p), Indicators.macd(p).line, Indicators.bollinger(p).upper, Indicators.atr(p, p, p))
            for (a in all) assertTrue(a.size == n && a.all { it.isNaN() })
        }
        assertFailsWith<IllegalArgumentException> { Indicators.sma(close, 0) }
        assertFailsWith<IllegalArgumentException> { Indicators.macd(close, 26, 12) }
    }

    @Test
    fun heikinAshiAveragesCandles() {
        val h = heikinAshi(listOf(Candle(10.0, 14.0, 8.0, 12.0), Candle(12.0, 16.0, 11.0, 15.0)))
        assertEquals(Candle(11.0, 14.0, 8.0, 11.0), h[0])
        assertEquals(Candle(11.0, 16.0, 11.0, 13.5), h[1])
    }

    @Test
    fun renkoTurnsOnlyAfterTwoBricks() {
        val b = renko(doubleArrayOf(100.0, 123.0, 111.0, 99.0, 105.0, 131.0), 10.0)
        assertEquals(listOf(100.0 to 110.0, 110.0 to 120.0, 110.0 to 100.0, 110.0 to 120.0, 120.0 to 130.0), b.map { it.from to it.to })
        assertEquals(listOf(1, 1, 3, 5, 5), b.map { it.row })
        assertTrue(renko(close, 1.0).zipWithNext().all { (x, y) -> if (x.isRising == y.isRising) x.to == y.from else abs(y.from - x.from) < 1e-9 })
        assertTrue(renko(DoubleArray(0), 1.0).isEmpty())
    }
}
