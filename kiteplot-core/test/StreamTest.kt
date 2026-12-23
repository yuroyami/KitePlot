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
        .filter { it.align == io.github.yuroyami.kiteplot.scene.TextAnchor.Horizontal.Center }.map { it.text }

    @Test
    fun aScrollingStreamFollowsTheNewestSampleAndBuildsOnlyWhenTheRingGrows() {
        val ring = ring(10_000)
        val spec = plot { stream(ring, window = 1_000) }
        assertFalse(spec.isEmpty)
        val pipeline = PlotPipeline()
        val first = pipeline.scene(spec, 400f, 300f)
        assertTrue(first.line().pointCount > 50)
        assertTrue("9,000" in first.xLabels() || "9000" in first.xLabels(), "labels ${first.xLabels()}")
        pipeline.scene(spec, 400f, 300f)
        assertEquals(1, pipeline.buildRuns, "no new sample, no new build")
        for (t in 10_000L until 10_500L) ring.append(t, 0f)
        val later = pipeline.scene(spec, 400f, 300f)
        assertEquals(2, pipeline.buildRuns)
        assertTrue(later.xLabels().any { it.replace(",", "").toInt() > 10_000 }, "labels ${later.xLabels()}")
        assertTrue(pipeline.last!!.summary.startsWith("Live line plot."), pipeline.last!!.summary)
    }

    @Test
    fun aSweepDrawsTheNewPartAndTheOldPartAfterTheGap() {
        val ring = ring(2_500)
        val pipeline = PlotPipeline()
        val scene = pipeline.scene(plot { stream(ring, window = 1_000, mode = StreamMode.Sweep) }, 400f, 300f)
        // The window is 2,000 to 3,000: new samples up to 2,500, then a gap, then the old samples from 1,550.
        val line = scene.line()
        assertEquals(2, line.lineCount, "two parts")
        val panel = pipeline.last!!.panel
        val xs = (0 until line.pointCount).map { line.points[it * 2] }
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
        r.update(-1f, 1f, 2_300, animate = false)
        assertEquals(-1.0 to 1.0, r.lo to r.hi, "shrinks after two seconds")
    }

    @Test
    fun theAutoRangeShrinkEasesOverThreeHundredMillisecondsAndGrowsAtOnceMeanwhile() {
        val r = AutoRange()
        r.update(-5f, 5f, 0)
        r.update(-1f, 1f, 100)
        r.update(-1f, 1f, 2_100)
        assertEquals(-5.0 to 5.0, r.lo to r.hi, "the ease starts here")
        assertTrue(r.easing(2_200))
        r.update(-1f, 1f, 2_250)
        assertTrue(r.hi < 5.0 && r.hi > 1.0, "halfway down: ${r.hi}")
        r.update(-1f, 1f, 2_400)
        assertEquals(-1.0 to 1.0, r.lo to r.hi, "done after 300 ms")
        assertTrue(!r.easing(2_400))
        // A new peak during an ease widens the range at once and stops the ease.
        r.update(-5f, 5f, 2_500); r.update(-1f, 1f, 2_600); r.update(-1f, 1f, 4_600); r.update(-1f, 1f, 4_700)
        r.update(-1f, 3f, 4_750)
        assertTrue(r.hi >= 3.0 && !r.easing(4_760), "hi ${r.hi}")
    }

    // A sine with a period of 200 samples rises through 0 at each multiple of 200 and falls at 100 past it.
    private fun center(spec: PlotSpec, live: io.github.yuroyami.kiteplot.pipeline.LiveState): Long {
        val x = io.github.yuroyami.kiteplot.pipeline.Builder.build(spec, io.github.yuroyami.kiteplot.theme.Theme.KiteLight, live).layers[0].x!!.numbers!!
        return ((x[0] + x[1]) / 2).toLong()
    }

    private fun near(expected: Long, actual: Long) = assertTrue(kotlin.math.abs(expected - actual) <= 1, "expected $expected, got $actual")

    @Test
    fun aTriggerCentersTheWindowOnTheLastCrossingAndHonorsTheHoldoff() {
        val ring = TimeSeriesRing(5_000)
        fun fill(until: Long) { for (t in ring.count until until) ring.append(t, sin(2 * kotlin.math.PI * t / 200).toFloat()) }
        fill(3_000)
        val live = io.github.yuroyami.kiteplot.pipeline.LiveState()
        val rising = plot { stream(ring, window = 400, trigger = StreamTrigger(0f)) }
        // The newest sample is 2,999, so the crossing must be at 2,799 or before, to fill the right half.
        near(2_600, center(rising, live))
        fill(3_100)
        near(2_800, center(rising, live))

        val held = io.github.yuroyami.kiteplot.pipeline.LiveState()
        val slow = plot { stream(ring, window = 400, trigger = StreamTrigger(0f, holdoff = 1_000)) }
        near(2_800, center(slow, held))
        fill(3_500)
        near(2_800, center(slow, held))
        // At 4,000 samples the latest usable crossing is 3,600: under 2,800 + 1,000, so the view holds.
        fill(4_000)
        near(2_800, center(slow, held))
        fill(4_300)
        near(4_000, center(slow, held))

        val falling = plot { stream(ring, window = 400, trigger = StreamTrigger(0f, rising = false)) }
        // The newest sample is 4,299, so the last falling crossing at 4,099 or before is 4,100 - 200 = 3,900.
        near(3_900, center(falling, io.github.yuroyami.kiteplot.pipeline.LiveState()))
    }

    @Test
    fun streamBinsSitOnAbsoluteTimeSoScrollingKeepsThem() {
        val a = io.github.yuroyami.kiteplot.mark.StreamBins.align(1_003, 2_003, 100)
        val b = io.github.yuroyami.kiteplot.mark.StreamBins.align(1_010, 2_010, 100)
        assertEquals(10, a.width); assertEquals(1_000, a.from); assertEquals(1_010, b.from)
        // The second frame reuses every bin of the first but one: the same edges, shifted by whole bins.
        val edgesA = (0..a.count).map { a.from + it * a.width }.toSet()
        val edgesB = (0..b.count).map { b.from + it * b.width }.toSet()
        assertTrue(edgesB.count { it in edgesA } >= a.count)
        assertTrue(a.from + a.width * a.count >= 2_003)
        // Negative times floor down, not toward zero.
        assertEquals(-20, io.github.yuroyami.kiteplot.mark.StreamBins.align(-13, 87, 10).from)
    }

    @Test
    fun aSlopeIsAStraightLineAndNotAStair() {
        for (sign in listOf(1f, -1f)) {
            val ring = TimeSeriesRing(4_000, 1)
            for (t in 0L until 4_000L) ring.append(t, floatArrayOf(sign * t), 0)
            val scene = PlotPipeline().scene(plot { stream(ring, window = 3_000) }, 400f, 200f)
            val line = scene.layers.first { it.id == "marks" }.items.filterIsInstance<PolylineBatch>().single()
            // Each step moves as far right and as far up as the one before.
            val p = line.points
            val slopes = (1 until line.pointCount - 2).map { (p[2 * it + 1] - p[2 * it - 1]) / (p[2 * it] - p[2 * it - 2]) }
            assertTrue(slopes.all { it.isFinite() && it * sign < 0 }, "$slopes")
            assertTrue(slopes.maxOf { kotlin.math.abs(it) } < 3 * slopes.minOf { kotlin.math.abs(it) }, "$slopes")
        }
    }
}
