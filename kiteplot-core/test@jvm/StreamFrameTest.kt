/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot

import io.github.yuroyami.kiteplot.data.stream.TimeSeriesRing
import io.github.yuroyami.kiteplot.pipeline.PlotPipeline
import java.lang.management.ManagementFactory
import kotlin.test.Test
import kotlin.test.assertTrue

class StreamFrameTest {
    // 8 channels at 10 kHz and 60 frames per second: 166 new samples per channel for each frame.
    @Test
    fun aLiveFrameStaysUnderItsAllocationCeiling() {
        val ring = TimeSeriesRing(200_000, 8)
        var t = 0L
        val buf = FloatArray(8)
        fun push() = repeat(166) { buf.fill((t % 300).toFloat()); ring.append(t++, buf, 0) }
        repeat(600) { push() }
        val spec = plot { for (c in 0 until 8) stream(ring, window = 10_000, channel = c) }
        val pipeline = PlotPipeline()
        repeat(300) { push(); pipeline.scene(spec, 800f, 400f) }
        val beans = ManagementFactory.getThreadMXBean() as com.sun.management.ThreadMXBean
        @Suppress("DEPRECATION")
        val id = Thread.currentThread().id
        val frames = 100
        var ms = Double.MAX_VALUE
        // The best of three rounds, because code that the JIT has not compiled yet allocates more.
        val bytes = (0 until 3).minOf {
            val before = beans.getThreadAllocatedBytes(id)
            val start = System.nanoTime()
            repeat(frames) { push(); pipeline.scene(spec, 800f, 400f) }
            ms = minOf(ms, (System.nanoTime() - start) / 1e6 / frames)
            (beans.getThreadAllocatedBytes(id) - before) / frames
        }
        println("live frame of 8 streams: $bytes bytes, $ms ms")
        // The stream lines reuse their buffers. What is left is the axes, which move with the window in each frame.
        // They take about 64 KB.
        assertTrue(bytes < 80 * 1024, "$bytes bytes per frame")
    }

    // 512 frequencies and 60 spectra per second, with 10 s in view: each frame adds one column.
    @Test
    fun aFrameOfALiveGridDrawsOnlyTheNewestChunk() {
        val ring = TimeSeriesRing(2_000, 512)
        var t = 0L
        val buf = FloatArray(512)
        fun push() { for (i in buf.indices) buf[i] = ((t * 31 + i * 17) % 100) / 100f; ring.append(t++, buf, 0) }
        repeat(1_000) { push() }
        val spec = plot { streamRaster(ring, window = 600, values = 0.0..1.0) }
        val pipeline = PlotPipeline()
        repeat(300) { push(); pipeline.scene(spec, 800f, 400f) }
        val beans = ManagementFactory.getThreadMXBean() as com.sun.management.ThreadMXBean
        @Suppress("DEPRECATION")
        val id = Thread.currentThread().id
        val before = beans.getThreadAllocatedBytes(id)
        val start = System.nanoTime()
        repeat(320) { push(); pipeline.scene(spec, 800f, 400f) }
        val bytes = (beans.getThreadAllocatedBytes(id) - before) / 320
        println("live frame of a grid with 512 rows: $bytes bytes, ${(System.nanoTime() - start) / 1e6 / 320} ms")
        // All 600 columns of 512 rows would take 1.2 MB, and twice that with the copy for the screen.
        assertTrue(bytes < 900 * 1024, "$bytes bytes per frame")
    }

    @Test
    fun streamLinesReuseThreeSetsOfBuffersInTurn() {
        val ring = TimeSeriesRing(10_000, 1)
        var t = 0L
        val one = FloatArray(1)
        fun push() = repeat(50) { one[0] = (t % 40).toFloat(); ring.append(t++, one, 0) }
        repeat(20) { push() }
        val spec = plot { stream(ring, window = 1_000, channel = 0) }
        val pipeline = PlotPipeline()
        fun line() = pipeline.scene(spec, 400f, 200f).layers.first { it.id == "marks" }.items
            .filterIsInstance<io.github.yuroyami.kiteplot.scene.PolylineBatch>().single()
        val frames = List(6) { push(); line() }
        assertTrue(frames[0].points === frames[3].points && frames[1].points === frames[4].points, "every third frame reuses a buffer")
        assertTrue(frames[0].points !== frames[1].points && frames[1].points !== frames[2].points, "the scene before stays as it was drawn")
        assertTrue(frames[5].pointCount in 1..frames[5].points.size / 2)
    }
}
