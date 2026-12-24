/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.format

import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.round
import kotlin.time.DurationUnit

/** Writes a number of [unit] as a duration, such as `1h 30m`. The parts with a zero are left out. */
internal data class DurationFormat(private val unit: DurationUnit, private val symbols: NumberSymbols, private val follows: Boolean = false) : NumberFormat() {
    override fun inLocale(symbols: NumberSymbols): NumberFormat = if (follows) copy(symbols = symbols) else this

    // One value on its own keeps the digits that a reader can use: 1m 23.3s, and 2h 5m 12s.
    override fun format(value: Decimal): String {
        val seconds = value.toDouble() * secondsPerUnit
        val size = abs(seconds)
        val step = when {
            size == 0.0 -> 1.0
            size < 60.0 -> 10.0.pow(floor(log10(size)).toInt() - 3)
            size < 3_600.0 -> 0.1
            size < DAY -> 1.0
            else -> 60.0
        }
        // A division by a whole number keeps 0.25 exact, and a product with 0.01 does not.
        val perStep = round(1.0 / step)
        val rounded = if (step < 1.0) round(seconds * perStep) / perStep else round(seconds / step) * step
        return write(rounded, abs(rounded) < 1.0)
    }

    // The values of one axis are exact, and all of them are below a second or none is.
    override fun formatAll(values: List<Decimal>): List<String> {
        val seconds = values.map { it.toDouble() * secondsPerUnit }
        val small = (seconds.maxOfOrNull { abs(it) } ?: 0.0) < 1.0
        return seconds.map { write(it, small) }
    }

    private fun write(seconds: Double, small: Boolean): String {
        val size = abs(seconds)
        if (size == 0.0) return symbols.digits[0].toString()
        val sign = if (seconds < 0) symbols.minus else ""
        if (small) {
            val (scale, name) = if (size >= 1e-3) 1e3 to "ms" else if (size >= 1e-6) 1e6 to "\u00b5s" else 1e9 to "ns"
            return sign + number(size * scale) + name
        }
        // Whole days of a very long time, where the hours no longer matter.
        if (size >= LONGEST) return sign + writeFixed(Decimal.of(round(size / DAY)), 0, symbols) + "d"
        // Counting in whole nanoseconds, or milliseconds for a long time, keeps float noise out of the parts.
        val fine = if (size < 1e6) 1_000_000_000L else 1_000L
        var rest = round(size * fine).toLong()
        val parts = ArrayList<String>()
        for ((length, name) in PARTS) {
            val count = rest / (length * fine)
            rest -= count * length * fine
            if (count > 0) parts += writeFixed(Decimal.of(count), 0, symbols) + name
        }
        if (rest > 0) parts += number(rest.toDouble() / fine) + "s"
        return sign + parts.joinToString(" ")
    }

    private fun number(value: Double): String = Decimal.significant(value, 12).let { writeFixed(it, it.fractionDigits, symbols) }

    private val secondsPerUnit: Double get() = when (unit) {
        DurationUnit.NANOSECONDS -> 1e-9
        DurationUnit.MICROSECONDS -> 1e-6
        DurationUnit.MILLISECONDS -> 1e-3
        DurationUnit.SECONDS -> 1.0
        DurationUnit.MINUTES -> 60.0
        DurationUnit.HOURS -> 3_600.0
        DurationUnit.DAYS -> DAY
    }

    private companion object {
        const val DAY = 86_400.0
        const val LONGEST = 1e12
        val PARTS = listOf(86_400L to "d", 3_600L to "h", 60L to "m")
    }
}
