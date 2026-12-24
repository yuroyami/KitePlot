/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.compose

import androidx.compose.runtime.Composable
import java.text.DateFormatSymbols
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.text.NumberFormat
import java.time.Month
import java.time.chrono.Chronology
import java.time.chrono.IsoChronology
import java.time.format.DateTimeFormatterBuilder
import java.time.format.FormatStyle
import java.time.format.TextStyle
import java.util.Locale

// Desktop JVM has no portable reduced motion setting.
@Composable
internal actual fun reducedMotion(): Boolean = false

@Composable
internal actual fun isReleaseBuild(): Boolean = false

internal actual val isPhone: Boolean = false

internal actual val hasBackgroundThreads: Boolean = true

internal actual val hasSystemFonts: Boolean = true

internal actual fun localeData(tag: String): LocaleData {
    val locale = Locale.forLanguageTag(tag)
    val symbols = DecimalFormatSymbols.getInstance(locale)
    // The order of the parts, from the short date. It is the way out before Java 19, which has no pattern for chosen parts.
    val short = DateTimeFormatterBuilder.getLocalizedDateTimePattern(FormatStyle.SHORT, null, IsoChronology.INSTANCE, locale)
    val dayFirst = short.indexOf('d') < short.indexOf('M')
    val yearFirst = short.indexOf('y') in 0 until short.indexOf('M')
    val monthDay = if (dayFirst) "d MMM" else "MMM d"
    val monthYear = if (yearFirst) "y MMM" else "MMM y"
    return LocaleData(
        symbols.decimalSeparator.toString(), symbols.groupingSeparator.toString(), symbols.minusSign.toString(),
        NumberFormat.getPercentInstance(locale).format(0.25), CharArray(10) { symbols.zeroDigit + it }.concatToString(),
        DateFormatSymbols.getInstance(locale).shortMonths.take(12),
        pattern("MMMd", locale) ?: monthDay,
        pattern("yMMM", locale) ?: monthYear,
        pattern("yMMMd", locale) ?: if (yearFirst) "y $monthDay" else "$monthDay y",
        (NumberFormat.getCurrencyInstance(locale) as? DecimalFormat)?.toPattern().orEmpty(),
        Month.entries.map { it.getDisplayName(TextStyle.SHORT_STANDALONE, locale) },
    )
}

private val patternOf = runCatching {
    DateTimeFormatterBuilder::class.java.getMethod("getLocalizedDateTimePattern", String::class.java, Chronology::class.java, Locale::class.java)
}.getOrNull()

/** The pattern of [locale] for the date parts in [parts], from Java 19 on. */
private fun pattern(parts: String, locale: Locale): String? = runCatching { patternOf?.invoke(null, parts, IsoChronology.INSTANCE, locale) as String? }.getOrNull()
