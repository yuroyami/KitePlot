/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot

import io.github.yuroyami.kiteplot.data.stream.TimeSeriesRing
import java.lang.management.ManagementFactory
import kotlin.concurrent.thread
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class TimeSeriesRingJvmTest {
    @Test
    fun readingAWindowAllocatesNothing() {
        val ring = TimeSeriesRing(100_000, channels = 8)
        val sample = FloatArray(8)
        val beans = ManagementFactory.getThreadMXBean() as com.sun.management.ThreadMXBean
        @Suppress("DEPRECATION") val id = Thread.currentThread().id
        val lo = FloatArray(800)
        val hi = FloatArray(800)
        for (t in 0L until 200_000L) { sample.fill((t % 1000).toFloat()); ring.append(t, sample) }
        repeat(200) { ring.minMax(it % 8, 110_000, 200_000, 800, lo, hi) }
        var t = 200_000L
        // A JIT deoptimization can rebuild a few objects on this thread once. Three rounds, and one must be clean.
        val rounds = List(3) {
            val before = beans.getThreadAllocatedBytes(id)
            repeat(1_000) { frame ->
                repeat(160) { sample.fill((t % 1000).toFloat()); ring.append(t++, sample) }
                for (c in 0 until 8) ring.minMax(c, t - 90_000, t, 800, lo, hi)
            }
            beans.getThreadAllocatedBytes(id) - before
        }
        println("1,000 frames of 8 channels, three rounds: $rounds bytes allocated")
        assertEquals(0L, rounds.min())
    }

    @Test
    fun aReaderNeverSeesValuesThatWereNeverWritten() {
        val ring = TimeSeriesRing(4096, channels = 2)
        val total = 3_000_000L
        val writer = thread {
            val s = FloatArray(2)
            for (t in 0L until total) { s[0] = (t % 1000).toFloat(); s[1] = -(t % 1000).toFloat(); ring.append(t, s) }
        }
        val lo = FloatArray(64)
        val hi = FloatArray(64)
        var reads = 0
        while (writer.isAlive) {
            val end = ring.count
            if (end < 4096) continue
            ring.minMax(0, end - 3000, end, 64, lo, hi)
            for (b in 0 until 64) if (!lo[b].isNaN()) assertTrue(lo[b] >= 0f && hi[b] <= 999f && lo[b] <= hi[b], "bin $b: ${lo[b]}..${hi[b]}")
            reads++
        }
        writer.join()
        assertEquals(total, ring.count)
        println("$reads reads during 3,000,000 writes")
    }
}
