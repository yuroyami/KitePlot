/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot

import io.github.yuroyami.kiteplot.format.CalendarNames
import io.github.yuroyami.kiteplot.format.NumberFormat
import io.github.yuroyami.kiteplot.format.NumberSymbols
import io.github.yuroyami.kiteplot.format.PlotLocale
import io.github.yuroyami.kiteplot.pipeline.Builder
import io.github.yuroyami.kiteplot.pipeline.PlotPipeline
import io.github.yuroyami.kiteplot.theme.Theme
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotSame
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus

class LocaleTest {
    private val german = PlotLocale(
        "de", NumberSymbols(decimal = ",", group = ".", percent = "\u00a0%", shortens = false),
        CalendarNames(listOf("Jan.", "Feb.", "M\u00e4rz", "Apr.", "Mai", "Juni", "Juli", "Aug.", "Sept.", "Okt.", "Nov.", "Dez."), "d. MMM", "MMM y", "d. MMM y"),
    )
    private val arabic = PlotLocale("ar-EG", NumberSymbols(decimal = "\u066b", group = "\u066c", percent = "\u066a", digits = "\u0660\u0661\u0662\u0663\u0664\u0665\u0666\u0667\u0668\u0669"))

    private fun y(top: Double, locale: PlotLocale?, format: NumberFormat? = null) = plot {
        this.locale = locale
        yAxis { limits(0.0, top); format?.let { format(it) } }
        line(listOf(0.0, top), x = { it }, y = { it })
    }.let { Builder.build(it, Theme.KiteLight).y }

    @Test
    fun theNumbersOfAnAxisFollowTheLocale() {
        fun labels(top: Double, locale: PlotLocale?, format: NumberFormat? = null) = y(top, locale, format).ticks(300f, false).labels
        assertEquals("0,5", labels(1.0, german).single { it.endsWith("5") })
        assertTrue("1.000.000" in labels(2e6, german), "German does not shorten a million to 1M")
        assertTrue("1M" in labels(2e6, null))
        assertEquals("\u0660", labels(100.0, arabic).first())
        assertEquals("100\u00a0%", labels(1.0, german, NumberFormat.percent()).last(), "a format without symbols follows the locale")
        assertEquals("100%", labels(1.0, german, NumberFormat.percent(symbols = NumberSymbols.English)).last(), "a format with symbols keeps them")
        assertEquals("1.234,5", y(2000.0, german).text(1234.5, 5))
    }

    @Test
    fun theDatesOfAnAxisFollowTheLocale() {
        fun x(days: IntRange, locale: PlotLocale) = plot {
            this.locale = locale
            line(days.toList(), x = { LocalDate(2026, 3, 1).plus(it, kotlinx.datetime.DateTimeUnit.DAY) }, y = { it })
        }.let { Builder.build(it, Theme.KiteLight).x.ticks(500f, true) }
        val month = x(2..28, german)
        assertTrue(month.labels.first().endsWith("."+" M\u00e4rz") || month.context == "M\u00e4rz 2026", "${month.labels} ${month.context}")
        assertTrue("Apr." in x(0..80, german).labels)
        val localDigits = x(0..80, arabic)
        assertTrue((localDigits.labels + listOfNotNull(localDigits.context)).none { t -> t.any { it in '0'..'9' } })
    }

    @Test
    fun aDatePatternWritesItsLettersAndKeepsQuotedText() {
        val names = CalendarNames.English
        val t = kotlinx.datetime.LocalDateTime(2026, 4, 6, 0, 0)
        assertEquals("6 de Apr de 2026", names.write("d 'de' MMM 'de' y", t))
        assertEquals("2026\u5e744\u67086\u65e5", names.write("y\u5e74M\u6708d\u65e5", t))
        assertEquals("06/04/26", names.write("dd/MM/yy", t))
        assertEquals("6 o\u0027clock", names.write("d \u0027o\u0027\u0027clock\u0027", t))
        assertEquals("6 Apr 2026", names.write("d MMM y G", t), "the letter of an era writes nothing")
    }

    @Test
    fun theLocaleOfAPlotWinsOverTheOneOfTheHost() {
        fun spec(locale: PlotLocale?) = plot { this.locale = locale; line(listOf(0.0, 1.0), x = { it }, y = { it }) }
        val plain = spec(null)
        val pipeline = PlotPipeline()
        val english = pipeline.frame(plain, 400f, 300f)
        pipeline.fallbackLocale = german
        val changed = pipeline.frame(plain, 400f, 300f)
        assertNotSame(english, changed, "a new locale makes a new frame")
        assertSame(changed, pipeline.frame(plain, 400f, 300f))
        assertEquals("0,25", changed.xText(0.25))
        assertEquals("0.25", pipeline.frame(spec(PlotLocale.English), 400f, 300f).xText(0.25))
    }
}
