/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.format

import io.github.yuroyami.kiteplot.KitePlotExtensionApi
import kotlin.math.abs
import kotlin.math.floor
import kotlin.time.DurationUnit

/** The characters a number format writes for one locale. */
public class NumberSymbols(
    public val decimal: String = ".",
    /** The group separator, or an empty string for no grouping. */
    public val group: String = ",",
    /** The minus sign. U+2212 by default, which is wider than a hyphen and lines up with plus. */
    public val minus: String = "\u2212",
    public val percent: String = "%",
    /** The digits 0 to 9. Change them for locales with their own digits, for example Arabic-Indic. */
    public val digits: String = "0123456789",
    /** What stands for a thousand, a million and so on: `1.5M`, or `1,5 Mio.` in German. With an empty list, numbers are written in full. */
    public val shortForms: List<ShortForm> = ShortForm.English,
    /** Where the currency sign ¤ stands next to the number #: `¤#` writes $1.50, and `# ¤` writes 1.50 $. */
    public val currency: String = "\u00a4#",
    /** True to group by two digits above a thousand, as Hindi does: 1,23,45,678. */
    public val groupsByTwo: Boolean = false,
) {
    init {
        require(digits.length == 10) { "digits must hold the 10 digits 0 to 9, got '$digits'" }
        require('#' in currency && '\u00a4' in currency) { "currency must hold the sign \u00a4 and the number #, got '$currency'" }
    }

    override fun equals(other: Any?): Boolean = other is NumberSymbols && other.decimal == decimal && other.group == group &&
        other.minus == minus && other.percent == percent && other.digits == digits && other.shortForms == shortForms &&
        other.currency == currency && other.groupsByTwo == groupsByTwo

    override fun hashCode(): Int = listOf(decimal, group, minus, percent, digits).hashCode()

    public companion object {
        /** English: `1,234.5` with a typographic minus. */
        public val English: NumberSymbols = NumberSymbols()

        /** No grouping, an ASCII hyphen as minus. For data files and code. */
        public val Plain: NumberSymbols = NumberSymbols(group = "", minus = "-")
    }
}

/**
 * Formats numbers for labels with exact decimal math.
 *
 * A format never calls `Double.toString` for a label, so every platform writes the same text. [formatAll] gives
 * every value of one axis the same precision: the smallest one that keeps the labels apart.
 */
@SubclassOptInRequired(KitePlotExtensionApi::class)
public abstract class NumberFormat {
    /** Formats one value. */
    public abstract fun format(value: Decimal): String

    /** Formats one value. A value that is not finite gives an empty string. */
    public fun format(value: Double): String = if (value.isFinite()) format(Decimal.of(value)) else ""

    /** Formats the values of one axis with a shared precision. */
    public open fun formatAll(values: List<Decimal>): List<String> = values.map { format(it) }

    /**
     * This format with [symbols]. A plot calls it with the symbols of its locale. The formats of this class that were made
     * without symbols follow them, and every other format stays the same.
     */
    public open fun inLocale(symbols: NumberSymbols): NumberFormat = this

