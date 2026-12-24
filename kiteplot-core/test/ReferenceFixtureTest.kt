/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot

import io.github.yuroyami.kiteplot.fixtures.extendedTicks
import io.github.yuroyami.kiteplot.fixtures.numpyBins
import io.github.yuroyami.kiteplot.format.Decimal
import io.github.yuroyami.kiteplot.scale.Ticks
import io.github.yuroyami.kiteplot.stat.BinRule
import io.github.yuroyami.kiteplot.stat.Bins
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Compares ticks and bins with the tools that define them. The scripts in tools/fixtures write the numbers. */
class ReferenceFixtureTest {
    @Test
    fun ticksMatchTheExtendedAlgorithmOfR() {
        val lines = extendedTicks.lines()
        assertEquals(200, lines.size)
        val faults = lines.mapNotNull { line ->
            val p = line.split(' ')
            val first = p[3].toDouble()
            val step = p[4].toDouble()
            val ticks = Ticks.linear(p[0].toDouble(), p[1].toDouble(), p[2].toInt()).map { it.toDouble() }
            val same = ticks.size == p[5].toInt() && ticks.withIndex().all { (i, t) -> abs(t - (first + i * step)) <= 1e-6 * step }
            if (same) null else "$line gave $ticks"
        }
        assertTrue(faults.isEmpty(), "${faults.size} ranges differ:\n" + faults.joinToString("\n"))
    }

    @Test
    fun binsMatchNumpy() {
        val lines = numpyBins.lines()
        assertEquals(300, lines.size)
        val faults = lines.mapNotNull { line ->
            val (set, rule, from, to, counts) = line.split(' ')
            val bins = Bins.compute(data(set.toInt()), mapOf("fd" to BinRule.FreedmanDiaconis, "sturges" to BinRule.Sturges, "scott" to BinRule.Scott).getValue(rule))
            val same = bins.edges.first() == from.toDouble() && bins.edges.last() == to.toDouble() && bins.counts.joinToString(",") == counts
            if (same) null else "$set $rule: expected $counts, got ${bins.counts.joinToString(",")}"
        }
        assertTrue(faults.isEmpty(), "${faults.size} histograms differ:\n" + faults.joinToString("\n"))
    }

    // The same data as tools/fixtures/bins.py. It uses only steps that give the same bits everywhere.
    private fun data(k: Int): DoubleArray {
        var s = k + 1L
        fun next(): Double {
            s = (s * 1103515245 + 12345) % (1L shl 31)
            return s / (1L shl 31).toDouble()
        }
        val n = 20 + (next() * 480).toInt()
        val scale = doubleArrayOf(0.001, 1.0, 50.0, 1e6)[k % 4]
        return DoubleArray(n) {
            val u = next()
            val shape = when ((k / 4) % 4) {
                0 -> u
                1 -> u * u * u
                2 -> u + next() + next()
                else -> if (u < 0.7) u - 0.5 else u + 2.0
            }
            shape * scale
        }
    }

    @Test
    fun powersOfTenAreExact() {
        for (n in -300..300) {
            val p = Decimal.pow10(n)
            assertEquals("1e$n".toDouble(), p, "10^$n")
            assertEquals(n, Decimal.floorLog10(p), "floor of the log of 10^$n")
            assertEquals(n, Decimal.ceilLog10(p), "ceil of the log of 10^$n")
            assertEquals(n, Decimal.floorLog10(p * 1.5))
            assertEquals(n + 1, Decimal.ceilLog10(p * 1.5))
        }
    }
}
