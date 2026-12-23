/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.scale

import io.github.yuroyami.kiteplot.data.EpochUnit
import io.github.yuroyami.kiteplot.pipeline.MISSING_TIME
import kotlin.time.ExperimentalTime
import kotlin.time.Instant
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.TransitionHandler
import kotlinx.datetime.ExperimentalTransitionHandlerApi
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.number
import kotlinx.datetime.plus
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime

/** A calendar unit of a time tick step. */
public enum class TimeUnit(
    /** The length of one unit in nanoseconds. Months and years use their average length. */
    internal val approxNanos: Long,
) {
    Nanosecond(1L),
    Microsecond(1_000L),
    Millisecond(1_000_000L),
    Second(1_000_000_000L),
    Minute(60_000_000_000L),
    Hour(3_600_000_000_000L),
    Day(86_400_000_000_000L),
    Week(7 * 86_400_000_000_000L),
    Month(2_629_746_000_000_000L),
    Year(31_556_952_000_000_000L),
}

/** The step between time ticks: [count] times [unit]. */
public class TimeStep(public val unit: TimeUnit, public val count: Int) {
    internal val approxNanos: Long get() = unit.approxNanos * count
    override fun equals(other: Any?): Boolean = other is TimeStep && other.unit == unit && other.count == count
    override fun hashCode(): Int = unit.hashCode() * 31 + count
    override fun toString(): String = "$count ${unit.name}"
}

/** Ticks of a time axis: the [step] and the tick values, in the unit of the scale. */
public class TimeTicks(public val step: TimeStep, public val values: LongArray)

/**
 * Picks time ticks on calendar boundaries in the display zone of a [TimeScale].
 *
 * Steps from a minute up follow the wall clock of the zone, so hour ticks stay on whole local hours across a
 * DST change and day ticks stay on local midnight.
 */
// A local time that DST skips moves to the first valid time after it.
@OptIn(ExperimentalTime::class, ExperimentalTransitionHandlerApi::class)
public object TimeTickGenerator {
    private val LADDER: List<TimeStep> = buildList {
        for (n in intArrayOf(1, 2, 5, 10, 20, 50, 100, 200, 500)) add(TimeStep(TimeUnit.Nanosecond, n))
        for (n in intArrayOf(1, 2, 5, 10, 20, 50, 100, 200, 500)) add(TimeStep(TimeUnit.Microsecond, n))
        for (n in intArrayOf(1, 2, 5, 10, 20, 50, 100, 200, 500)) add(TimeStep(TimeUnit.Millisecond, n))
        for (n in intArrayOf(1, 2, 5, 10, 15, 30)) add(TimeStep(TimeUnit.Second, n))
        for (n in intArrayOf(1, 2, 5, 10, 15, 30)) add(TimeStep(TimeUnit.Minute, n))
        for (n in intArrayOf(1, 2, 3, 6, 12)) add(TimeStep(TimeUnit.Hour, n))
        for (n in intArrayOf(1, 2)) add(TimeStep(TimeUnit.Day, n))
        add(TimeStep(TimeUnit.Week, 1))
        for (n in intArrayOf(1, 3, 6)) add(TimeStep(TimeUnit.Month, n))
        for (n in intArrayOf(1, 2, 5, 10, 25, 50, 100)) add(TimeStep(TimeUnit.Year, n))
    }

    // About how many ticks [step] gives. With a calendar, only the sessions have ticks.
    private fun count(scale: TimeScale, step: TimeStep, spanNanos: Double): Double {
        val open = scale.openTime ?: return spanNanos / step.approxNanos
        val openSpan = kotlin.math.abs(open.of(scale.end) - open.of(scale.start)).toDouble()
        return when {
            step.unit < TimeUnit.Day -> openSpan * scale.unit.nanos / step.approxNanos + if (step.unit == TimeUnit.Hour) openSpan / open.session else 0.0
            step.unit == TimeUnit.Day -> openSpan / open.session / step.count
            else -> spanNanos / step.approxNanos
        }
    }

    /** The smallest step that gives at most [maxCount] ticks over [scale]. */
    public fun step(scale: TimeScale, maxCount: Int): TimeStep = step(scale, maxCount, TimeUnit.Nanosecond)

    private fun step(scale: TimeScale, maxCount: Int, smallest: TimeUnit): TimeStep {
        require(maxCount >= 1) { "maxCount must be 1 or more, got $maxCount" }
        val spanNanos = kotlin.math.abs((scale.end - scale.start).toDouble()) * scale.unit.nanos
        for (s in LADDER) {
            if (s.approxNanos < scale.unit.nanos || s.unit < smallest) continue
            if (count(scale, s, spanNanos) <= maxCount) return s
        }
        // Longer than the ladder: a round number of years.
        val years = spanNanos / TimeUnit.Year.approxNanos / maxCount
        var power = 100
        while (true) {
            for (f in intArrayOf(1, 2, 5)) if (f * power >= years) return TimeStep(TimeUnit.Year, f * power)
            power *= 10
        }
    }

    /** The ticks of [scale], at most about [maxCount] of them. */
    public fun ticks(scale: TimeScale, maxCount: Int = 6): TimeTicks = ticks(scale, maxCount, TimeUnit.Nanosecond)

