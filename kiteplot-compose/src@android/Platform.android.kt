/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.compose

import androidx.compose.runtime.Composable
import android.text.format.DateFormat
import java.text.DateFormatSymbols
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.text.NumberFormat
import java.util.Locale
import androidx.compose.ui.platform.LocalContext
import android.provider.Settings

// Android has no reduced motion flag. Turning animations off sets the animator duration scale to 0.
@Composable
internal actual fun reducedMotion(): Boolean =
    Settings.Global.getFloat(LocalContext.current.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f

internal actual val isPhone: Boolean = true

internal actual val hasBackgroundThreads: Boolean = true

internal actual val hasSystemFonts: Boolean = true

internal actual fun localeData(tag: String): LocaleData {
    val locale = Locale.forLanguageTag(tag)
    val symbols = DecimalFormatSymbols.getInstance(locale)
    return LocaleData(
        symbols.decimalSeparator.toString(), symbols.groupingSeparator.toString(), symbols.minusSign.toString(),
        NumberFormat.getPercentInstance(locale).format(0.25), CharArray(10) { symbols.zeroDigit + it }.concatToString(),
        DateFormatSymbols.getInstance(locale).shortMonths.take(12),
        DateFormat.getBestDateTimePattern(locale, "MMMd"),
        DateFormat.getBestDateTimePattern(locale, "yMMM"),
        DateFormat.getBestDateTimePattern(locale, "yMMMd"),
        (NumberFormat.getCurrencyInstance(locale) as? DecimalFormat)?.toPattern().orEmpty(),
    )
}
