/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.scale

import io.github.yuroyami.kiteplot.ExperimentalKitePlotApi
import io.github.yuroyami.kiteplot.bar
import io.github.yuroyami.kiteplot.candlestick
import io.github.yuroyami.kiteplot.data.EpochUnit
import io.github.yuroyami.kiteplot.pipeline.PlotPipeline
import io.github.yuroyami.kiteplot.plot
import io.github.yuroyami.kiteplot.scene.RectBatch
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import kotlin.time.ExperimentalTime
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.TimeZoneContext
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import kotlinx.datetime.zoneinfo.Bundled

@OptIn(ExperimentalTime::class, ExperimentalKitePlotApi::class)
class TradingCalendarTest {
    private val newYork = TimeZoneContext.Bundled.get("America/New_York")
    private val stocks = TradingCalendar(open = LocalTime(9, 30), close = LocalTime(16, 0), holidays = setOf(LocalDate(2026, 7, 3)))

    private fun ms(text: String, zone: TimeZone = newYork) = LocalDateTime.parse(text).toInstant(zone).toEpochMilliseconds()
    private fun wall(ms: Long, zone: TimeZone = newYork) = kotlin.time.Instant.fromEpochMilliseconds(ms).toLocalDateTime(zone).toString()

    @Test
    fun closedHoursTakeNoRoom() {
        // Thursday, a holiday on Friday, the weekend, Monday.
        val scale = TimeScale(ms("2026-07-02T09:30"), ms("2026-07-06T16:00"), zone = newYork, calendar = stocks)
        assertEquals(0.25, scale.map(ms("2026-07-02T12:45")), 1e-12)
        for (closed in listOf("2026-07-02T16:00", "2026-07-02T22:00", "2026-07-03T12:00", "2026-07-04T12:00", "2026-07-06T09:30"))
            assertEquals(0.5, scale.map(ms(closed)), 1e-12, closed)
        assertEquals("2026-07-06T09:30", wall(scale.invert(0.5)))
        assertEquals("2026-07-06T12:45", wall(scale.invert(0.75)))
    }

    @Test
    fun everyOpenTimeComesBack() {
        // The clock changes on March 8 and on November 1. Times before 1970 are negative.
        for ((from, days) in listOf("1969-12-20" to 30, "2026-03-01" to 20, "2026-06-25" to 20, "2026-10-25" to 20)) {
            val open = OpenTime(stocks, EpochUnit.Milliseconds, newYork)
            var last = Long.MIN_VALUE
            for (d in 0 until days) for (clock in listOf(LocalTime(9, 30), LocalTime(11, 7), LocalTime(15, 59))) {
                val date = LocalDate.fromEpochDays(LocalDate.parse(from).toEpochDays() + d)
                if (date.dayOfWeek == DayOfWeek.SATURDAY || date.dayOfWeek == DayOfWeek.SUNDAY || date in stocks.holidays) continue
                val time = LocalDateTime(date, clock).toInstant(newYork).toEpochMilliseconds()
                val o = open.of(time)
                assertTrue(o > last, "$date $clock")
                assertEquals(wall(time), wall(open.timeAt(o)))
                last = o
            }
        }
    }

    @Test
    fun manyHolidaysInARowComeBack() {
        val start = LocalDate(2026, 1, 1).toEpochDays()
        val calendar = TradingCalendar(days = setOf(DayOfWeek.MONDAY), holidays = (0 until 200).map { LocalDate.fromEpochDays(start + it) }.toSet())
        val open = OpenTime(calendar, EpochUnit.Days, TimeZone.UTC)
        for (day in start - 30..start + 300) {
            val back = open.timeAt(open.of(day))
            assertEquals(open.of(day), open.of(back))
            assertEquals(DayOfWeek.MONDAY, LocalDate.fromEpochDays(back).dayOfWeek)
            assertTrue(back !in start until start + 200)
        }
    }