    /** Every format takes the symbols to write with. Without them, it follows the locale of the plot, and is English on its own. */
    public companion object {
        /** `1234.5` style with grouping, the fewest digits that show the value. */
        public fun fixed(fractionDigits: Int? = null, symbols: NumberSymbols? = null): NumberFormat =
            FixedFormat(fractionDigits, symbols ?: NumberSymbols.English, symbols == null)

        /** Rounds to [digits] significant digits. */
        public fun significant(digits: Int, symbols: NumberSymbols? = null): NumberFormat =
            SignificantFormat(digits, symbols ?: NumberSymbols.English, symbols == null)

        /** `1.2K`, `3.4M`, `5B`, `6T` in English, and the [short forms][NumberSymbols.shortForms] of the symbols in other languages. */
        public fun compact(symbols: NumberSymbols? = null): NumberFormat = CompactFormat(symbols ?: NumberSymbols.English, symbols == null)

        /** `1.2×10⁵` with a superscript exponent. */
        public fun scientific(symbols: NumberSymbols? = null): NumberFormat = ScientificFormat(symbols ?: NumberSymbols.English, symbols == null)

        /** SI prefixes in steps of a thousand: `12 µ`, `3.4 k`, `5 M`. Add the unit after the label. */
        public fun si(symbols: NumberSymbols? = null): NumberFormat = SiFormat(symbols ?: NumberSymbols.English, symbols == null)

        /** `0.25` as `25%`. */
        public fun percent(fractionDigits: Int? = null, symbols: NumberSymbols? = null): NumberFormat =
            PercentFormat(fractionDigits, symbols ?: NumberSymbols.English, symbols == null)

        /** `$1.50`, `€1.50` and `CHF 1.50` in English, `1,50 €` in German. [code] is an ISO 4217 code. */
        public fun currency(code: String, symbols: NumberSymbols? = null): NumberFormat =
            CurrencyFormat(code, symbols ?: NumberSymbols.English, symbols == null)

        /** Byte counts: `1.5 KiB` with [binary], else `1.5 kB`. */
        public fun bytes(binary: Boolean = true, symbols: NumberSymbols? = null): NumberFormat =
            BytesFormat(binary, symbols ?: NumberSymbols.English, symbols == null)

        /**
         * A number of [unit] as a duration: `45s`, `1h 30m`, `250ms`. An axis of `Duration` values has this format from the start, and
         * counts in seconds. The letters d, h, m and s are the same in every language.
         */
        public fun duration(unit: DurationUnit = DurationUnit.SECONDS, symbols: NumberSymbols? = null): NumberFormat =
            DurationFormat(unit, symbols ?: NumberSymbols.English, symbols == null)

        /** English ordinals: `1st`, `2nd`, `3rd`, `11th`. Fractions are rounded down. */
        public fun ordinal(symbols: NumberSymbols? = null): NumberFormat = OrdinalFormat(symbols ?: NumberSymbols.English, symbols == null)

        /** The digits of [value] with a dot and an ASCII minus, and no grouping. */
        public fun plain(value: Decimal): String = writeFixed(value, value.fractionDigits, NumberSymbols.Plain)

        /**
         * The offset to subtract from every value of an axis when the range is tiny next to the values, for
         * example 1000.001 to 1000.005. Then the labels show the small differences and the axis shows the offset
         * once. Null when no offset is needed.
         */
        public fun offsetFor(values: List<Decimal>): Decimal? {
            if (values.size < 2) return null
            val lo = values.minOf { it.toDouble() }
            val hi = values.maxOf { it.toDouble() }
            val span = hi - lo
            if (span <= 0.0) return null
            val magnitude = maxOf(abs(lo), abs(hi))
            if (magnitude / span < 1e4) return null
            val p = Decimal.floorLog10(span) + 1
            val unit = Decimal.of(1L, p)
            val n = floor(lo / unit.toDouble()).toLong()
            return Decimal.of(n, p)
        }
    }
}

/** The labels with the fewest digits, from [from] up, that keep different [values] apart. */
private inline fun firstDistinct(values: List<Decimal>, from: Int, write: (Int) -> List<String>): List<String> {
    val wanted = values.distinct().size
    var labels = write(from)
    var digits = from
    while (labels.distinct().size < wanted && digits < 17) labels = write(++digits)
    return labels
}

internal data class FixedFormat(private val fractionDigits: Int?, private val symbols: NumberSymbols, private val follows: Boolean = false) : NumberFormat() {
    override fun inLocale(symbols: NumberSymbols): NumberFormat = if (follows) copy(symbols = symbols) else this
    override fun format(value: Decimal): String =
        writeFixed(round(value), fractionDigits ?: value.fractionDigits, symbols)

    override fun formatAll(values: List<Decimal>): List<String> {
        val rounded = values.map { round(it) }
        val digits = fractionDigits ?: (rounded.maxOfOrNull { it.fractionDigits } ?: 0)
        return rounded.map { writeFixed(it, digits, symbols) }
    }

    private fun round(value: Decimal): Decimal =
        if (fractionDigits == null || value.fractionDigits <= fractionDigits) value
        else Decimal.rounded(value.toDouble(), fractionDigits)
}

internal data class SignificantFormat(private val digits: Int, private val symbols: NumberSymbols, private val follows: Boolean = false) : NumberFormat() {
    override fun inLocale(symbols: NumberSymbols): NumberFormat = if (follows) copy(symbols = symbols) else this
    init {
        require(digits >= 1) { "digits must be 1 or more, got $digits" }
    }

    override fun format(value: Decimal): String {
        val r = roundSignificant(value, digits)
        return writeFixed(r, r.fractionDigits, symbols)
    }

    // More digits than asked when two values would read the same.
    override fun formatAll(values: List<Decimal>): List<String> =
        firstDistinct(values, digits) { d -> SignificantFormat(d, symbols).let { f -> values.map { f.format(it) } } }
}

/** The power of ten and the suffix of a compact number. */
internal fun suffixOf(value: Decimal, symbols: NumberSymbols): Pair<Int, String> {
    val a = abs(value.toDouble())
    val form = symbols.shortForms.filter { a >= Decimal.pow10(it.power) }.maxByOrNull { it.power } ?: return 0 to ""
    return form.power to form.suffix
}

