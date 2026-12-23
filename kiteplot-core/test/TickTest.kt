/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot

import io.github.yuroyami.kiteplot.data.EpochUnit
import io.github.yuroyami.kiteplot.format.Decimal
import io.github.yuroyami.kiteplot.scale.Ticks
import io.github.yuroyami.kiteplot.scale.TimeScale
import io.github.yuroyami.kiteplot.scale.TimeTickGenerator
import io.github.yuroyami.kiteplot.scale.TimeUnit
import kotlin.math.pow
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlinx.datetime.TimeZoneContext
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.toLocalDateTime
import kotlinx.datetime.zoneinfo.Bundled

class TickTest {
    private fun strings(ticks: List<Decimal>) = ticks.map { it.toString() }

    @Test
    fun linearTicksAreRoundAndExact() {
        // The same result as R labeling::extended(0, 100, m = 5).
        assertEquals(listOf("0", "25", "50", "75", "100"), strings(Ticks.linear(0.0, 100.0)))
        // The classic float trap: 0.1 + 0.2 must not print as 0.30000000000000004.
        assertEquals(listOf("0", "0.1", "0.2", "0.3"), strings(Ticks.linear(0.0, 0.3, count = 4)))
    }

    @Test
    fun ticksOnRandomRangesStayInsideEvenlySpacedAndShort() {
        val random = Random(11)
        repeat(2000) {
            val magnitude = 10.0.pow(random.nextInt(-8, 9))
            val a = random.nextDouble(-1.0, 1.0) * magnitude
            val b = a + random.nextDouble(0.01, 10.0) * magnitude
            val ticks = Ticks.linear(a, b)
            assertTrue(ticks.size in 2..12, "range $a..$b gave ${ticks.size} ticks")
            val values = ticks.map { it.toDouble() }
            val step = values[1] - values[0]
            for (i in 1 until values.size) {
                assertTrue(kotlin.math.abs(values[i] - values[i - 1] - step) <= 1e-9 * kotlin.math.abs(step), "uneven ticks $values")
            }
            // Every label is short: no float noise like 0.30000000000000004.
            ticks.forEach { assertTrue(it.toString().length <= 14, "long label $it on $a..$b") }
        }
    }

    @Test
    fun logTicksSitOnDecades() {
        assertEquals(listOf("1", "10", "100", "1000", "10000"), strings(Ticks.log(1.0, 1e4)))
        val wide = Ticks.log(1e-6, 1e12)
        assertTrue(wide.size <= 10)
        assertTrue(wide.all { it.toString().trimStart('0', '.').trimEnd('0').let { s -> s == "1" || s == "" } })
    }

    @Test
    fun minorTicksSplitEachGap() {
        val minor = Ticks.minor(Ticks.linear(0.0, 10.0, count = 3), subdivisions = 5)
        assertTrue(minor.isNotEmpty())
        assertTrue(minor.none { m -> m.toString() in setOf("0", "5", "10") })
    }

    @Test
    fun hourTicksFollowTheWallClockAcrossDst() {
        // 2026-03-08 in New York: clocks jump from 02:00 to 03:00.
        val zone = TimeZoneContext.Bundled.get("America/New_York")
        val start = 1_772_946_000_000L // 2026-03-08T00:00-05:00
        val scale = TimeScale(start, start + 6 * 3_600_000L, EpochUnit.Milliseconds, zone)
        val ticks = TimeTickGenerator.ticks(scale, maxCount = 8)
        assertEquals(TimeUnit.Hour, ticks.step.unit)
        // Six real hours span local 00:00 to 07:00; 02:00 does not exist and is not repeated.
        val hours = ticks.values.map { (it - start) / 3_600_000L }
        assertEquals(hours.distinct(), hours)
        assertTrue(ticks.values.size in 5..7)
    }

    @Test
    fun dayTicksStartAtTheLocalDayInThirtyZones() {
        // Some of these zones change their clocks at midnight, so a day there can start at 01:00.
        val zones = listOf(
            "UTC", "America/New_York", "America/Chicago", "America/Denver", "America/Los_Angeles", "America/Anchorage", "America/Halifax",
            "America/St_Johns", "America/Havana", "America/Santiago", "America/Asuncion", "America/Sao_Paulo", "America/Nuuk", "Atlantic/Azores",
            "Europe/London", "Europe/Paris", "Europe/Athens", "Europe/Chisinau", "Africa/Cairo", "Africa/Casablanca", "Asia/Beirut", "Asia/Jerusalem",
            "Asia/Tehran", "Asia/Kolkata", "Asia/Kathmandu", "Asia/Tokyo", "Australia/Sydney", "Australia/Lord_Howe", "Pacific/Auckland", "Pacific/Chatham",
        )
        assertEquals(30, zones.distinct().size)
        for (id in zones) {
            val zone = TimeZoneContext.Bundled.get(id)
            for (week in 0 until 52) {
                val start = 1_767_225_600_000L + week * 7 * 86_400_000L
                val ticks = TimeTickGenerator.ticks(TimeScale(start, start + 7 * 86_400_000L, EpochUnit.Milliseconds, zone), maxCount = 8)
                assertEquals(TimeUnit.Day, ticks.step.unit, "$id week $week")
                assertTrue(ticks.values.size in 7..8, "$id week $week: ${ticks.values.size} ticks")
                for (t in ticks.values) {
                    val day = Instant.fromEpochMilliseconds(t).toLocalDateTime(zone).date
                    assertEquals(day.atStartOfDayIn(zone).toEpochMilliseconds(), t, "$id $day")
                }
            }
        }
    }

    @Test
    fun monthTicksLandOnTheFirst() {
        val start = 1_767_225_600_000L // 2026-01-01T00:00Z
        val scale = TimeScale(start, start + 365L * 86_400_000L)
        val ticks = TimeTickGenerator.ticks(scale, maxCount = 6)
        assertEquals(TimeUnit.Month, ticks.step.unit)
        assertEquals(start, ticks.values.first())
    }

    @Test
    fun nanosecondTicksAreExact() {
        val start = 1_767_225_600_000_000_000L
        val scale = TimeScale(start, start + 1_000L, EpochUnit.Nanoseconds)
        val ticks = TimeTickGenerator.ticks(scale, maxCount = 6)
        assertEquals(TimeUnit.Nanosecond, ticks.step.unit)
        assertTrue(ticks.values.all { (it - start) % 200L == 0L })
    }
}
