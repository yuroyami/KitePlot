/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot

import io.github.yuroyami.kiteplot.pipeline.PlotPipeline
import java.lang.management.ManagementFactory
import kotlin.math.cos
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertTrue

class GridSpeedTest {
    @Test
    fun aMillionCellGridBuildsFast() {
        val threads = ManagementFactory.getThreadMXBean()
        val spec = plot { raster(ValueGrid.of(1000, 1000) { c, r -> sin(c / 30.0) * cos(r / 40.0) }) }
        // The CPU time of this thread, so other work on the machine does not count. The best of three skips the JIT warm-up.
        val ms = (0 until 3).minOf {
            val start = threads.currentThreadCpuTime
            PlotPipeline().scene(spec, 800f, 600f)
            (threads.currentThreadCpuTime - start) / 1e6
        }
        println("scene of a 1000 x 1000 raster: $ms ms of CPU time")
        assertTrue(ms < 500.0, "took $ms ms")
    }
}