internal data class CompactFormat(private val symbols: NumberSymbols, private val follows: Boolean = false) : NumberFormat() {
    override fun inLocale(symbols: NumberSymbols): NumberFormat = if (follows) copy(symbols = symbols) else this
    override fun format(value: Decimal): String = formatAll(listOf(value)).single()

    override fun formatAll(values: List<Decimal>): List<String> = firstDistinct(values, 3) { write(values, it) }

    private fun write(values: List<Decimal>, digits: Int): List<String> {
        val parts = values.map { v ->
            // 999,999 rounds to a million, so it takes the form of a million.
            val (power, suffix) = suffixOf(roundSignificant(v, digits), symbols)
            roundSignificant(shift(v, -power), digits) to suffix
        }
        val shared = parts.maxOfOrNull { it.first.fractionDigits } ?: 0
        return parts.map { (d, suffix) -> writeFixed(d, shared, symbols) + suffix }
    }
}

internal data class ScientificFormat(private val symbols: NumberSymbols, private val follows: Boolean = false) : NumberFormat() {
    override fun inLocale(symbols: NumberSymbols): NumberFormat = if (follows) copy(symbols = symbols) else this
    override fun format(value: Decimal): String {
        if (value.mantissa == 0L) return symbols.digits[0].toString()
        val digits = value.digits
        val exponent = value.exponent + digits.length - 1
        val mantissa = Decimal.of(value.mantissa, -(digits.length - 1))
        val m = writeFixed(mantissa, mantissa.fractionDigits, symbols)
        return if (exponent == 0) m else m + "\u00d710" + superscript(exponent, symbols)
    }
}

/** The SI prefixes by their power of ten. */
internal val SI_PREFIXES: Map<Int, String> = mapOf(
    -24 to "y", -21 to "z", -18 to "a", -15 to "f", -12 to "p", -9 to "n", -6 to "\u00b5", -3 to "m",
    0 to "", 3 to "k", 6 to "M", 9 to "G", 12 to "T", 15 to "P", 18 to "E", 21 to "Z", 24 to "Y",
)

/** The power of the prefix that leaves one to three digits before the decimal point of [value], which is not zero. */
internal fun siPower(value: Decimal): Int = (DecimalMath.floorDivInt(value.exponent + value.digits.length - 1, 3) * 3).coerceIn(-24, 24)

internal data class SiFormat(private val symbols: NumberSymbols, private val follows: Boolean = false) : NumberFormat() {
    override fun inLocale(symbols: NumberSymbols): NumberFormat = if (follows) copy(symbols = symbols) else this

    override fun format(value: Decimal): String {
        if (value.mantissa == 0L) return symbols.digits[0].toString()
        val p = siPower(value)
        val text = writeFixed(shift(value, -p), shift(value, -p).fractionDigits, symbols)
        val prefix = SI_PREFIXES.getValue(p)
        return if (prefix.isEmpty()) text else "$text\u2009$prefix"
    }
}

internal data class PercentFormat(private val fractionDigits: Int?, private val symbols: NumberSymbols, private val follows: Boolean = false) : NumberFormat() {
    override fun inLocale(symbols: NumberSymbols): NumberFormat = if (follows) copy(symbols = symbols) else this
    private val fixed = FixedFormat(fractionDigits, symbols)
    override fun format(value: Decimal): String = fixed.format(shift(value, 2)) + symbols.percent
    override fun formatAll(values: List<Decimal>): List<String> =
        fixed.formatAll(values.map { shift(it, 2) }).map { it + symbols.percent }
}

internal data class CurrencyFormat(private val code: String, private val symbols: NumberSymbols, private val follows: Boolean = false) : NumberFormat() {
    override fun inLocale(symbols: NumberSymbols): NumberFormat = if (follows) copy(symbols = symbols) else this
    private val upper = code.uppercase()
    private val sign: String? = mapOf("USD" to "$", "EUR" to "\u20ac", "GBP" to "\u00a3", "JPY" to "\u00a5", "INR" to "\u20b9")[upper]
    private val digits = if (upper in setOf("JPY", "KRW", "VND", "CLP", "ISK")) 0 else 2
    private val fixed = FixedFormat(digits, symbols)

    override fun format(value: Decimal): String = wrap(fixed.format(value))
    override fun formatAll(values: List<Decimal>): List<String> = fixed.formatAll(values).map { wrap(it) }

    // The minus goes before the symbol: -$1.50.
    private fun wrap(number: String): String {
        val negative = number.startsWith(symbols.minus)
        val body = if (negative) number.removePrefix(symbols.minus) else number
        // Letters need a space next to the number, also where a sign has none.
        val pattern = if (sign == null) symbols.currency.replace("\u00a4#", "\u00a4\u00a0#").replace("#\u00a4", "#\u00a0\u00a4") else symbols.currency
        val text = buildString { for (c in pattern) append(when (c) { '#' -> body; '\u00a4' -> sign ?: upper; else -> c.toString() }) }
        return if (negative) symbols.minus + text else text
    }
}

