/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot

import io.github.yuroyami.kiteplot.data.EpochUnit
import io.github.yuroyami.kiteplot.format.Decimal
import io.github.yuroyami.kiteplot.format.NumberFormat
import io.github.yuroyami.kiteplot.format.NumberSymbols
import io.github.yuroyami.kiteplot.format.TimeFormat
import io.github.yuroyami.kiteplot.scale.TimeScale
import io.github.yuroyami.kiteplot.scale.TimeTickGenerator
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class FormatTest {
    private val minus = "\u2212"

    @Test
    fun decimalsAreExact() {
        assertEquals("0.3", Decimal.of(0.3).toString())
        assertEquals("0.1", Decimal.of(1L, -1).toString())
        assertEquals("1200", Decimal.of(12L, 2).toString())
        assertEquals("-0.005", Decimal.of(-0.005).toString())
        assertEquals(Decimal.of(5L, -1), Decimal.of(50L, -2))
        assertEquals("2.3", Decimal.rounded(2.25, 1).toString())
        assertEquals("1.01", Decimal.rounded(1.005, 2).toString())
    }

    @Test
    fun fixedSharesPrecisionAcrossAnAxis() {
        val f = NumberFormat.fixed()
        assertEquals(listOf("0.0", "0.5", "1.0", "1.5"), f.formatAll(listOf(0.0, 0.5, 1.0, 1.5).map { Decimal.of(it) }))
        assertEquals("1,234,567", f.format(1_234_567.0))
        assertEquals("${minus}3", f.format(-3.0))
        assertEquals("0", f.format(-0.0))
        assertEquals("", f.format(Double.NaN))
    }

    @Test
    fun compactUsesSuffixes() {
        val f = NumberFormat.compact()
        assertEquals("1.5K", f.format(1500.0))
        assertEquals("2M", f.format(2_000_000.0))
        assertEquals("999", f.format(999.0))
        assertEquals(listOf("1.0K", "1.5K", "2.0K"), f.formatAll(listOf(1000.0, 1500.0, 2000.0).map { Decimal.of(it) }))
    }

    @Test
    fun scientificUsesSuperscripts() {
        val f = NumberFormat.scientific()
        assertEquals("1.2\u00d710\u2075", f.format(120_000.0))
        assertEquals("5\u00d710\u207b\u00b3", f.format(0.005))
        assertEquals("7", f.format(7.0))
    }

    @Test
    fun siPercentBytesOrdinalAndCurrency() {
        assertEquals("12\u2009\u00b5", NumberFormat.si().format(0.000012))
        assertEquals("3.4\u2009k", NumberFormat.si().format(3400.0))
        assertEquals("25%", NumberFormat.percent().format(0.25))
        assertEquals("1.5\u00a0KiB", NumberFormat.bytes().format(1536.0))
        assertEquals("1.5\u00a0kB", NumberFormat.bytes(binary = false).format(1500.0))
        assertEquals(listOf("1st", "2nd", "3rd", "4th", "11th", "12th", "13th", "21st", "112th"),
            listOf(1, 2, 3, 4, 11, 12, 13, 21, 112).map { NumberFormat.ordinal().format(it.toDouble()) })
        assertEquals("$1.50", NumberFormat.currency("USD").format(1.5))
        assertEquals("${minus}$1.50", NumberFormat.currency("usd").format(-1.5))
        assertEquals("\u00a51,500", NumberFormat.currency("JPY").format(1500.0))
        assertEquals("CHF\u00a02.00", NumberFormat.currency("CHF").format(2.0))
    }

    @Test
    fun symbolsChangeSeparatorsAndDigits() {
        val german = NumberSymbols(decimal = ",", group = ".")
        assertEquals("1.234,5", NumberFormat.fixed(symbols = german).format(1234.5))
        val arabic = NumberSymbols(digits = "\u0660\u0661\u0662\u0663\u0664\u0665\u0666\u0667\u0668\u0669")
        assertEquals("\u0661\u0662", NumberFormat.fixed(symbols = arabic).format(12.0))
    }

    @Test
    fun aLanguageMovesTheCurrencySignAndGroupsItsOwnWay() {
        val after = NumberSymbols(decimal = ",", group = ".", currency = "#\u00a0\u00a4")
        assertEquals("${minus}1.234,50\u00a0\u20ac", NumberFormat.currency("EUR", after).format(-1234.5))
        assertEquals("2,00\u00a0CHF", NumberFormat.currency("CHF", after).format(2.0))
        assertEquals("2.00\u00a0CHF", NumberFormat.currency("CHF", NumberSymbols(currency = "#\u00a4")).format(2.0))
        assertFailsWith<IllegalArgumentException> { NumberSymbols(currency = "$") }
        val pairs = NumberFormat.fixed(symbols = NumberSymbols(groupsByTwo = true))
        assertEquals(listOf("999", "1,000", "99,999", "1,00,000", "12,34,567.5"), listOf(999.0, 1000.0, 99999.0, 100000.0, 1234567.5).map { pairs.format(it) })
        assertEquals(listOf("999", "1,000", "999,999", "1,234,567"), listOf(999.0, 1000.0, 999999.0, 1234567.0).map { NumberFormat.fixed().format(it) })
    }

    @Test
    fun anOffsetIsFoundForTinyRanges() {
        val offset = NumberFormat.offsetFor(listOf(1000.001, 1000.003, 1000.005).map { Decimal.of(it) })
        assertNotNull(offset)
        assertEquals("1000", offset.toString())
        assertNull(NumberFormat.offsetFor(listOf(0.0, 50.0, 100.0).map { Decimal.of(it) }))
    }

    @Test
    fun timeLabelsShowWhatChanges() {
        val start = 1_767_225_600_000L // 2026-01-01T00:00Z
        val days = TimeScale(start, start + 10 * 86_400_000L)
        val ticks = TimeTickGenerator.ticks(days, maxCount = 6)
        val labels = TimeFormat.labels(ticks, days)
        assertEquals("2026", labels.labels.first())
        assertEquals("Jan 2026", labels.context)

        // The first tick already reads "2026", so the axis does not repeat it.
        val months = TimeScale(start, start + 90 * 86_400_000L)
        val monthLabels = TimeFormat.labels(TimeTickGenerator.ticks(months, 4), months)
        assertEquals(listOf("2026", "Feb", "Mar"), monthLabels.labels.take(3))
        assertNull(monthLabels.context)

        val hours = TimeScale(start + 3_600_000L, start + 7 * 3_600_000L)
        val hourLabels = TimeFormat.labels(TimeTickGenerator.ticks(hours, 7), hours)
        assertEquals("01:00", hourLabels.labels.first())
        assertEquals("Jan 1, 2026", hourLabels.context)

        val ms = TimeScale(start, start + 500L)
        val msLabels = TimeFormat.labels(TimeTickGenerator.ticks(ms, 6), ms)
        assertEquals("00:00", msLabels.labels.first())
        assertEquals("00.1", msLabels.labels[1])
        assertEquals("Jan 1, 2026 00:00", msLabels.context)
        assertEquals(EpochUnit.Milliseconds, ms.unit)
    }
}
