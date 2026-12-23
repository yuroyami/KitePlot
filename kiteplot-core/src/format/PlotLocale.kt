/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.format

/**
 * How a plot writes numbers and dates: the marks and digits of a number, the month names and the order of a date.
 *
 * Set it with `locale` in a plot. A plot without one takes the locale of its host. `kiteplot-compose` gives the locale of
 * the device, and without a host it is [English], so a file has the same labels on every machine.
 */
public class PlotLocale(
    /** The language tag, such as "de" or "pt-BR". It is a name only, and changes no label. */
    public val tag: String,
    public val numbers: NumberSymbols = NumberSymbols.English,
    public val calendar: CalendarNames = CalendarNames.English,
) {
    override fun equals(other: Any?): Boolean = other is PlotLocale && other.tag == tag && other.numbers == numbers && other.calendar == calendar
    override fun hashCode(): Int = tag.hashCode()
    override fun toString(): String = "PlotLocale($tag)"

    public companion object {
        public val English: PlotLocale = PlotLocale("en")
    }
}