internal data class BytesFormat(private val binary: Boolean, private val symbols: NumberSymbols, private val follows: Boolean = false) : NumberFormat() {
    override fun inLocale(symbols: NumberSymbols): NumberFormat = if (follows) copy(symbols = symbols) else this
    private val units = if (binary) listOf("B", "KiB", "MiB", "GiB", "TiB", "PiB") else listOf("B", "kB", "MB", "GB", "TB", "PB")

    override fun format(value: Decimal): String {
        val base = if (binary) 1024.0 else 1000.0
        var v = value.toDouble()
        var i = 0
        while (abs(v) >= base && i < units.size - 1) {
            v /= base
            i++
        }
        val d = roundSignificant(Decimal.of(v), 3)
        return writeFixed(d, d.fractionDigits, symbols) + "\u00a0" + units[i]
    }
}

internal data class OrdinalFormat(private val symbols: NumberSymbols, private val follows: Boolean = false) : NumberFormat() {
    override fun inLocale(symbols: NumberSymbols): NumberFormat = if (follows) copy(symbols = symbols) else this
    override fun format(value: Decimal): String {
        val n = floor(value.toDouble()).toLong()
        val a = abs(n)
        val suffix = when {
            a % 100 in 11..13 -> "th"
            a % 10 == 1L -> "st"
            a % 10 == 2L -> "nd"
            a % 10 == 3L -> "rd"
            else -> "th"
        }
        return writeFixed(Decimal.of(n), 0, symbols) + suffix
    }
}

/** [value] times ten to the power [places]. */
internal fun shift(value: Decimal, places: Int): Decimal = Decimal.of(value.mantissa, value.exponent + places)

internal fun roundSignificant(value: Decimal, digits: Int): Decimal {
    if (value.mantissa == 0L) return value
    val length = value.digits.length
    if (length <= digits) return value
    val magnitude = value.exponent + length
    return Decimal.rounded(value.toDouble(), maxOf(0, digits - magnitude)).let { r ->
        // Rounding to whole numbers or coarser: drop digits below the last significant one.
        if (digits - magnitude >= 0) r else Decimal.of(DecimalMath.roundHalfAway(value.toDouble() / Decimal.pow10(magnitude - digits)), magnitude - digits)
    }
}

internal fun writeFixed(value: Decimal, fractionDigits: Int, symbols: NumberSymbols): String {
    val digits = value.digits
    val scale = value.fractionDigits
    // Digits of the value at exactly `fractionDigits` places.
    val padded: String = when {
        fractionDigits >= scale -> digits + "0".repeat(fractionDigits - scale + maxOf(0, value.exponent))
        else -> digits.dropLast(scale - fractionDigits).ifEmpty { "0" }
    }
    val whole = if (padded.length > fractionDigits) padded.substring(0, padded.length - fractionDigits) else "0"
    val fraction = if (fractionDigits == 0) "" else padded.takeLast(fractionDigits).padStart(fractionDigits, '0')
    val grouped = group(whole.trimStart('0').ifEmpty { "0" }, symbols.group, if (symbols.groupsByTwo) 2 else 3)
    val body = if (fraction.isEmpty()) grouped else grouped + symbols.decimal + fraction
    val isZero = body.all { it == '0' || !it.isDigit() }
    val text = if (value.isNegative && !isZero) symbols.minus + body else body
    return if (symbols.digits == "0123456789") text else text.map { c -> if (c in '0'..'9') symbols.digits[c - '0'] else c }.joinToString("")
}

/** Groups of [size] digits, after a last group of three. */
private fun group(whole: String, separator: String, size: Int): String {
    if (separator.isEmpty() || whole.length <= 3) return whole
    val head = whole.dropLast(3)
    val first = head.length % size
    val groups = listOf(head.take(first)).filter { it.isNotEmpty() } + head.drop(first).chunked(size) + whole.takeLast(3)
    return groups.joinToString(separator)
}

private fun superscript(n: Int, symbols: NumberSymbols): String {
    val sup = "\u2070\u00b9\u00b2\u00b3\u2074\u2075\u2076\u2077\u2078\u2079"
    val body = abs(n).toString().map { sup[it - '0'] }.joinToString("")
    return if (n < 0) "\u207b$body" else body
}

internal object DecimalMath {
    fun floorDivInt(a: Int, b: Int): Int {
        val q = a / b
        return if (a % b != 0 && ((a < 0) != (b < 0))) q - 1 else q
    }

    fun roundHalfAway(v: Double): Long = if (v >= 0) floor(v + 0.5).toLong() else -floor(-v + 0.5).toLong()
}
