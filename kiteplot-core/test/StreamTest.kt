/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot

import io.github.yuroyami.kiteplot.data.stream.TimeSeriesRing
import io.github.yuroyami.kiteplot.pipeline.AutoRange
import io.github.yuroyami.kiteplot.pipeline.PlotPipeline
import io.github.yuroyami.kiteplot.scene.PolylineBatch
import io.github.yuroyami.kiteplot.scene.Scene
import io.github.yuroyami.kiteplot.scene.TextRun
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalKitePlotApi::class)
class StreamTest {
    private fun ring(until: Long): TimeSeriesRing = TimeSeriesRing(20_000).also { r -> for (t in 0L until until) r.append(t, sin(t / 50.0).toFloat()) }

    private fun Scene.line(): PolylineBatch = layers.first { it.id == "marks" }.items.filterIsInstance<PolylineBatch>().single()

    private fun Scene.xLabels(): List<String> = layers.first { it.id == "text" }.items.filterIsInstance<TextRun>()
        .filter { it.anchor == io.github.yuroyami.kiteplot.scene.TextAnchor.TopCenter }.map { it.text }

    @Test
    fun aScrollingStreamFollowsTheNewestSampleAndBuildsOnlyWhenTheRingGrows() {
        val ring = ring(10_000)
        val spec = plot { stream(ring, window = 1_000) }
        assertFalse(spec.isEmpty)
        val pipeline = PlotPipeline()
        val first = pipeline.scene(spec, 400f, 300f)
        assertTrue(first.line().points.size > 100)
        assertTrue("9,000" in first.xLabels() || "9000" in first.xLabels(), "labels ${first.xLabels()}")
        pipeline.scene(spec, 400f, 300f)
        assertEquals(1, pipeline.buildRuns, "no new sample, no new build")
        for (t in 10_000L until 10_500L) ring.append(t, 0f)
        val later = pipeline.scene(spec, 400f, 300f)
        assertEquals(2, pipeline.buildRuns)
        assertTrue(later.xLabels().any { it.replace(",", "").toInt() > 10_000 }, "labels ${later.xLabels()}")
        assertTrue(pipeline.summary().startsWith("Live line plot."), pipeline.summary())
    }

    @Test
    fun aSweepDrawsTheNewPartAndTheOldPartAfterTheGap() {
        val ring = ring(2_500)
        val pipeline = PlotPipeline()
        val scene = pipeline.scene(plot { stream(ring, window = 1_000, mode = StreamMode.Sweep) }, 400f, 300f)
        // The window is 2,000 to 3,000: new samples up to 2,500, then a gap, then the old samples from 1,550.
        val line = scene.line()
        assertEquals(2, line.starts.size, "two parts")
        val panel = pipeline.panel!!
        val xs = (0 until line.points.size / 2).map { line.points[it * 2] }
        val split = line.starts[1]
        // The old part comes first in time, so it is the first line.
        assertTrue(xs.take(split).min() > panel.left + panel.width * 0.53f, "old part starts after the gap")
        assertTrue(xs.drop(split).max() < panel.left + panel.width * 0.51f, "new part ends near the middle")
    }

    @Test
    fun aPauseHoldsTheWindowWhileTheRingFills() {
        val ring = ring(10_000)
        val spec = plot { stream(ring, window = 1_000) }
        val pipeline = PlotPipeline()
        pipeline.streamPausedAt = 5_000
        val paused = pipeline.scene(spec, 400f, 300f)
        assertTrue(paused.xLabels().all { it.replace(",", "").toInt() <= 5_000 }, "labels ${paused.xLabels()}")
        for (t in 10_000L until 10_100L) ring.append(t, 0f)
        assertEquals(paused.xLabels(), pipeline.scene(spec, 400f, 300f).xLabels())
    }

    @Test
    fun theAutoRangeGrowsAtOnceAndShrinksOnlyAfterTwoSeconds() {
        val r = AutoRange()
        r.update(-1f, 1f, 0)
        r.update(-5f, 5f, 100)
        assertEquals(-5.0 to 5.0, r.lo to r.hi, "grows at once")
        r.update(-1f, 1f, 200)
        r.update(-1f, 1f, 2_100)
        assertEquals(-5.0 to 5.0, r.lo to r.hi, "still small for under two seconds")
        r.update(-1f, 1f, 2_300)
        assertEquals(-1.0 to 1.0, r.lo to r.hi, "shrinks after two seconds")
    }
}
