/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot

import io.github.yuroyami.kiteplot.format.CalendarNames
import io.github.yuroyami.kiteplot.format.NumberFormat
import io.github.yuroyami.kiteplot.format.NumberSymbols
import io.github.yuroyami.kiteplot.format.PlotLocale
import io.github.yuroyami.kiteplot.format.ShortForm
import io.github.yuroyami.kiteplot.pipeline.Builder
import io.github.yuroyami.kiteplot.pipeline.PlotPipeline
import io.github.yuroyami.kiteplot.theme.Theme
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotSame
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.seconds
import kotlin.time.ExperimentalTime
import kotlin.time.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus

@OptIn(ExperimentalTime::class)
class LocaleTest {
    private val german = PlotLocale(
        "de", NumberSymbols(decimal = ",", group = ".", percent = "\u00a0%", shortForms = ShortForm.of("de")),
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
        assertTrue(labels(2e6, german).containsAll(listOf("500.000", "1\u00a0Mio.", "1,5\u00a0Mio.")), "${labels(2e6, german)}")
        val unknown = PlotLocale("xx", NumberSymbols(shortForms = ShortForm.of("xx")))
        assertTrue("1,000,000" in labels(2e6, unknown), "a language with no known short forms gets its numbers in full")
        assertTrue("1M" in labels(2e6, null))
        assertEquals("\u0660", labels(100.0, arabic).first())
        assertEquals("100\u00a0%", labels(1.0, german, NumberFormat.percent()).last(), "a format without symbols follows the locale")
        assertEquals("100%", labels(1.0, german, NumberFormat.percent(symbols = NumberSymbols.English)).last(), "a format with symbols keeps them")
        assertEquals("1.234,5", y(2000.0, german).text(1234.5, 5))
    }

    @Test
    fun largeNumbersTakeTheShortFormsOfTheLanguage() {
        fun short(tag: String, value: Double) = NumberFormat.compact(NumberSymbols(shortForms = ShortForm.of(tag))).format(value)
        assertEquals("1.5\u00a0Mrd.", short("de-AT", 1.5e9))
        assertEquals(listOf("2M", "2\u00a0jt", "2M"), listOf("iw", "in-ID", "tl").map { short(it, 2e6) }, "the old codes of he, id and fil")
        assertEquals("150\u4e07", short("ja", 1.5e6))
        assertEquals("2\u5104", short("zh-Hant-TW", 2e8))
        assertEquals("1.5Cr", short("en-IN", 1.5e7))
        assertEquals(listOf("2\u00a0mil", "2\u00a0k"), listOf(short("es-ES", 2e3), short("es_MX", 2e3)))
        assertEquals("2K", short("en-GB", 2e3))
        // Rounded to three digits this is a million, not a thousand thousands.
        assertEquals("1M", short("en", 999_999.0))
        assertEquals(emptyList(), ShortForm.of("sw"))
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
    fun tooltipsAndSummariesWriteDatesOfTheLocale() {
        fun frame(locale: PlotLocale) = PlotPipeline().frame(plot {
            this.locale = locale
            point(listOf(5, 9), x = { LocalDate(2026, 3, it) }, y = { it })
        }, 400f, 300f)
        assertTrue("9. M\u00e4rz 2026" in frame(german).marks.last().text, frame(german).marks.last().text)
        assertTrue("x from 5. M\u00e4rz 2026 to 9. M\u00e4rz 2026." in frame(german).summary, frame(german).summary)
        assertTrue("Mar \u0669, \u0662\u0660\u0662\u0666" in frame(arabic).marks.last().text)
        // The name of a category is a key, so it is the same in every language.
        val bars = plot { locale = german; countBar(listOf(LocalDate(2026, 1, 9)), x = { it }) }
        assertEquals(listOf("2026-01-09"), Builder.build(bars, Theme.KiteLight).x.ticks(500f, true).labels)
    }

    @Test
    fun theTimeUnderThePointerIsADateAndNotANumber() {
        val start = Instant.parse("2026-03-05T00:00:00Z")
        fun frame(span: Duration) = PlotPipeline().frame(plot { line(listOf(start, start + 1.seconds, start + span), x = { it }, y = { 1.0 }) }, 400f, 300f)
        val at = start.toEpochMilliseconds() + 3_723_456.0
        assertEquals("Mar 5, 2026", frame(900.days).xText(at))
        assertEquals("Mar 5, 2026 01:02", frame(1.days).xText(at))
        assertEquals("Mar 5, 2026 01:02:03", frame(1.hours).xText(at))
        assertEquals("Mar 5, 2026 01:02:03.456", frame(5.seconds).xText(at))
        // Between two whole days, the nearest one.
        val days = PlotPipeline().frame(plot { locale = german; line(listOf(5, 9), x = { LocalDate(2026, 3, it) }, y = { it }) }, 400f, 300f)
        assertEquals("5. M\u00e4rz 2026", days.xText(start.toEpochMilliseconds() + 3_600_000.0))
        assertEquals("6. M\u00e4rz 2026", days.xText(start.toEpochMilliseconds() + 20 * 3_600_000.0))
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

    @Test
    fun aMonthWithoutADayTakesItsSecondForm() {
        val short = listOf("янв.", "февр.", "мар.", "апр.", "мая", "июн.", "июл.", "авг.", "сент.", "окт.", "нояб.", "дек.")
        val alone = listOf("янв.", "февр.", "март", "апр.", "май", "июнь", "июль", "авг.", "сент.", "окт.", "нояб.", "дек.")
        val russian = PlotLocale("ru", calendar = CalendarNames(short, "d MMM", "LLL y", "d MMM y", alone))
        fun texts(from: LocalDate, to: LocalDate) = io.github.yuroyami.kiteplot.pipeline.PlotPipeline()
            .scene(plot { locale = russian; line(listOf(from, to), x = { it }, y = { 1 }) }, 600f, 300f).layers.flatMap { it.items }
            .filterIsInstance<io.github.yuroyami.kiteplot.scene.TextRun>().map { it.text }
        val months = texts(LocalDate(2026, 2, 1), LocalDate(2026, 8, 1))
        assertTrue("май" in months && "мая" !in months, "$months")
        val days = texts(LocalDate(2026, 5, 4), LocalDate(2026, 5, 12))
        assertTrue("май 2026" in days, "$days")
        assertEquals("9 мая 2026", russian.calendar.write(russian.calendar.date, kotlinx.datetime.LocalDateTime(2026, 5, 9, 0, 0)))
        assertEquals(german.calendar.shortMonths, german.calendar.standaloneMonths)
    }
}
