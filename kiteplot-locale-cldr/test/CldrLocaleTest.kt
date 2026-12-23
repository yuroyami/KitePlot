/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.locale

import io.github.yuroyami.kiteplot.format.NumberFormat
import io.github.yuroyami.kiteplot.format.PlotLocale
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CldrLocaleTest {
    private fun locale(tag: String) = assertNotNull(cldrLocale(tag), tag)
    private fun number(tag: String) = NumberFormat.fixed(symbols = locale(tag).numbers).format(-1234567.5)

    @Test
    fun theLabelsOfTenLanguages() {
        val wanted = mapOf(
            "en" to "\u22121,234,567.5 May MMM d, y", "de" to "\u22121.234.567,5 Mai d. MMM y", "fr" to "\u22121\u202f234\u202f567,5 mai d MMM y",
            "es" to "\u22121.234.567,5 may d MMM y", "pt-BR" to "\u22121.234.567,5 mai. d 'de' MMM 'de' y", "ru" to "\u22121\u00a0234\u00a0567,5 \u043c\u0430\u044f d MMM y\u202f'\u0433'.",
            "pl" to "\u22121\u00a0234\u00a0567,5 maj d MMM y", "ja" to "\u22121,234,567.5 5\u6708 y\u5e74M\u6708d\u65e5", "hi" to "\u221212,34,567.5 \u092e\u0908 d MMM y",
            "de-CH" to "\u22121\u2019234\u2019567.5 Mai d. MMM y",
        )
        assertEquals(wanted, wanted.mapValues { (tag, _) -> "${number(tag)} ${locale(tag).calendar.shortMonths[4]} ${locale(tag).calendar.date}" })
    }

    @Test
    fun aRegionUsesTheNearestRow() {
        fun same(a: String, b: String) = assertTrue(locale(a).numbers == locale(b).numbers && locale(a).calendar == locale(b).calendar, "$a must be like $b")
        same("en-US", "en")
        same("pt-AO", "pt-PT")
        same("pt-BR", "pt")
        same("zh-TW", "zh-Hant")
        same("zh-Hant-HK", "zh-HK")
        same("sr-Latn-RS", "sr-Latn")
        same("de_DE", "de")
        same("DE-de", "de")
        same("iw", "he")
        same("in-ID", "id")
        same("tl", "fil")
        assertTrue(locale("en-GB").calendar.date.startsWith("d"))
    }

    @Test
    fun aTagChoosesItsDigits() {
        assertEquals("\u0660", locale("ar-EG").numbers.digits.take(1))
        assertEquals("0123456789", locale("ar-EG-u-nu-latn").numbers.digits)
        assertEquals(".", locale("ar-EG-u-nu-latn").numbers.decimal)
        assertEquals("\u0966", locale("hi-u-nu-deva").numbers.digits.take(1))
        assertTrue(locale("ar").isRightToLeft)
    }

    @Test
    fun anUnknownLanguageIsNull() {
        assertNull(cldrLocale("tlh"))
        assertNull(cldrLocale(""))
    }

    @Test
    fun everyLanguageOfTheListWorks() {
        assertTrue(cldrLocaleTags.size > 90)
        for (tag in cldrLocaleTags) {
            val l: PlotLocale = locale(tag)
            assertEquals(tag, l.tag)
            assertTrue(l.calendar.shortMonths.toSet().size == 12, "$tag has 12 different months")
        }
    }
}
