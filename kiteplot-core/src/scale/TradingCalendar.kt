/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.scale

import io.github.yuroyami.kiteplot.data.EpochUnit
import kotlin.time.ExperimentalTime
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.isoDayNumber
import kotlinx.datetime.offsetIn

/**
 * The hours when a market is open. A time axis with a calendar has no room for the closed hours, so a price chart has no
 * gaps at weekends.
 *
 * @property days the days of the week with a session. The default is Monday to Friday.
 * @property open the local time when a session starts, or null for midnight.
 * @property close the local time when a session ends, or null for midnight.
 * @property holidays dates without a session.
 */
public class TradingCalendar(
    public val days: Set<DayOfWeek> = DayOfWeek.entries.filter { it.isoDayNumber <= 5 }.toSet(),
    public val open: LocalTime? = null,
    public val close: LocalTime? = null,
    public val holidays: Set<LocalDate> = emptySet(),
) {
    init {
        require(days.isNotEmpty()) { "a trading calendar needs one day of the week or more" }
        require(open == null || close == null || open < close) { "a session must open before it closes, got $open to $close" }
    }

    override fun equals(other: Any?): Boolean =
        other is TradingCalendar && other.days == days && other.open == open && other.close == close && other.holidays == holidays

    override fun hashCode(): Int = ((days.hashCode() * 31 + open.hashCode()) * 31 + close.hashCode()) * 31 + holidays.hashCode()
    override fun toString(): String = "TradingCalendar(${days.sorted().joinToString { it.name.take(3) }}, ${open ?: "0:00"} to ${close ?: "24:00"}, ${holidays.size} holidays)"
}

/** Counts the open time of a [calendar] in [unit]. It uses formulas, so a time far away costs the same as a near one. */
@OptIn(ExperimentalTime::class)
internal class OpenTime(calendar: TradingCalendar, private val unit: EpochUnit, private val zone: TimeZone) {
    private val perDay = EpochUnit.Days.nanos / unit.nanos

    // A date has no time of day, so a session is then the whole day.
    private val opens = if (unit == EpochUnit.Days) 0L else (calendar.open?.toNanosecondOfDay() ?: 0L) / unit.nanos
    private val closes = if (unit == EpochUnit.Days) 1L else (calendar.close?.toNanosecondOfDay() ?: EpochUnit.Days.nanos) / unit.nanos

    /** The length of a session. */
    val session: Long = (closes - opens).coerceAtLeast(1)

    // Day 0 is a Thursday. before[k] counts the open days in the first k days of a week that starts on it.
    private val isOpen = BooleanArray(7) { k -> calendar.days.any { it.isoDayNumber == (k + 3) % 7 + 1 } }
    private val before = IntArray(8).also { for (k in 0 until 7) it[k + 1] = it[k] + if (isOpen[k]) 1 else 0 }
    private val holidays = calendar.holidays.map { it.toEpochDays() }.filter { isOpen[it.mod(7)] }.sorted().toLongArray()

    private fun holidaysBefore(day: Long): Int {
        var lo = 0
        var hi = holidays.size
        while (lo < hi) { val mid = (lo + hi) ushr 1; if (holidays[mid] < day) lo = mid + 1 else hi = mid }
        return lo
    }

    private fun sessionsBefore(day: Long): Long = day.floorDiv(7) * before[7] + before[day.mod(7)] - holidaysBefore(day)

    private fun isOpenDay(day: Long): Boolean = isOpen[day.mod(7)] && holidaysBefore(day + 1) == holidaysBefore(day)

    private fun offset(time: Long): Long =
        if (unit == EpochUnit.Days || zone == TimeZone.UTC) 0 else TimeTickGenerator.toInstant(time, unit).offsetIn(zone).totalSeconds * (1_000_000_000L / unit.nanos)

    /** The open time from a fixed start to [time]. It does not grow while the market is closed. */
    fun of(time: Long): Long {
        val local = time + offset(time)
        val day = local.floorDiv(perDay)
        val inside = if (isOpenDay(day)) (local.mod(perDay) - opens).coerceIn(0, session) else 0
        return sessionsBefore(day) * session + inside
    }

    /** The time with this much open time before it. At the edge of a session it is the start of the next one. */
    fun timeAt(open: Long): Long {
        val sessions = open.floorDiv(session)
        // The last day with this many sessions before it is the open one.
        var lo = sessions.floorDiv(before[7]) * 7 - 7
        var hi = lo + 21 + 7L * holidays.size
        while (lo < hi) { val mid = (lo + hi + 1).floorDiv(2L); if (sessionsBefore(mid) <= sessions) lo = mid else hi = mid - 1 }
        val local = lo * perDay + opens + open.mod(session)
        val guess = local - offset(local)
        return local - offset(guess)
    }

    /** True when a tick at [time] says something: it is in a session, or it is the midnight before one. */
    fun hasTick(time: Long, isWithinDay: Boolean, step: Long): Boolean {
        val local = time + offset(time)
        if (!isOpenDay(local.floorDiv(perDay))) return false
        val clock = local.mod(perDay)
        // Right after the start of a session there is no room for one more label.
        return !isWithinDay || clock == 0L || (clock >= opens + (if (opens > 0) step / 2 else 0) && clock < closes)
    }
}
