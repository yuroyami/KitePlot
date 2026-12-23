/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.compose

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalProvidableLocaleList
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.text.intl.LocaleList
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import io.github.yuroyami.kiteplot.figure
import io.github.yuroyami.kiteplot.format.NumberFormat
import io.github.yuroyami.kiteplot.format.NumberSymbols
import io.github.yuroyami.kiteplot.format.PlotLocale
import io.github.yuroyami.kiteplot.format.PlotWords
import io.github.yuroyami.kiteplot.format.ShortForm
import io.github.yuroyami.kiteplot.line
import io.github.yuroyami.kiteplot.plot
import kotlin.math.pow
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant
import kotlinx.datetime.TimeZone
import kotlinx.datetime.TimeZoneContext
import kotlinx.datetime.toLocalDateTime

class PlatformLocaleTest {
    private fun number(tag: String) = NumberFormat.fixed(symbols = platformLocale(tag).numbers).format(-1234567.5)
    private fun percent(tag: String) = NumberFormat.percent(symbols = platformLocale(tag).numbers).format(0.25)

    @Test
    fun theLabelsOfTenLanguages() {
        val wanted = mapOf(
            "en-US" to "\u22121,234,567.5", "de" to "\u22121.234.567,5", "fr" to "\u22121\u202f234\u202f567,5", "es" to "\u22121.234.567,5",
            "pt-BR" to "\u22121.234.567,5", "ru" to "\u22121\u00a0234\u00a0567,5", "pl" to "\u22121\u00a0234\u00a0567,5", "ja" to "\u22121,234,567.5",
            "de-CH" to "\u22121\u2019234\u2019567.5",
        )
        assertEquals(wanted, wanted.keys.associateWith { number(it) })
        val arabic = platformLocale("ar-EG").numbers
        assertEquals("\u0660\u0661\u0662\u0663\u0664\u0665\u0666\u0667\u0668\u0669", arabic.digits)
        assertEquals("\u0967\u0968", NumberFormat.fixed(symbols = platformLocale("hi-u-nu-deva").numbers).format(12.0))
        assertEquals(listOf("25%", "25\u00a0%"), listOf(percent("en"), percent("de")))
    }

    @Test
    fun theShortFormsAgreeWithTheOnesOfJava() {
        val tags = "en en-IN de fr fr-CA es it pt-BR pt-PT nl sv da nb fi pl cs sk hu ro bg el ru uk be tr az ar he fa hi id ms vi th ja ko zh zh-TW hr sl lt lv et fil".split(" ")
        // Java has it from version 12 on, and the tests compile against an older one.
        val style = Class.forName("java.text.NumberFormat\$Style")
        val make = java.text.NumberFormat::class.java.getMethod("getCompactNumberInstance", java.util.Locale::class.java, style)
        val short = style.enumConstants.first { it.toString() == "SHORT" }
        val differ = ArrayList<String>()
        // Above that, some languages put two words together, such as 10 mil M. Java writes thousands in full in Italian.
        for (tag in tags) for (power in (if (tag == "it") 6 else 3)..9) {
            val value = 10.0.pow(power)
            val theirs = (make.invoke(null, java.util.Locale.forLanguageTag("$tag-u-nu-latn"), short) as java.text.NumberFormat)
                .format(value.toLong()).filter { it !in "\u200f\u200e" }.replace(Regex("(?<=\\d)[.,](?=\\d)"), "")
            val ours = NumberFormat.compact(NumberSymbols(group = "", shortForms = ShortForm.of(tag))).format(value)
            if (theirs != ours) differ += "$tag 10^$power: java '$theirs', ours '$ours'"
        }
        assertEquals(emptyList(), differ, differ.joinToString("\n"))
    }

    @Test
    fun theCurrencySignStandsWhereTheLanguageWantsIt() {
        fun euros(tag: String) = NumberFormat.currency("EUR", platformLocale(tag).numbers).format(1.5)
        val wanted = mapOf(
            "en-US" to "\u20ac1.50", "de" to "1,50\u00a0\u20ac", "fr" to "1,50\u00a0\u20ac", "nl" to "\u20ac\u00a01,50", "pt-BR" to "\u20ac\u00a01,50",
        )
        assertEquals(wanted, wanted.keys.associateWith { euros(it) })
        assertEquals(listOf("#\u00a0\u00a4", "\u00a4#", "\u00a4\u00a0#", "\u00a4#"), listOf("#,##0.00\u00a0\u00a4", "\u00a4#,##0.00", "\u00a4\u00a0#,##0.00;\u00a4\u00a0-#,##0.00", "").map { currencyPattern(it) })
    }

    @Test
    fun hindiGroupsByTwoDigits() {
        fun text(tag: String) = NumberFormat.fixed(symbols = platformLocale(tag).numbers).format(12345678.0)
        assertEquals(listOf("1,23,45,678", "1,23,45,678", "12,345,678"), listOf(text("hi-u-nu-latn"), text("en-IN"), text("en-GB")))
    }

    @Test
    fun theDatePartsStandInTheOrderOfTheLanguage() {
        assertEquals("MMM d", platformLocale("en-US").calendar.monthDay)
        assertEquals("d. MMM", platformLocale("de").calendar.monthDay)
        assertEquals("d MMM y", platformLocale("fr").calendar.date)
        assertEquals("Dez", platformLocale("de").calendar.shortMonths[11].take(3))
        assertEquals("M\u6708d\u65e5", platformLocale("ja").calendar.monthDay)
        val russian = platformLocale("ru").calendar
        assertEquals(listOf("\u043c\u0430\u044f", "\u043c\u0430\u0439"), listOf(russian.shortMonths[4], russian.standaloneMonths[4]))
    }

