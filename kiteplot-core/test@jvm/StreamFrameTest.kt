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
        val before = beans.getThreadAllocatedBytes(id)
        val frames = 300
        val start = System.nanoTime()
        repeat(frames) { push(); pipeline.scene(spec, 800f, 400f) }
        val ms = (System.nanoTime() - start) / 1e6 / frames
        val bytes = (beans.getThreadAllocatedBytes(id) - before) / frames
        println("live frame of 8 streams: $bytes bytes, $ms ms")
        // Each frame rebuilds the plot today. The ceiling catches growth until the frame path allocates nothing.
        assertTrue(bytes < 512 * 1024, "$bytes bytes per frame")
    }
}
