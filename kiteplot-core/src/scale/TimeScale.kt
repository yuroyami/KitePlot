/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.scale

import io.github.yuroyami.kiteplot.data.EpochUnit
import kotlin.math.roundToLong
import kotlinx.datetime.TimeZone

/**
 * Maps points in time, as counts of [unit] since the epoch, to the range 0 to 1.
 *
 * The scale subtracts [start] as a [Long] before it converts to [Double], so a zoom into nanoseconds stays exact.
 * Ticks and labels use [zone]. For civil date-times with no time zone, store the wall-clock time as if it were
 * UTC and use [TimeZone.UTC]: the axis then has no DST gaps.
 */
public class TimeScale(
    public val start: Long,
    public val end: Long,
    public val unit: EpochUnit = EpochUnit.Milliseconds,
    public val zone: TimeZone = TimeZone.UTC,
) {
    init {
        require(start != end) { "a time scale needs two different ends, got $start twice" }
    }

    private val span: Double = (end - start).toDouble()

    /** Maps [epoch] to the range 0 to 1. */
    public fun map(epoch: Long): Double = (epoch - start).toDouble() / span

    /** Maps a position in the range 0 to 1 back to a point in time. */
    public fun invert(position: Double): Long = start + (position * span).roundToLong()

    /** The scale cut to the positions from [from] to [to], and never narrower than one [unit]. */
    internal fun window(from: Double, to: Double): TimeScale {
        val a = invert(from)
        val b = invert(to)
        return withDomain(a, if (a != b) b else if (end > start) a + 1 else a - 1)
    }

    /** The same scale with new ends, for example after a zoom. */
    public fun withDomain(start: Long, end: Long): TimeScale = TimeScale(start, end, unit, zone)

    override fun equals(other: Any?): Boolean =
        other is TimeScale && other.start == start && other.end == end && other.unit == unit && other.zone == zone

    override fun hashCode(): Int = ((start.hashCode() * 31 + end.hashCode()) * 31 + unit.hashCode()) * 31 + zone.hashCode()
    override fun toString(): String = "TimeScale($start..$end ${unit.name} in $zone)"

    public companion object {
        /**
         * The domain for points in time from [min] to [max]. When they are equal, it spans one minute on each
         * side.
         */
        public fun around(min: Long, max: Long, unit: EpochUnit = EpochUnit.Milliseconds, zone: TimeZone = TimeZone.UTC): TimeScale {
            if (min != max) return TimeScale(min, max, unit, zone)
            val minute = 60_000_000_000L / unit.nanos
            return TimeScale(min - minute, max + minute, unit, zone)
        }
    }
}
