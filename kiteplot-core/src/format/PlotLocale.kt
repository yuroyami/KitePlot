/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.format

/**
 * How a plot writes numbers and dates: the marks and digits of a number, the month names and the order of a date.
 *
 * Set it with `locale` in a plot. A plot without one takes the locale of its host. `kiteplot-compose` gives the locale of
 * the device, and without a host it is [English], so a file has the same labels on every machine.
 */
public class PlotLocale(
    /** The language tag, such as "de" or "pt-BR". It gives the default of [isRightToLeft], and changes no label. */
    public val tag: String,
    public val numbers: NumberSymbols = NumberSymbols.English,
    public val calendar: CalendarNames = CalendarNames.English,
    /** What the plot says to screen readers and in tooltips. */
    public val words: PlotWords = PlotWords.English,
    /**
     * True puts the title, the y axis and the legend on the other side, as readers of Arabic or Hebrew expect. The data still runs
     * from left to right: call `reverse()` on an x axis to turn it too.
     */
    public val isRightToLeft: Boolean = isRightToLeft(tag),
) {
    /** This locale with the other direction, or the same one. */
    public fun withDirection(isRightToLeft: Boolean): PlotLocale =
        if (isRightToLeft == this.isRightToLeft) this else PlotLocale(tag, numbers, calendar, words, isRightToLeft)

    /** This locale with other [words]. */
    public fun withWords(words: PlotWords): PlotLocale = PlotLocale(tag, numbers, calendar, words, isRightToLeft)

    override fun equals(other: Any?): Boolean = other is PlotLocale && other.tag == tag && other.numbers == numbers && other.calendar == calendar &&
        other.words == words && other.isRightToLeft == isRightToLeft
    override fun hashCode(): Int = tag.hashCode()
    override fun toString(): String = "PlotLocale($tag)"

    public companion object {
        // Before [English], which reads it.
        private val RIGHT_TO_LEFT = setOf("ar", "arc", "ckb", "dv", "fa", "he", "iw", "ji", "ks", "nqo", "ps", "sd", "syr", "ug", "ur", "yi")

        public val English: PlotLocale = PlotLocale("en")

        // A script in the tag wins over the language, as in "az-Arab" and "ks-Deva".
        private fun isRightToLeft(tag: String): Boolean {
            val parts = tag.lowercase().split('-', '_')
            val script = parts.drop(1).firstOrNull { it.length == 4 && it.all { c -> c in 'a'..'z' } }
            return if (script != null) script in setOf("arab", "aran", "hebr", "nkoo", "syrc", "thaa", "adlm", "rohg") else parts[0] in RIGHT_TO_LEFT
        }
    }
}
