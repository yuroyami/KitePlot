/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.render.raster

import io.github.yuroyami.kiteplot.ExperimentalKitePlotApi
import io.github.yuroyami.kiteplot.PlotSpec
import io.github.yuroyami.kiteplot.data.Signal
import io.github.yuroyami.kiteplot.line
import io.github.yuroyami.kiteplot.pipeline.PlotPipeline
import io.github.yuroyami.kiteplot.plot
import io.github.yuroyami.kiteplot.signal
import kotlin.math.abs
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalKitePlotApi::class)
class LodRasterTest {
    private val n = 200_000
    private val ys = Random(9).let { rnd -> var acc = 0.0; DoubleArray(n) { acc += rnd.nextDouble(-1.0, 1.0); acc } }
    private val spec = plot { line((0 until n).toList(), x = { it.toDouble() }, y = { ys[it] }) }

    private fun distance(a: Int, b: Int): Int {
        var d = 0
        for (shift in intArrayOf(0, 8, 16, 24)) d = maxOf(d, abs(((a ushr shift) and 0xFF) - ((b ushr shift) and 0xFF)))
        return d
    }

    /**
     * M4 gives identical pixels for one-pixel lines with no antialiasing. A wider antialiased stroke can move an
     * edge by part of a pixel where points were dropped. So the check is: every pixel that differs has a close
     * match within one pixel in the other image, and only a few pixels differ at all. With one M4 column per pixel,
     * 68 pixels had no match. With four per pixel, none do.
     */
    @Test
    fun aReducedLineMatchesTheFullLineWithinOnePixel() = matchesTheFullLine(spec)

    @Test
    fun aSignalMatchesTheFullLineWithinOnePixel() =
        matchesTheFullLine(plot { signal(Signal(FloatArray(n) { ys[it].toFloat() })) { name = "line 1" } })

    private fun matchesTheFullLine(short: PlotSpec) {
        for (scale in listOf(1f, 2f)) {
            val reduced = RasterRenderer.renderToPixelBuffer(PlotPipeline().scene(short, 400f, 250f, pixelScale = scale), scale)
            val full = RasterRenderer.renderToPixelBuffer(PlotPipeline(lodThreshold = Int.MAX_VALUE).scene(spec, 400f, 250f, pixelScale = scale), scale)
            val w = full.width
            val h = full.height
            var differing = 0
            var unmatched = 0
            for (y in 0 until h) for (x in 0 until w) {
                val a = full.argbAt(x, y)
                if (distance(a, reduced.argbAt(x, y)) == 0) continue
                differing++
                var matched = false
                for (dy in -1..1) for (dx in -1..1) {
                    val nx = x + dx
                    val ny = y + dy
                    if (nx in 0 until w && ny in 0 until h && distance(a, reduced.argbAt(nx, ny)) <= MATCH) matched = true
                }
                if (!matched) unmatched++
            }
            println("pixel scale $scale: $differing of ${w * h} pixels differ, $unmatched with no match within one pixel")
            assertEquals(0, unmatched, "pixels with no match within one pixel at scale $scale")
            assertTrue(differing < w * h / 20, "$differing of ${w * h} pixels differ at scale $scale")
        }
    }

    private companion object {
        const val MATCH = 48
    }

    @Test
    fun aMillionPointSceneStaysWithinTheFrameBudget() {
        val big = 1_000_000
        val values = Random(3).let { rnd -> var acc = 0.0; DoubleArray(big) { acc += rnd.nextDouble(-1.0, 1.0); acc } }
        val bigSpec = plot { line((0 until big).toList(), x = { it.toDouble() }, y = { values[it] }) }
        val pipeline = PlotPipeline()
        pipeline.scene(bigSpec, 800f, 400f)
        // A size change runs layout and scene again but not the build, like a frame of a resize.
        val threads = java.lang.management.ManagementFactory.getThreadMXBean()
        val times = (1..20).map { i ->
            // The CPU time of this thread, so other work on the machine does not count.
            val t0 = threads.currentThreadCpuTime
            pipeline.scene(bigSpec, 800f + i, 400f)
            (threads.currentThreadCpuTime - t0) / 1e6
        }.sorted()
        println("scene of one million points: median ${times[10]} ms, best ${times[0]} ms")
        assertTrue(times[10] < 50.0, "median ${times[10]} ms")
    }
}
