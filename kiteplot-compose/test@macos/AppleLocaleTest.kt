/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.compose

import io.github.yuroyami.kiteplot.format.NumberFormat
import kotlin.test.Test
import kotlin.test.assertEquals

/** iOS and macOS share this code, so a test on a Mac covers both. */
class AppleLocaleTest {
    @Test
    fun aLanguageGivesItsMarksAndItsDateOrder() {
        val german = platformLocale("de")
        assertEquals("\u22121.234.567,5", NumberFormat.fixed(symbols = german.numbers).format(-1234567.5))
        assertEquals("25\u00a0%", NumberFormat.percent(symbols = german.numbers).format(0.25))
        assertEquals("d. MMM", german.calendar.monthDay)
        assertEquals("MMM d, y", platformLocale("en-US").calendar.date)
        assertEquals("\u0660\u0661\u0662\u0663\u0664\u0665\u0666\u0667\u0668\u0669", platformLocale("ar-EG").numbers.digits)
        assertEquals("1,50\u00a0\u20ac", NumberFormat.currency("EUR", german.numbers).format(1.5))
        assertEquals("$1.50", NumberFormat.currency("USD", platformLocale("en-US").numbers).format(1.5))
        assertEquals("4\u6708", platformLocale("ja").calendar.shortMonths[3])
        val russian = platformLocale("ru").calendar
        assertEquals(listOf("\u043c\u0430\u044f", "\u043c\u0430\u0439"), listOf(russian.shortMonths[4], russian.standaloneMonths[4]))
    }
}
