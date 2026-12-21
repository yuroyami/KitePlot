/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot

import io.github.yuroyami.kiteplot.data.stream.TimeSeriesRing
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class TimeSeriesRingTest {
    private fun value(t: Long): Float = (sin(t / 37.0) * 100 + (t % 7)).toFloat()

    @Test
    fun minMaxMatchesAFullScanAfterTheRingWrapsAround() {
        val ring = TimeSeriesRing(1000, channels = 2)
        assertEquals(1024, ring.capacity, "the capacity rounds up to whole blocks")
        val sample = FloatArray(2)
        for (t in 0L until 5000L) {
            sample[0] = value(t); sample[1] = -value(t)
            ring.append(t, sample)
        }
        assertEquals(5000L, ring.count)
        assertEquals(5000L - 1024, ring.oldest)
        val bins = 37
        val from = 4100L
        val to = 4900L
        val lo = FloatArray(bins)
        val hi = FloatArray(bins)
        assertEquals(4899L, ring.minMax(0, from, to, bins, lo, hi))
        for (b in 0 until bins) {
            val inBin = (from until to).filter { ((it - from).toDouble() / (to - from) * bins).toInt() == b }
            assertEquals(inBin.minOf { value(it) }, lo[b], "min of bin $b")
            assertEquals(inBin.maxOf { value(it) }, hi[b], "max of bin $b")
        }
        // Channel 1 holds the negated values, so its min is the negated max of channel 0.
        val lo1 = FloatArray(bins)
        val hi1 = FloatArray(bins)
        ring.minMax(1, from, to, bins, lo1, hi1)
        for (b in 0 until bins) assertEquals(-hi[b], lo1[b], "channel 1, bin $b")
    }

    @Test
    fun binsWithNoSampleAreNaNAndOldTimesAreGone() {
        val ring = TimeSeriesRing(128)
        for (t in 0L until 300L) ring.append(t * 10, t.toFloat())
        val lo = FloatArray(4)
        val hi = FloatArray(4)
        // Only the second half of the window has data.
        ring.minMax(0, 2600, 3400, 4, lo, hi)
        assertTrue(lo[0].isNaN() == false && lo[3].isNaN(), "lo ${lo.toList()}")
        // The oldest held sample is 300 - 128 = 172. A reader keeps one block of 64 away from the writer, so it
        // starts at 236.
        assertEquals(172L, ring.oldest)
        assertEquals(236L, ring.seqAt(0))
        assertEquals(-1L, ring.minMax(0, 0, 1000, 4, lo, hi))
    }
}