    @Test
    fun aPageWithALatinFontGetsNoSignsThatItCanNotDraw() {
        val arabic = latinLocale("ar-EG")
        assertEquals("0123456789", arabic.numbers.digits)
        assertEquals("Jan", arabic.calendar.shortMonths[0])
        assertEquals("Jan", latinLocale("ja").calendar.shortMonths[0])
        assertEquals(emptyList(), arabic.numbers.shortForms)
        assertEquals(platformLocale("de"), latinLocale("de"))
        assertEquals(platformLocale("fr"), latinLocale("fr"))
    }

    @OptIn(ExperimentalTestApi::class)
    @Test
    fun aPlotFollowsTheLocaleAroundIt() = runComposeUiTest {
        var locale by mutableStateOf(PlotLocale.English)
        val state = PlotState()
        val spec = plot { line(listOf(0.0, 1.0), x = { it }, y = { it }) }
        setContent { CompositionLocalProvider(LocalPlotLocale provides locale) { Plot(spec, Modifier.size(300.dp, 200.dp), state, dark = false) } }
        waitForIdle()
        assertEquals("0.25", state.frame!!.xText(0.25))
        locale = platformLocale("de")
        waitForIdle()
        assertEquals("0,25", state.frame!!.xText(0.25))
    }

    @OptIn(ExperimentalTestApi::class)
    @Test
    fun aPlotFollowsAChangeOfTheDeviceLanguage() = runComposeUiTest {
        var tag by mutableStateOf("en")
        val state = PlotState()
        val spec = plot { line(listOf(0.0, 1.0), x = { it }, y = { it }) }
        setContent { CompositionLocalProvider(LocalProvidableLocaleList provides LocaleList(tag)) { Plot(spec, Modifier.size(300.dp, 200.dp), state, dark = false) } }
        waitForIdle()
        assertEquals("0.25", state.frame!!.xText(0.25))
        tag = "de"
        waitForIdle()
        assertEquals("0,25", state.frame!!.xText(0.25))
    }

    @OptIn(ExperimentalTestApi::class)
    @Test
    fun aPlotAndAFigureShowTheTimeOfTheDevice() = runComposeUiTest {
        var zone by mutableStateOf<TimeZone?>(null)
        val state = PlotState()
        val start = Instant.parse("2026-01-01T03:30:00Z")
        val spec = plot { line(listOf(start, start + 10.hours), x = { it }, y = { it.epochSeconds }) }
        val figures = FigureState()
        setContent {
            CompositionLocalProvider(LocalPlotTimeZone provides zone) {
                Column {
                    Plot(spec, Modifier.size(500.dp, 200.dp), state, dark = false, animate = false)
                    Figure(figure(1, 1) { panel(spec, 0, 0) }, Modifier.size(500.dp, 200.dp), figures, dark = false)
                }
            }
        }
        fun hour() = state.frame!!.marks.first().text to figures.frame!!.marks.first().mark.text
        for (z in listOf(null, TimeZoneContext.System.get("Asia/Tokyo"), TimeZone.UTC)) {
            zone = z
            waitForIdle()
            val local = start.toLocalDateTime(z ?: TimeZoneContext.System.currentTimeZone()).time.toString()
            assertTrue(local in hour().first, "${hour().first} must show $local")
            assertTrue(local in hour().second, "${hour().second} must show $local")
        }
    }

    private object Loud : PlotWords() {
        override val resetView get() = "RESET"
        override fun hide(series: String, panel: String?) = "HIDE $series"
        override fun position(number: Int, count: Int) = "$number/$count"
        override val noData get() = "NOTHING"
    }

    @OptIn(ExperimentalTestApi::class)
    @Test
    fun theActionsAndTheEmptyStateUseTheWordsOfTheLocale() = runComposeUiTest {
        val spec = plot { for (n in listOf("A", "B")) line(listOf(0.0, 1.0), x = { it }, y = { it }) { name = n } }
        setContent {
            CompositionLocalProvider(LocalPlotLocale provides PlotLocale.English.withWords(Loud)) {
                Column {
                    Plot(spec, Modifier.size(300.dp, 200.dp).testTag("plot"), dark = false, animate = false)
                    Plot(plot { line(emptyList<Double>(), x = { it }, y = { it }) }, Modifier.size(300.dp, 100.dp), dark = false)
                }
            }
        }
        waitForIdle()
        val labels = onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.CustomActions)).fetchSemanticsNodes().first().config[SemanticsActions.CustomActions].map { it.label }
        assertEquals(listOf("RESET", "HIDE A", "Show only A", "HIDE B", "Show only B"), labels)
        onNodeWithText("NOTHING").assertExists()
    }

    @OptIn(ExperimentalTestApi::class)
    @Test
    fun aMinusStaysInFrontInARightToLeftApp() = runComposeUiTest {
        var isFirst = false
        var isFirstOnItsOwn = true
        setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                val measurer = rememberTextMeasurer()
                fun minusIsLeft(style: androidx.compose.ui.text.TextStyle) = measurer.measure("\u22125", style).let { it.getBoundingBox(0).left < it.getBoundingBox(1).left }
                isFirst = minusIsLeft(io.github.yuroyami.kiteplot.theme.Theme.KiteLight.typography.tickLabel.toCompose())
                isFirstOnItsOwn = minusIsLeft(androidx.compose.ui.text.TextStyle())
                assertEquals(true, currentPlotLocale().isRightToLeft)
            }
            assertEquals(false, currentPlotLocale().isRightToLeft)
        }
        waitForIdle()
        assertEquals(true, isFirst)
        assertEquals(false, isFirstOnItsOwn, "without a direction the minus moves")
    }
}
