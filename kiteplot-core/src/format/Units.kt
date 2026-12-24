/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.format

import io.github.yuroyami.kiteplot.PlotSpecException
import kotlin.math.abs

/** The unit of an axis or a column. With [prefix], values show in the SI multiple that fits them, such as km for m. */
internal data class ValueUnit(val symbol: String, val prefix: Boolean) {
    init {
        if (symbol.isBlank()) throw PlotSpecException("a unit needs a symbol, such as \"m\"")
        if (prefix && (symbol == "kg" || symbol.any { it in "\u00b2\u00b3^/" })) {
            throw PlotSpecException("the unit '$symbol' cannot take a prefix. Use prefix = false, or a plain unit such as \"g\" or \"m\"")
        }
    }
}

/**
 * Writes numbers with their [unit]. [inner] writes the number itself, or null for the format that fits.
 *
 * The labels of one axis share a prefix when its steps are [even]. On a log axis, each label has its own. With [titled], the title of
 * the axis names the unit and the labels leave it out.
 */
internal data class UnitFormat(
    val unit: ValueUnit, private val even: Boolean, private val inner: NumberFormat? = null, val titled: Boolean = false,
    private val symbols: NumberSymbols = NumberSymbols.English,
) : NumberFormat(), TitledFormat {
    override val symbol: String get() = unit.symbol
    override fun titled(): NumberFormat = copy(titled = true)
    override fun inLocale(symbols: NumberSymbols): NumberFormat = copy(inner = inner?.inLocale(symbols), symbols = symbols)

    /** The unit as the title of an axis with these tick values says it, such as `km`. */
    override fun inTitle(values: DoubleArray): String = SI_PREFIXES.getValue(if (unit.prefix && even) powerOf(values.maxOfOrNull { abs(it) } ?: 0.0) else 0) + unit.symbol

    override fun format(value: Decimal): String = text(value, 4)

    /** One value on its own, as in a tooltip, with [digits] digits. */
    fun text(value: Decimal, digits: Int): String {
        val rounded = if (inner == null) roundSignificant(value, digits) else value
        val power = if (unit.prefix) powerOf(abs(rounded.toDouble())) else 0
        val moved = shift(rounded, -power)
        return withUnit(inner?.format(moved) ?: NumberFormat.significant(digits, symbols).format(moved), power, named = true)
    }

    override fun formatAll(values: List<Decimal>): List<String> {
        if (unit.prefix && !even) return values.map { v ->
            val power = powerOf(abs(v.toDouble()))
            withUnit(labels(listOf(shift(v, -power))).single(), power, named = !titled)
        }
        val power = if (unit.prefix) powerOf(values.maxOfOrNull { abs(it.toDouble()) } ?: 0.0) else 0
        val labels = labels(values.map { shift(it, -power) })
        return if (titled) labels else labels.map { withUnit(it, power, named = true) }
    }

    /** [values] with [decimals] decimals each, for numbers that stand next to each other. */
    fun aligned(values: List<Decimal>, decimals: Int): List<String> =
        if (unit.prefix) values.map { text(it, 5) } else copy(inner = inner ?: NumberFormat.fixed(decimals, symbols), titled = false).formatAll(values)

    private fun labels(values: List<Decimal>) = inner?.formatAll(values) ?: TickLabels.of(values, symbols)

    private fun withUnit(number: String, power: Int, named: Boolean): String {
        val tail = SI_PREFIXES.getValue(power) + if (named) unit.symbol else ""
        // The angle signs stand right after their number.
        return if (tail.isEmpty()) number else if (tail in "\u00b0\u2032\u2033") number + tail else "$number\u00a0$tail"
    }

    private fun powerOf(size: Double): Int {
        if (size == 0.0 || !size.isFinite()) return 0
        val d = Decimal.of(size)
        return siPower(d)
    }
}
