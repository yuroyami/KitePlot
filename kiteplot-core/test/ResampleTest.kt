/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot

import io.github.yuroyami.kiteplot.pipeline.Builder
import io.github.yuroyami.kiteplot.stat.Aggregate
import io.github.yuroyami.kiteplot.stat.Resample
import io.github.yuroyami.kiteplot.stat.TimeStep
import io.github.yuroyami.kiteplot.theme.Theme
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.minutes
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

@OptIn(ExperimentalTime::class)
class ResampleTest {
    // References from Python datetime in UTC.
    @Test
    fun bucketsStartOnTheStepFromTheEpochOrOnTheCalendarMonth() {
        val t = 1786974425000L // 2026-08-17 13:47:05 UTC
        assertEquals(1786974300000L, Resample.bucketStart(t, TimeStep.of(15.minutes)))
        assertEquals(1786924800000L, Resample.bucketStart(t, TimeStep.of(1.days)))
        assertEquals(1782864000000L, Resample.bucketStart(t, TimeStep.months(3)), "the quarter starts on July 1")
        assertEquals(1767225600000L, Resample.bucketStart(t, TimeStep.years(1)))
        assertEquals(-86400000L, Resample.bucketStart(-68400000L, TimeStep.of(1.days)), "before 1970 the bucket still starts at midnight")
        assertFailsWith<IllegalArgumentException> { TimeStep.months(0) }
    }

    @Test
    fun aResampledLineHasOnePointPerBucketWithItsAggregate() {
        val day = 86_400_000L
        val rows = listOf(0L to 1.0, 3_600_000L to 3.0, day to 10.0, day + 60_000 to Double.NaN, 3 * day to 4.0)
            .map { Instant.fromEpochMilliseconds(it.first) to it.second }
        fun build(how: Aggregate) = Builder.build(plot { resample(rows, x = { it.first }, y = { it.second }, every = TimeStep.of(1.days), using = how) }, Theme.KiteLight).layers.single()
        val mean = build(Aggregate.Mean)
        assertEquals(listOf(0L, day, 3 * day), mean.x!!.epochMillis!!.toList(), "the empty day 2 has no point")
        assertEquals(listOf(2.0, 10.0, 4.0), mean.y!!.numbers!!.toList())
        assertEquals(listOf(2.0, 1.0, 1.0), build(Aggregate.Count).y!!.numbers!!.toList())
        assertEquals(listOf(4.0, 10.0, 4.0), build(Aggregate.Sum).y!!.numbers!!.toList())
        assertFailsWith<IllegalArgumentException> { plot { resample(listOf(1.0 to 2.0), x = { it.first }, y = { it.second }, every = TimeStep.of(1.days)) } }
    }
}
