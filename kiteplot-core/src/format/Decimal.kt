/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.format

import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.log10

/**
 * An exact decimal number: [mantissa] times ten to the power [exponent].
 *
 * Ticks are made as decimals, so a label never shows float noise such as `0.30000000000000004`. The value is
 * kept with no trailing zeros in the mantissa.
 */
public class Decimal private constructor(public val mantissa: Long, public val exponent: Int) : Comparable<Decimal> {
    /** The nearest [Double]. */
    public fun toDouble(): Double = when {
        mantissa == 0L -> 0.0
        exponent >= 0 -> mantissa.toDouble() * pow10(exponent)
        // Division by an exact power of ten rounds once, so 3 * 10^-1 gives the same double as 0.3.
        -exponent <= 22 -> mantissa.toDouble() / pow10(-exponent)
        else -> mantissa.toDouble() / pow10(22) / pow10(-exponent - 22)
    }

    /** The number of digits after the decimal point, 0 for a whole number. */
    public val fractionDigits: Int get() = if (exponent < 0) -exponent else 0

    /** True when the value is below zero. */
    public val isNegative: Boolean get() = mantissa < 0

    /** The digits of the absolute value of the mantissa. */
    internal val digits: String get() = abs(mantissa).toString()

    /** The length of [digits], with no text made for it. */
    internal val digitCount: Int
        get() {
            var n = 1
            var rest = mantissa / 10
            while (rest != 0L) {
                n++
                rest /= 10
            }
            return n
        }

    override fun compareTo(other: Decimal): Int {
        if (mantissa.sign() != other.mantissa.sign()) return mantissa.sign().compareTo(other.mantissa.sign())
        return toDouble().compareTo(other.toDouble())
    }

    override fun equals(other: Any?): Boolean = other is Decimal && other.mantissa == mantissa && other.exponent == exponent
    override fun hashCode(): Int = mantissa.hashCode() * 31 + exponent
    override fun toString(): String = NumberFormat.plain(this)

    public companion object {
        /** The decimal [mantissa] times ten to the power [exponent]. */
        public fun of(mantissa: Long, exponent: Int = 0): Decimal {
            if (mantissa == 0L) return Decimal(0L, 0)
            var m = mantissa
            var e = exponent
            while (m % 10L == 0L) {
                m /= 10L
                e++
            }
            return Decimal(m, e)
        }

        /**
         * The shortest decimal that reads back as [value]. Every platform gives the same result, because the
         * shortest round-trip digits of a double are unique.
         */
        public fun of(value: Double): Decimal {
            require(value.isFinite()) { "a decimal needs a finite value, got $value" }
            if (value == 0.0) return Decimal(0L, 0)
            return parse(value.toString())
        }

        /** [value] rounded to [digits] significant digits. */
        internal fun significant(value: Double, digits: Int): Decimal = roundSignificant(of(value), digits)

        /** [value] rounded to [fractionDigits] digits after the decimal point. */
        public fun rounded(value: Double, fractionDigits: Int): Decimal {
            require(value.isFinite()) { "a decimal needs a finite value, got $value" }
            val exact = of(value)
            if (exact.fractionDigits <= fractionDigits) return exact
            // Round the exact digits, half away from zero, so the result does not depend on binary rounding.
            val drop = exact.fractionDigits - fractionDigits
            val digits = exact.digits
            if (drop > digits.length) return of(0L)
            val keep = digits.substring(0, digits.length - drop).ifEmpty { "0" }
            val next = digits[digits.length - drop] - '0'
            var m = keep.toLong()
            if (next >= 5) m++
            return of(if (exact.isNegative) -m else m, -fractionDigits)
        }

        internal fun parse(text: String): Decimal {
            var s = text
            var exp = 0
            val e = s.indexOfFirst { it == 'e' || it == 'E' }
            if (e >= 0) {
                exp = s.substring(e + 1).removePrefix("+").toInt()
                s = s.substring(0, e)
            }
            val negative = s.startsWith("-")
            if (negative) s = s.substring(1)
            val dot = s.indexOf('.')
            if (dot >= 0) {
                exp -= s.length - dot - 1
                s = s.removeRange(dot, dot + 1)
            }
            s = s.trimStart('0').ifEmpty { "0" }
            // A double has at most 17 significant digits, which fits a Long.
            val m = s.toLong()
            return of(if (negative) -m else m, exp)
        }

        private val POW10 = DoubleArray(23).also { p ->
            p[0] = 1.0
            for (i in 1 until 23) p[i] = p[i - 1] * 10.0
        }

        /**
         * The double nearest to ten to the power [n]. `10.0.pow(n)` can differ in the last bit between two processors, and one bit
         * is enough to pick other ticks.
         */
        internal fun pow10(n: Int): Double = when (n) {
            in 0..22 -> POW10[n]
            in -22..-1 -> 1.0 / POW10[-n]
            else -> "1e$n".toDouble()
        }

        /** The largest whole number that ten to its power is [value] or less. The same on every platform. */
        internal fun floorLog10(value: Double): Int {
            val guess = floor(log10(value))
            if (!guess.isFinite()) return guess.toInt()
            var e = guess.toInt()
            while (pow10(e + 1) <= value) e++
            while (pow10(e) > value) e--
            return e
        }

        /** The smallest whole number that ten to its power is [value] or more. The same on every platform. */
        internal fun ceilLog10(value: Double): Int {
            val e = floorLog10(value)
            return if (value > 0.0 && value.isFinite() && pow10(e) < value) e + 1 else e
        }

        private fun Long.sign(): Int = if (this > 0) 1 else if (this < 0) -1 else 0
    }
}

