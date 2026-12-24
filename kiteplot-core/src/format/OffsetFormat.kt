/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.format

/** A format that leaves a part of each label to the title of the axis. */
internal interface TitledFormat {
    /** What the title says about an axis with these tick [values], such as `km` or `+1,000`. Null for nothing. */
    fun inTitle(values: DoubleArray): String?

    /** What the title says when the caller wrote the labels. */
    val symbol: String?

    /** This format for an axis whose title does its part. */
    fun titled(): NumberFormat
}

/**
 * Writes the labels of a small range of large values as the distance from one number, which the title of the axis names. A value on
 * its own is written in full, and so are the labels of an axis with no title.
 */
internal data class OffsetFormat(
    private val inner: NumberFormat?, private val unit: String?, private val symbols: NumberSymbols = NumberSymbols.English, private val isTitled: Boolean = false,
) : NumberFormat(), TitledFormat {
    override fun inLocale(symbols: NumberSymbols): NumberFormat = copy(inner = inner?.inLocale(symbols), symbols = symbols)
    override val symbol: String? get() = unit
    override fun titled(): NumberFormat = copy(isTitled = true)

    override fun inTitle(values: DoubleArray): String? {
        val offset = offsetFor(values.map { Decimal.significant(it, 15) }) ?: return unit
        val text = (if (offset.isNegative) "" else "+") + (inner?.format(offset) ?: fixed(symbols = symbols).format(offset))
        return if (unit == null) text else "$text\u00a0$unit"
    }

    override fun format(value: Decimal): String = named(inner?.format(value) ?: fixed(symbols = symbols).format(value))

    override fun formatAll(values: List<Decimal>): List<String> {
        fun labels(of: List<Decimal>) = inner?.formatAll(of) ?: TickLabels.of(of, symbols)
        if (!isTitled) return (inner?.formatAll(values) ?: fixed(symbols = symbols).formatAll(values)).map { named(it) }
        val offset = offsetFor(values) ?: return labels(values)
        return labels(values.map { minus(it, offset) })
    }

    private fun named(number: String) = if (unit == null) number else "$number\u00a0$unit"

    // The exact difference, so a label is 0.001 and not 0.00099999999997635.
    private fun minus(a: Decimal, b: Decimal): Decimal {
        val e = minOf(a.exponent, b.exponent)
        fun scaled(d: Decimal): Long = (0 until d.exponent - e).fold(d.mantissa) { m, _ -> m * 10 }
        return Decimal.of(scaled(a) - scaled(b), e)
    }
}
