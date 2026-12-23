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

/**
 * Month names and the order of a date, for time labels.
 *
 * In a pattern, `d` is the day, `M` the month as a number, `MMM` its short name and `y` the year. Two letters, as in `dd`, write a
 * number with two digits. `LLL` is the name of a month that stands without a day. Text between single quotes stays as it is: `d 'de' MMM`.
 */
public class CalendarNames(
    /** Short month names, January first. */
    public val shortMonths: List<String>,
    /** A day of a year: `Apr 6`. */
    public val monthDay: String = "MMM d",
    /** A month of a year: `Apr 2026`. */
    public val monthYear: String = "MMM y",
    /** A whole date: `Apr 6, 2026`. */
    public val date: String = "MMM d, y",
    /** The short names for a month with no day next to it. Russian writes `9 мая` but `май 2026`. */
    public val standaloneMonths: List<String> = shortMonths,
) {
    init {
        require(standaloneMonths.size == 12) { "there must be 12 standalone month names, got ${standaloneMonths.size}" }
        require(shortMonths.size == 12) { "there must be 12 month names, got ${shortMonths.size}" }
    }

    /** Writes [t] with [pattern]. A letter with no meaning here, such as the one of an era, writes nothing. */
    internal fun write(pattern: String, t: LocalDateTime): String {
        val out = StringBuilder()
        var i = 0
        while (i < pattern.length) {
            val c = pattern[i]
            if (c == '\'') {
                // Two quotes in a row are one quote, inside of quoted text and outside of it.
                if (pattern.getOrNull(i + 1) == '\'') { out.append('\''); i += 2; continue }
                i++
                while (i < pattern.length) {
                    if (pattern[i] != '\'') out.append(pattern[i++])
                    else if (pattern.getOrNull(i + 1) == '\'') { out.append('\''); i += 2 }
                    else break
                }
                i++
                continue
            }
            var n = 1
            while (i + n < pattern.length && pattern[i + n] == c) n++
            when (c) {
                'd' -> out.append(t.day.toString().padStart(minOf(n, 2), '0'))
                'M', 'L' -> if (n >= 3) out.append((if (c == 'L') standaloneMonths else shortMonths)[t.month.number - 1]) else out.append(t.month.number.toString().padStart(n, '0'))
                'y', 'u' -> out.append(if (n == 2) (t.year % 100).toString().padStart(2, '0') else t.year.toString())
                in 'a'..'z', in 'A'..'Z' -> Unit
                else -> repeat(n) { out.append(c) }
            }
            i += n
        }
        return out.toString().trim()
    }

    override fun equals(other: Any?): Boolean = other is CalendarNames && other.shortMonths == shortMonths && other.monthDay == monthDay &&
        other.monthYear == monthYear && other.date == date && other.standaloneMonths == standaloneMonths

    override fun hashCode(): Int = shortMonths.hashCode() * 31 + date.hashCode()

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
    public fun labels(ticks: TimeTicks, scale: TimeScale, locale: PlotLocale = PlotLocale.English): TimeLabels {
        val names = locale.calendar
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
        val isFraction = fractionDigits > 0
        return TimeLabels(
            trimFractions(labels, unit).map { inDigits(if (isFraction) it.replace(".", locale.numbers.decimal) else it, locale.numbers) },
            context(times, unit, names).takeIf { it !in labels }?.let { inDigits(it, locale.numbers) },
        )
    }

    /** One time on its own, as a tooltip shows it: `Apr 6, 2026`, with the clock time after it when [t] is not midnight. */
    internal fun dateTime(t: LocalDateTime, locale: PlotLocale): String {
        val date = locale.calendar.write(locale.calendar.date, t)
        if (t.hour == 0 && t.minute == 0 && t.second == 0 && t.nanosecond == 0) return inDigits(date, locale.numbers)
        val fraction = if (t.nanosecond == 0) "" else locale.numbers.decimal + t.nanosecond.toString().padStart(9, '0').trimEnd('0')
        val seconds = if (t.second == 0 && t.nanosecond == 0) "" else ":" + two(t.second) + fraction
        return inDigits("$date ${hm(t)}$seconds", locale.numbers)
    }

    private fun inDigits(text: String, symbols: NumberSymbols): String =
        if (symbols.digits == "0123456789") text else buildString { for (c in text) append(if (c in '0'..'9') symbols.digits[c - '0'] else c) }

    private fun label(t: LocalDateTime, before: LocalDateTime?, unit: TimeUnit, fractionDigits: Int, names: CalendarNames): String {
        val month = names.standaloneMonths[t.month.number - 1]
        val newYear = t.month.number == 1 && t.day == 1 && t.hour == 0 && t.minute == 0
        val newMonth = t.day == 1 && t.hour == 0 && t.minute == 0
        val midnight = t.hour == 0 && t.minute == 0 && t.second == 0 && t.nanosecond == 0
        // Some days have no midnight, because the clock moves forward then.
        val monthDay = names.write(names.monthDay, t)
        val day = if (before != null && before.date != t.date) "$monthDay " else ""
        return when (unit) {
            TimeUnit.Year -> t.year.toString()
            TimeUnit.Month -> if (t.month.number == 1) t.year.toString() else month
            TimeUnit.Week, TimeUnit.Day -> when {
                newYear -> t.year.toString()
                newMonth -> month
                before != null && before.year != t.year -> names.write(names.date, t)
                before != null && before.month != t.month -> monthDay
                else -> t.day.toString()
            }
            TimeUnit.Hour, TimeUnit.Minute -> if (midnight) monthDay else day + hm(t)
            TimeUnit.Second -> if (midnight) monthDay else day + hm(t) + ":" + two(t.second)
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
        val monthYear = names.write(names.monthYear, first)
        val date = names.write(names.date, first)
        return when (unit) {
            TimeUnit.Year -> null
            TimeUnit.Month -> if (sameYear) first.year.toString() else null
            TimeUnit.Week, TimeUnit.Day -> when {
                sameMonth -> monthYear
                sameYear -> first.year.toString()
                else -> null
            }
            TimeUnit.Hour, TimeUnit.Minute, TimeUnit.Second -> when {
                sameDay -> date
                sameMonth -> monthYear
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
