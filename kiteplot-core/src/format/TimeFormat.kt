/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.format

import io.github.yuroyami.kiteplot.scale.TimeScale
import io.github.yuroyami.kiteplot.scale.TimeTickGenerator
import io.github.yuroyami.kiteplot.scale.TimeTicks
import io.github.yuroyami.kiteplot.scale.TimeUnit
import kotlin.time.ExperimentalTime
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.number
import kotlinx.datetime.toLocalDateTime

/** Month names for time labels. */
public class CalendarNames(
    /** Short month names, January first. */
    public val shortMonths: List<String>,
) {
    init {
        require(shortMonths.size == 12) { "there must be 12 month names, got ${shortMonths.size}" }
    }

    public companion object {
        public val English: CalendarNames =
            CalendarNames(listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"))
    }
}

/**
 * The labels of a time axis.
 *
 * Each label shows the part of the time that changes at that tick: "14" between day ticks, "Apr" at the first
 * of a month, "2026" at the first of a year. When the first tick of a month is on a later day, it reads "Apr 6",
 * so the days after it are clear. [context] holds the larger part that all ticks share, for example
 * "Apr 2026", or null when the ticks share nothing larger.
 */
public class TimeLabels(public val labels: List<String>, public val context: String?)

/** Writes the labels of a time axis in the display zone of its scale, with a 24-hour clock. */
@OptIn(ExperimentalTime::class)
public object TimeFormat {
    /** The labels of [ticks] on [scale]. */
    public fun labels(ticks: TimeTicks, scale: TimeScale, names: CalendarNames = CalendarNames.English): TimeLabels {
        val times = ticks.values.map { TimeTickGenerator.toInstant(it, scale.unit).toLocalDateTime(scale.zone) }
        val unit = ticks.step.unit
        val fractionDigits = when (unit) {
            TimeUnit.Millisecond -> 3
            TimeUnit.Microsecond -> 6
            TimeUnit.Nanosecond -> 9
            else -> 0
        }
        val labels = times.mapIndexed { i, t -> label(t, times.getOrNull(i - 1), unit, fractionDigits, names) }
        // A year that already stands under the first tick needs no second place.
        return TimeLabels(trimFractions(labels, unit), context(times, unit, names).takeIf { it !in labels })
    }

    private fun label(t: LocalDateTime, before: LocalDateTime?, unit: TimeUnit, fractionDigits: Int, names: CalendarNames): String {
        val month = names.shortMonths[t.month.number - 1]
        val newYear = t.month.number == 1 && t.day == 1 && t.hour == 0 && t.minute == 0
        val newMonth = t.day == 1 && t.hour == 0 && t.minute == 0
        val midnight = t.hour == 0 && t.minute == 0 && t.second == 0 && t.nanosecond == 0
        // Some days have no midnight, because the clock moves forward then.
        val day = if (before != null && before.date != t.date) "$month ${t.day} " else ""
        return when (unit) {
            TimeUnit.Year -> t.year.toString()
            TimeUnit.Month -> if (t.month.number == 1) t.year.toString() else month
            TimeUnit.Week, TimeUnit.Day -> when {
                newYear -> t.year.toString()
                newMonth -> month
                before != null && before.year != t.year -> "$month ${t.day}, ${t.year}"
                before != null && before.month != t.month -> "$month ${t.day}"
                else -> t.day.toString()
            }
            TimeUnit.Hour, TimeUnit.Minute -> if (midnight) "$month ${t.day}" else day + hm(t)
            TimeUnit.Second -> if (midnight) "$month ${t.day}" else day + hm(t) + ":" + two(t.second)
            TimeUnit.Millisecond, TimeUnit.Microsecond, TimeUnit.Nanosecond ->
                if (t.second == 0 && t.nanosecond == 0) hm(t)
                else two(t.second) + "." + t.nanosecond.toString().padStart(9, '0').take(fractionDigits)
        }
    }

    // Drop trailing zeros that every fractional label shares, so 100 ms ticks read "30.1", not "30.100".
    private fun trimFractions(labels: List<String>, unit: TimeUnit): List<String> {
        if (unit != TimeUnit.Millisecond && unit != TimeUnit.Microsecond && unit != TimeUnit.Nanosecond) return labels
        val fractional = labels.filter { '.' in it }
        if (fractional.isEmpty()) return labels
        var drop = 0
        while (fractional.all { it.length - drop - 1 > it.indexOf('.') + 1 && it[it.length - 1 - drop] == '0' }) drop++
        return labels.map { if ('.' in it) it.dropLast(drop) else it }
    }

    private fun context(times: List<LocalDateTime>, unit: TimeUnit, names: CalendarNames): String? {
        if (times.isEmpty()) return null
        val first = times.first()
        val sameYear = times.all { it.year == first.year }
        val sameMonth = sameYear && times.all { it.month == first.month }
        val sameDay = sameMonth && times.all { it.day == first.day }
        val sameMinute = sameDay && times.all { it.hour == first.hour && it.minute == first.minute }
        val month = names.shortMonths[first.month.number - 1]
        val date = "$month ${first.day}, ${first.year}"
        return when (unit) {
            TimeUnit.Year -> null
            TimeUnit.Month -> if (sameYear) first.year.toString() else null
            TimeUnit.Week, TimeUnit.Day -> when {
                sameMonth -> "$month ${first.year}"
                sameYear -> first.year.toString()
                else -> null
            }
            TimeUnit.Hour, TimeUnit.Minute, TimeUnit.Second -> when {
                sameDay -> date
                sameMonth -> "$month ${first.year}"
                sameYear -> first.year.toString()
                else -> null
            }
            TimeUnit.Millisecond, TimeUnit.Microsecond, TimeUnit.Nanosecond -> when {
                sameMinute -> "$date ${hm(first)}"
                sameDay -> date
                else -> null
            }
        }
    }

    private fun hm(t: LocalDateTime): String = two(t.hour) + ":" + two(t.minute)
    private fun two(n: Int): String = n.toString().padStart(2, '0')
}
