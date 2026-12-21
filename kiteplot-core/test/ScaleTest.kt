/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot

import io.github.yuroyami.kiteplot.data.DoubleColumn
import io.github.yuroyami.kiteplot.data.EpochUnit
import io.github.yuroyami.kiteplot.scale.AxisBreaks
import io.github.yuroyami.kiteplot.scale.BandScale
import io.github.yuroyami.kiteplot.scale.ContinuousScale
import io.github.yuroyami.kiteplot.scale.DomainBuilder
import io.github.yuroyami.kiteplot.scale.DomainPolicy
import io.github.yuroyami.kiteplot.scale.Interval
import io.github.yuroyami.kiteplot.scale.ScaleTransform
import io.github.yuroyami.kiteplot.scale.TimeScale
import kotlin.math.abs
import kotlin.math.max
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ScaleTest {
    private val random = Random(7)

    private fun close(expected: Double, actual: Double, relative: Double = 1e-12) {
        assertTrue(abs(expected - actual) <= relative * max(1.0, abs(expected)), "expected $expected, got $actual")
    }

    @Test
    fun everyTransformRoundTripsAndStaysMonotonic() {
        val cases = listOf(
            ScaleTransform.Linear to (-1e6..1e6),
            ScaleTransform.log() to (1e-3..1e9),
            ScaleTransform.log(2.0) to (1e-3..1e9),
            ScaleTransform.symlog(1.0) to (-1e6..1e6),
            ScaleTransform.Sqrt to (0.0..1e6),
            ScaleTransform.power(3.0) to (-100.0..100.0),
            ScaleTransform.asinh(1.0) to (-1e6..1e6),
            ScaleTransform.Logit to (0.001..0.999),
        )
        for ((t, range) in cases) {
            repeat(500) {
                val a = random.nextDouble(range.start, range.endInclusive)
                val b = random.nextDouble(range.start, range.endInclusive)
                if (a == b) return@repeat
                val scale = ContinuousScale(t, Interval(minOf(a, b), maxOf(a, b)))
                val v = random.nextDouble(minOf(a, b), maxOf(a, b))
                close(v, scale.invert(scale.map(v)), 1e-9)
                val w = random.nextDouble(minOf(a, b), maxOf(a, b))
                if (v < w) assertTrue(scale.map(v) <= scale.map(w), "${t.name} is not monotonic at $v and $w")
            }
        }
    }

    @Test
    fun aLogScaleRejectsZeroAndCountsIt() {
        val b = DomainBuilder(ScaleTransform.log())
        b.add(DoubleColumn(doubleArrayOf(0.0, -3.0, 10.0, 1000.0, Double.NaN)))
        val r = b.build()
        assertEquals(2, r.rejectedCount)
        assertEquals(1, r.missingCount)
        close(10.0, r.domain.start)
        close(1000.0, r.domain.end)
    }

    @Test
    fun degenerateDomainsAlwaysGiveAUsableRange() {
        assertEquals(Interval(0.0, 1.0), DomainBuilder().build().domain)
        assertEquals(Interval(-1.0, 1.0), DomainBuilder().apply { add(0.0) }.build().domain)
        val big = DomainBuilder().apply { add(500.0); add(500.0) }.build().domain
        assertEquals(Interval(450.0, 550.0), big)
        val allBad = DomainBuilder().apply { add(Double.NaN); add(Double.POSITIVE_INFINITY) }.build()
        assertEquals(Interval(0.0, 1.0), allBad.domain)
        assertEquals(2, allBad.missingCount)
        val log = DomainBuilder(ScaleTransform.log()).build().domain
        close(1.0, log.start)
        close(10.0, log.end)
    }

    @Test
    fun barsIncludeZeroAndRoundTheEnd() {
        val d = DomainBuilder().apply { add(3.0); add(87.0) }.build(DomainPolicy.Bars).domain
        assertEquals(0.0, d.start)
        assertEquals(100.0, d.end)
    }

    @Test
    fun pointsGetFivePercentPadding() {
        val d = DomainBuilder().apply { add(0.0); add(100.0) }.build(DomainPolicy.Points).domain
        close(-5.0, d.start)
        close(105.0, d.end)
    }

    @Test
    fun zoomKeepsTheFocusInPlace() {
        val s = ContinuousScale(ScaleTransform.Linear, Interval(0.0, 100.0))
        val z = s.zoomed(4.0, focus = 0.25)
        close(25.0, z.invert(0.25))
        close(25.0, z.domain.span)
        val log = ContinuousScale(ScaleTransform.log(), Interval(1.0, 1e6)).zoomed(2.0)
        close(1e3, log.invert(0.5), 1e-9)
        val panned = s.panned(0.1)
        close(10.0, panned.domain.start)
    }

    @Test
    fun axisBreaksSkipTheGap() {
        val t = AxisBreaks(listOf(Interval(10.0, 90.0)))
        assertEquals(5.0, t.forward(5.0))
        assertTrue(t.forward(50.0).isNaN())
        assertEquals(15.0, t.forward(95.0))
        assertEquals(95.0, t.inverse(15.0))
    }

    @Test
    fun bandsSplitTheRange() {
        val b = BandScale(listOf("a", "b", "c", "d"), paddingInner = 0.2, paddingOuter = 0.1)
        close(1.0 / 4.0, b.step)
        close(0.2, b.bandwidth)
        close(b.start(0) + b.step, b.start(1))
        // The bands sit in the middle of the range.
        close(1.0 - (b.start(3) + b.bandwidth), b.start(0))
        assertEquals(2, b.invert(b.center(2)))
        assertTrue(b.start("zzz").isNaN())
        val p = BandScale.points(listOf("x", "y", "z"))
        assertEquals(0.0, p.bandwidth)
        assertEquals(1, p.invert(p.center(1) + p.step * 0.4))
    }

    @Test
    fun aTimeScaleStaysExactForNanoseconds() {
        // 2026-01-01T00:00Z in nanoseconds, zoomed to a one microsecond window.
        val start = 1_767_225_600_000_000_000L
        val s = TimeScale(start, start + 1_000L, EpochUnit.Nanoseconds)
        for (i in 0..1000) close(i / 1000.0, s.map(start + i))
        assertEquals(start + 500L, s.invert(0.5))
    }

    @Test
    fun aSinglePointInTimeSpansTwoMinutes() {
        val s = TimeScale.around(1_000_000L, 1_000_000L)
        assertEquals(120_000L, s.end - s.start)
    }
}
