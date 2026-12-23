/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.compose

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.unit.LayoutDirection
import io.github.yuroyami.kiteplot.ExperimentalKitePlotApi
import io.github.yuroyami.kiteplot.format.CalendarNames
import io.github.yuroyami.kiteplot.format.NumberSymbols
import io.github.yuroyami.kiteplot.format.PlotLocale
import io.github.yuroyami.kiteplot.format.ShortForm

/**
 * How plots write numbers and dates when their spec has no locale. Null follows the language of the device. Set
 * [PlotLocale.English] for the same labels on every device.
 *
 * On the web, Compose draws with the fonts that the page loads, and its own font has Latin letters only. So null keeps to Latin
 * digits there, and to English month names for a language with another script. After you load a font for that script, set
 * [platformLocale] here.
 */
public val LocalPlotLocale: ProvidableCompositionLocal<PlotLocale?> = staticCompositionLocalOf { null }

/**
 * The number marks, digits, month names and date order of the language [tag], such as "de" or "pt-BR", as the platform knows them.
 * Two platforms, or two versions of one, can differ in small things such as the dot after a month.
 */
public fun platformLocale(tag: String): PlotLocale {
    val data = localeData(tag)
    val months = data.months.map { it.trim() }.takeIf { it.size == 12 && it.none { name -> name.isEmpty() } }
    // Some platforms give a number for a name that they do not have.
    val standalone = data.standaloneMonths.map { it.trim() }.takeIf { it.size == 12 && it.none { name -> name.isEmpty() || name.all { c -> c.isDigit() } } }
    return PlotLocale(
        tag,
        NumberSymbols(
            decimal = data.decimal.ifEmpty { "." },
            group = data.group,
            // A hyphen is shorter than a plus, so the labels of an axis would not line up.
            minus = if (data.minus.isEmpty() || data.minus == "-") "\u2212" else data.minus.replace('-', '\u2212'),
            // What follows the digits of a percentage: "25 %" gives " %". Some languages put the sign first.
            percent = data.percentSample.takeLastWhile { !it.isDigit() }.ifBlank { "%" },
            digits = data.digits.takeIf { it.length == 10 } ?: "0123456789",
            shortForms = ShortForm.of(tag),
            currency = currencyPattern(data.currency),
            groupsByTwo = tag.substringBefore('-').lowercase() in GROUPS_BY_TWO || tag.startsWith("en-IN", ignoreCase = true),
        ),
        if (months == null) CalendarNames.English else CalendarNames(months, data.monthDay, data.monthYear, data.date, standalone ?: months),
    )
}

// The languages of India and Nepal that write 1,23,45,678.
private val GROUPS_BY_TWO = setOf("as", "bn", "gu", "hi", "kok", "ml", "mr", "ne", "or", "pa", "sa", "ta", "te")

/** `#,##0.00 \u00a4` as `# \u00a4`: the sign, the number and the space between them. */
internal fun currencyPattern(platform: String): String {
    val positive = platform.substringBefore(';')
    val sign = positive.indexOf('\u00a4')
    val number = positive.indexOfFirst { it == '#' || it == '0' }
    if (sign < 0 || number < 0) return "\u00a4#"
    val space = if (positive.any { it.isWhitespace() || it == '\u00a0' || it == '\u202f' }) "\u00a0" else ""
    return if (sign < number) "\u00a4$space#" else "#$space\u00a4"
}

/** The raw answers of a platform: marks and samples, three date patterns, and the pattern of an amount of money. */
internal class LocaleData(
    val decimal: String, val group: String, val minus: String, val percentSample: String, val digits: String,
    val months: List<String>, val monthDay: String, val monthYear: String, val date: String,
    val currency: String, val standaloneMonths: List<String>,
)

/** The locale of [LocalPlotLocale], or the one of the device in the layout direction of the app. For a plot of your own. */
@ExperimentalKitePlotApi
@Composable
public fun currentPlotLocale(): PlotLocale {
    val given = LocalPlotLocale.current
    val tag = LocalLocale.current.toLanguageTag()
    val isRightToLeft = LocalLayoutDirection.current == LayoutDirection.Rtl
    return given ?: remember(tag, isRightToLeft) { (if (hasSystemFonts) platformLocale(tag) else latinLocale(tag)).withDirection(isRightToLeft) }
}

/** The locale of [tag] without the digits and the names that a font with Latin letters has no signs for. */
internal fun latinLocale(tag: String, ask: (String) -> PlotLocale = ::platformLocale): PlotLocale {
    val full = ask(tag)
    fun isLatin(text: String) = text.all { it < '\u0250' || it in '\u2000'..'\u206f' }
    val own = if (isLatin(full.numbers.digits)) full.numbers else ask(tag.substringBefore("-u-") + "-u-nu-latn").numbers
    val numbers = if (own.shortForms.all { isLatin(it.suffix) }) own
    else NumberSymbols(own.decimal, own.group, own.minus, own.percent, own.digits, emptyList(), own.currency, own.groupsByTwo)
    val c = full.calendar
    val hasLatinDates = c.shortMonths.all(::isLatin) && listOf(c.monthDay, c.monthYear, c.date).all(::isLatin)
    return PlotLocale(tag, numbers, if (hasLatinDates) c else CalendarNames.English)
}

/** The answer of the script that both web targets run, one part per line. */
internal fun webLocaleData(answer: String): LocaleData {
    val p = answer.split('\n')
    return LocaleData(p[0], p[1], p[2], p[3], p[4], p[5].split('|'), p[6], p[7], p[8], p[9], p[10].split('|'))
}