    /** The same, with no step below one [smallest]. */
    internal fun ticks(scale: TimeScale, maxCount: Int, smallest: TimeUnit): TimeTicks {
        val step = step(scale, maxCount, smallest)
        val lo = minOf(scale.start, scale.end)
        val hi = maxOf(scale.start, scale.end)
        val values = when (step.unit) {
            TimeUnit.Nanosecond, TimeUnit.Microsecond, TimeUnit.Millisecond, TimeUnit.Second ->
                fixed(lo, hi, step.approxNanos / scale.unit.nanos)
            else -> calendar(lo, hi, step, scale.unit, scale.zone)
        }
        val open = scale.openTime
        if (open == null) return TimeTicks(step, values)
        // A tick on a closed day goes away. A week, a month or a year that starts on one keeps its tick, at the next session.
        val shown = if (step.unit > TimeUnit.Day) values.toList() else values.filter { open.hasTick(it, step.unit < TimeUnit.Day, step.approxNanos / scale.unit.nanos) }
        return TimeTicks(step, shown.distinctBy { open.of(it) }.toLongArray())
    }

    private fun fixed(lo: Long, hi: Long, step: Long): LongArray {
        val first = Math2.floorDiv(lo + step - 1, step) * step
        val out = ArrayList<Long>()
        var v = first
        while (v <= hi) {
            out += v
            v += step
        }
        return out.toLongArray()
    }

    private fun calendar(lo: Long, hi: Long, step: TimeStep, unit: EpochUnit, zone: TimeZone): LongArray {
        val startDate = toInstant(lo, unit).toLocalDateTime(zone).date.plus(-1, DateTimeUnit.DAY)
        val endDate = toInstant(hi, unit).toLocalDateTime(zone).date.plus(1, DateTimeUnit.DAY)
        val out = HashSet<Long>()
        fun emit(instant: Instant) {
            val v = fromInstant(instant, unit)
            if (v in lo..hi) out += v
        }
        when (step.unit) {
            TimeUnit.Minute, TimeUnit.Hour -> {
                val minutes = if (step.unit == TimeUnit.Hour) step.count * 60 else step.count
                var d = startDate
                while (d <= endDate) {
                    var m = 0
                    while (m < 24 * 60) {
                        emit(LocalDateTime(d.year, d.month.number, d.day, m / 60, m % 60).toInstant(zone, TransitionHandler.FIND_EARLIEST_VALID_TIME))
                        m += minutes
                    }
                    d = d.plus(1, DateTimeUnit.DAY)
                }
            }
            TimeUnit.Day -> {
                var d = startDate
                while (d <= endDate) {
                    if (Math2.floorMod(d.toEpochDays(), step.count.toLong()) == 0L) emit(d.atStartOfDayIn(zone))
                    d = d.plus(1, DateTimeUnit.DAY)
                }
            }
            TimeUnit.Week -> {
                var d = startDate
                while (d.dayOfWeek != DayOfWeek.MONDAY) d = d.plus(1, DateTimeUnit.DAY)
                while (d <= endDate) {
                    emit(d.atStartOfDayIn(zone))
                    d = d.plus(7, DateTimeUnit.DAY)
                }
            }
            TimeUnit.Month -> {
                var d = LocalDate(startDate.year, startDate.month.number, 1)
                while (d <= endDate) {
                    if ((d.month.number - 1) % step.count == 0) emit(d.atStartOfDayIn(zone))
                    d = d.plus(1, DateTimeUnit.MONTH)
                }
            }
            TimeUnit.Year -> {
                var y = startDate.year - Math2.floorMod(startDate.year.toLong(), step.count.toLong()).toInt()
                while (y <= endDate.year) {
                    emit(LocalDate(y, 1, 1).atStartOfDayIn(zone))
                    y += step.count
                }
            }
            else -> error("fixed steps do not use the calendar")
        }
        return out.sorted().toLongArray()
    }

    /** True when there is a time in [times], and each one is the start of a day in [zone]. */
    internal fun areWholeDays(times: LongArray, unit: EpochUnit, zone: TimeZone): Boolean {
        var last = MISSING_TIME
        for (t in times) {
            if (t == MISSING_TIME || t == last) continue
            last = t
            val at = toInstant(t, unit)
            if (at.toLocalDateTime(zone).date.atStartOfDayIn(zone) != at) return false
        }
        return last != MISSING_TIME
    }

    internal fun toInstant(value: Long, unit: EpochUnit): Instant = when (unit) {
        EpochUnit.Days -> Instant.fromEpochSeconds(value * 86_400L)
        else -> {
            val perSecond = 1_000_000_000L / unit.nanos
            Instant.fromEpochSeconds(Math2.floorDiv(value, perSecond), Math2.floorMod(value, perSecond) * unit.nanos)
        }
    }

    internal fun fromInstant(instant: Instant, unit: EpochUnit): Long = when (unit) {
        EpochUnit.Days -> Math2.floorDiv(instant.epochSeconds, 86_400L)
        else -> instant.epochSeconds * (1_000_000_000L / unit.nanos) + instant.nanosecondsOfSecond / unit.nanos
    }
}

internal object Math2 {
    fun floorDiv(a: Long, b: Long): Long {
        val q = a / b
        return if ((a % b != 0L) && ((a < 0) != (b < 0))) q - 1 else q
    }

    fun floorMod(a: Long, b: Long): Long = a - floorDiv(a, b) * b
}
