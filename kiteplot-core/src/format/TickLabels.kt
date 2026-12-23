/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.format

import io.github.yuroyami.kiteplot.scale.Ticks
import kotlin.math.abs

/**
 * Picks the labels of a number axis with no format of its own. Each label is exact, so two ticks never read the same.
 *
 * Even ticks share their number of decimals: 0.0, 0.5, 1.0. Other ticks, such as those of a log axis, each show
 * the digits they need: 0.01, 1, 100.
 */
internal object TickLabels {
    fun of(ticks: List<Decimal>, symbols: NumberSymbols = NumberSymbols.English): List<String> {
        val fixed = NumberFormat.fixed(symbols = symbols)
        val scientific = NumberFormat.scientific(symbols)
        val sizes = ticks.map { abs(it.toDouble()) }.filter { it > 0.0 }
        if (sizes.isEmpty()) return ticks.map { fixed.format(it) }
        // Powers of a base such as e have no short exact form.
        if (ticks.any { it.digits.length > 15 }) return NumberFormat.significant(3, symbols).formatAll(ticks)
        val even = Ticks.isEven(ticks)
        val big = sizes.max()
        // One label in powers of ten puts all of them in powers of ten. Even ticks go by the largest one.
        if (big >= 1e15 || (if (even) big else sizes.min()) < 1e-4) {
            return if (!even && ticks.all { abs(it.mantissa) == 1L }) ticks.map { power(it, scientific, symbols) } else ticks.map { scientific.format(it) }
        }
        if (big >= 1e5) short(ticks, fixed, symbols)?.let { return it }
        return if (even) fixed.formatAll(ticks) else ticks.map { fixed.format(it) }
    }

    // 1.5M, 100.25K. Null when a label needs more than two decimals: then 1,001,500 is easier to read.
    private fun short(ticks: List<Decimal>, fixed: NumberFormat, symbols: NumberSymbols): List<String>? = ticks.map { t ->
        val (power, suffix) = suffixOf(t, symbols)
        val d = shift(t, -power)
        if (d.fractionDigits > 2 && power > 0) return null
        fixed.format(d) + suffix
    }

    // 10\u2075 instead of 1\u00d710\u2075.
    private fun power(tick: Decimal, scientific: NumberFormat, symbols: NumberSymbols): String {
        val one = symbols.digits[1]
        return scientific.format(tick).replace("$one\u00d710", "10")
    }
}
