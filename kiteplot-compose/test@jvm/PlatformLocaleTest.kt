/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.compose

import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.dp
import io.github.yuroyami.kiteplot.format.NumberFormat
import io.github.yuroyami.kiteplot.format.PlotLocale
import io.github.yuroyami.kiteplot.line
import io.github.yuroyami.kiteplot.plot
import kotlin.test.Test
import kotlin.test.assertEquals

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
    fun theDatePartsStandInTheOrderOfTheLanguage() {
        assertEquals("MMM d", platformLocale("en-US").calendar.monthDay)
        assertEquals("d. MMM", platformLocale("de").calendar.monthDay)
        assertEquals("d MMM y", platformLocale("fr").calendar.date)
        assertEquals("Dez", platformLocale("de").calendar.shortMonths[11].take(3))
        assertEquals("M\u6708d\u65e5", platformLocale("ja").calendar.monthDay)
    }

    @Test
    fun aPageWithALatinFontGetsNoSignsThatItCanNotDraw() {
        val arabic = latinLocale("ar-EG")
        assertEquals("0123456789", arabic.numbers.digits)
        assertEquals("Jan", arabic.calendar.shortMonths[0])
        assertEquals("Jan", latinLocale("ja").calendar.shortMonths[0])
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
}