    @Test
    fun ticksSitOnSessions() {
        val scale = TimeScale(ms("2026-07-01T09:30"), ms("2026-07-07T16:00"), zone = newYork, calendar = stocks)
        val days = TimeTickGenerator.ticks(scale, 5)
        assertEquals(listOf("2026-07-02T00:00", "2026-07-06T00:00", "2026-07-07T00:00"), days.values.map { wall(it) })
        val hours = TimeTickGenerator.ticks(scale, 40)
        assertTrue(hours.values.all { val t = LocalDateTime.parse(wall(it)); t.time == LocalTime(0, 0) || t.time in LocalTime(9, 30)..LocalTime(16, 0) })
        assertEquals(hours.values.size, hours.values.map { scale.map(it) }.distinct().size)
        assertTrue(hours.values.size in 10..40, "${hours.values.size} ticks")
    }

    @Test
    fun aMonthThatStartsOnAWeekendKeepsItsTick() {
        // August 1 and November 1, 2026 are on a weekend.
        val scale = TimeScale(ms("2026-06-15T00:00", TimeZone.UTC), ms("2026-12-15T00:00", TimeZone.UTC), calendar = TradingCalendar())
        val months = TimeTickGenerator.ticks(scale, 8)
        assertEquals(listOf(7, 8, 9, 10, 11, 12), months.values.map { LocalDateTime.parse(wall(it, TimeZone.UTC)).date.month.ordinal + 1 })
    }

    @Test
    fun aZoomKeepsTheCalendar() {
        val scale = TimeScale(ms("2026-07-02T09:30"), ms("2026-07-06T16:00"), zone = newYork, calendar = stocks)
        val zoomed = scale.window(0.25, 0.75)
        assertEquals(stocks, zoomed.calendar)
        assertEquals(0.5, zoomed.map(ms("2026-07-04T12:00")), 1e-9)
    }

    @Test
    fun barsAroundAWeekendAreEvenlySpaced() {
        // Thursday to Tuesday.
        val days = listOf(9, 10, 13, 14).map { LocalDate(2026, 7, it) }
        fun left(withCalendar: Boolean): List<Float> {
            val spec = plot {
                bar(days, x = { it }, y = { it.day })
                if (withCalendar) xAxis { calendar(TradingCalendar()) }
            }
            val rects = PlotPipeline().scene(spec, 400f, 300f).layers.first { it.id == "marks" }.items.filterIsInstance<RectBatch>().single().rects
            return (0 until rects.size step 4).map { rects[it] }
        }
        fun gaps(at: List<Float>) = at.zipWithNext { a, b -> b - a }
        val open = gaps(left(true))
        for (g in open) assertEquals(open[0], g, 0.01f)
        assertEquals(3f, gaps(left(false)).let { it[1] / it[0] }, 0.01f)
    }

    @Test
    fun theFirstAndTheLastCandleAreWhole() {
        // Monday to Friday, so a weekend lies on both sides.
        val days = (13..17).map { LocalDate(2026, 7, it) }
        val spec = plot {
            candlestick(days, x = { it }, open = { 1.0 }, high = { 3.0 }, low = { 0.0 }, close = { 2.0 })
            xAxis { calendar(TradingCalendar()) }
        }
        val pipeline = PlotPipeline()
        val scene = pipeline.scene(spec, 400f, 300f)
        val rects = scene.layers.first { it.id == "marks" }.items.filterIsInstance<RectBatch>().single().rects
        val panel = pipeline.last!!.panel
        assertTrue(rects[0] >= panel.left - 0.01f, "${rects[0]} is left of ${panel.left}")
        assertTrue(rects[rects.size - 2] <= panel.right + 0.01f, "${rects[rects.size - 2]} is right of ${panel.right}")
    }

    @Test
    fun aRangeWithoutASessionStillHasAScale() {
        val scale = TimeScale(ms("2026-07-04T00:00"), ms("2026-07-05T00:00"), zone = newYork, calendar = stocks)
        assertEquals(0.5, scale.map(ms("2026-07-04T12:00")), 1e-12)
    }

    @Test
    fun wrongCalendarsFail() {
        assertFailsWith<IllegalArgumentException> { TradingCalendar(days = emptySet()) }
        assertFailsWith<IllegalArgumentException> { TradingCalendar(open = LocalTime(16, 0), close = LocalTime(9, 0)) }
        assertNotEquals(plot { xAxis { calendar(stocks) } }, plot { xAxis { calendar(TradingCalendar()) } })
        assertEquals(plot { xAxis { calendar(TradingCalendar()) } }, plot { xAxis { calendar(TradingCalendar()) } })
    }
}
