/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.stat

import kotlinx.datetime.offsetIn
import kotlin.time.Duration
import kotlin.time.ExperimentalTime
import kotlin.time.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.Month
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.number
import kotlinx.datetime.toLocalDateTime

/** The width of one time bucket for `resample`. */
public sealed class TimeStep {
    /** Buckets of one fixed [duration], on multiples of it from 1970-01-01 in the time zone of the x axis. */
    public class Fixed internal constructor(public val duration: Duration) : TimeStep() {
        override fun equals(other: Any?): Boolean = other is Fixed && other.duration == duration
        override fun hashCode(): Int = duration.hashCode()
    }

    /** Buckets of [count] calendar months in the time zone of the x axis. 3 gives quarters and 12 gives years. */
    public class Months internal constructor(public val count: Int) : TimeStep() {
        override fun equals(other: Any?): Boolean = other is Months && other.count == count
        override fun hashCode(): Int = count
    }

    public companion object {
        /** Buckets of one fixed [duration], such as 15 minutes or 1 day. */
        public fun of(duration: Duration): TimeStep {
            require(duration.isPositive() && duration.isFinite()) { "the duration must be positive, got $duration" }
            return Fixed(duration)
        }

        /** Buckets of [count] calendar months. */
        public fun months(count: Int = 1): TimeStep {
            require(count >= 1) { "count must be 1 or more, got $count" }
            return Months(count)
        }

        /** Buckets of [count] calendar years. */
        public fun years(count: Int = 1): TimeStep = months(12 * count)
    }
}

/** How the values of one bucket become one value. */
public enum class Aggregate { Mean, Sum, Count, Min, Max, First, Last }

/** Time buckets and the aggregate of each. */
public object Resample {
    /**
     * The start, in epoch milliseconds, of the bucket of [step] that holds [millis]. Months, and steps of whole
     * days, start at local midnight in [zone]. Shorter steps start on multiples of the step in local time.
     */
    @OptIn(ExperimentalTime::class)
    public fun bucketStart(millis: Long, step: TimeStep, zone: TimeZone = TimeZone.UTC): Long {
        val instant = Instant.fromEpochMilliseconds(millis)
        return when (step) {
            is TimeStep.Fixed -> {
                val width = step.duration.inWholeMilliseconds.coerceAtLeast(1)
                if (width % DAY == 0L) {
                    val days = width / DAY
                    val date = instant.toLocalDateTime(zone).date.toEpochDays()
                    LocalDate.fromEpochDays(date.floorDiv(days) * days).atStartOfDayIn(zone).toEpochMilliseconds()
                } else {
                    val offset = instant.offsetIn(zone).totalSeconds * 1000L
                    (millis + offset).floorDiv(width) * width - offset
                }
            }
            is TimeStep.Months -> {
                val d = instant.toLocalDateTime(zone).date
                val start = (d.year * 12 + (d.month.number - 1)).floorDiv(step.count) * step.count
                LocalDate(start.floorDiv(12), Month(start.mod(12) + 1), 1).atStartOfDayIn(zone).toEpochMilliseconds()
            }
        }
    }

    private const val DAY = 86_400_000L

    /** The aggregate of [values] in row order. NaN values are left out, and an empty bucket is NaN, or 0 for a count. */
    public fun aggregate(values: DoubleArray, how: Aggregate): Double {
        val v = values.filter { it.isFinite() }
        if (how == Aggregate.Count) return v.size.toDouble()
        if (v.isEmpty()) return Double.NaN
        return when (how) {
            Aggregate.Mean -> v.sum() / v.size
            Aggregate.Sum -> v.sum()
            Aggregate.Min -> v.min()
            Aggregate.Max -> v.max()
            Aggregate.First -> v.first()
            Aggregate.Last -> v.last()
            Aggregate.Count -> v.size.toDouble()
        }
    }
}
