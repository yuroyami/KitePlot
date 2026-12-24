/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.compose

import androidx.compose.runtime.Composable
import kotlin.experimental.ExperimentalNativeApi
import platform.Foundation.NSCalendar
import platform.Foundation.NSCalendarIdentifierGregorian
import platform.Foundation.NSDateFormatter
import platform.Foundation.NSLocale
import platform.Foundation.NSNumber
import platform.Foundation.NSNumberFormatter
import platform.Foundation.NSNumberFormatterCurrencyStyle
import platform.Foundation.NSNumberFormatterDecimalStyle
import platform.Foundation.NSNumberFormatterPercentStyle

@OptIn(ExperimentalNativeApi::class)
@Composable
internal actual fun isReleaseBuild(): Boolean = !Platform.isDebugBinary

internal actual fun localeData(tag: String): LocaleData {
    val locale = NSLocale(localeIdentifier = tag)
    val numbers = NSNumberFormatter().apply { this.locale = locale; numberStyle = NSNumberFormatterDecimalStyle }
    val percent = NSNumberFormatter().apply { this.locale = locale; numberStyle = NSNumberFormatterPercentStyle }
    val money = NSNumberFormatter().apply { this.locale = locale; numberStyle = NSNumberFormatterCurrencyStyle }
    val dates = NSDateFormatter().apply { calendar = NSCalendar(calendarIdentifier = NSCalendarIdentifierGregorian); this.locale = locale }
    fun pattern(parts: String) = NSDateFormatter.dateFormatFromTemplate(parts, 0u, locale)
    return LocaleData(
        numbers.decimalSeparator, numbers.groupingSeparator, numbers.minusSign,
        percent.stringFromNumber(NSNumber(double = 0.25)).orEmpty(),
        (0..9).joinToString("") { numbers.stringFromNumber(NSNumber(int = it)).orEmpty() },
        dates.shortMonthSymbols.map { it.toString() },
        pattern("MMMd") ?: "MMM d", pattern("yMMM") ?: "MMM y", pattern("yMMMd") ?: "MMM d, y",
        money.positiveFormat, dates.shortStandaloneMonthSymbols.map { it.toString() },
    )
}
