/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.format

import io.github.yuroyami.kiteplot.pipeline.DropReason

/**
 * The words that a plot says on its own: in its summary for screen readers, in its tooltips and in its actions. They are English.
 *
 * Extend this class to say them in another language, and give the result to [PlotLocale.withWords]. Each sentence is one function,
 * so a language can use its own word order. The numbers and dates in the parameters are already written in the locale.
 *
 * Use one `object` for each language. A plot is built again when its words are another object.
 */
public open class PlotWords {
    /** The first words of a summary: `Line plot`. [mark] is the English name of the only kind of mark, or null when there are several. */
    public open fun plotOf(mark: String?): String = (mark?.replaceFirstChar { it.uppercase() } ?: "Plot") + " plot"
    public open val livePlot: String get() = "Live line plot"

    /** The number of series, with their [names] when the plot is live. */
    public open fun series(count: Int, names: List<String> = emptyList()): String =
        "$count series" + if (names.isEmpty()) "" else names.joinToString(", ", prefix = ": ")

    /** The range of the data on the axis [axis]. */
    public open fun range(axis: String, from: String, to: String): String = "$axis from $from to $to"

    /** An axis with more categories than a summary lists. */
    public open fun categories(axis: String, count: Int, first: String, last: String): String = "$axis: $count categories, $first to $last"

    public open val rising: String get() = "rising"
    public open val falling: String get() = "falling"
    public open val flat: String get() = "flat"
    public open val noClearTrend: String get() = "no clear trend"
    public open fun lowest(value: String, at: String): String = "lowest $value at $at"
    public open fun highest(value: String, at: String): String = "highest $value at $at"
    public open fun last(value: String): String = "last $value"

    /** The values that the plot does not show, by reason. */
    public open fun notShown(counts: Map<DropReason, Int>): String =
        counts.entries.joinToString(", ") { (reason, n) -> "$n ${reason.text} ${if (n == 1) "value" else "values"}" } + " not shown"

    public open val figure: String get() = "Figure"
    public open fun panels(count: Int): String = if (count == 1) "1 panel" else "$count panels"

    /** The name of a panel without a title. The first one has [number] 1. */
    public open fun panel(number: Int): String = "Panel $number"

    /** A 3D plot with this many marks of each kind. */
    public open fun plot3D(surfaces: Int, lines: Int, pointLayers: Int, volumes: Int = 0): String {
        val marks = listOf("surface" to surfaces, "line" to lines, "point layer" to pointLayers, "volume" to volumes).filter { it.second > 0 }
        return if (marks.isEmpty()) "Empty 3D plot" else "3D plot with " + marks.joinToString { (name, n) -> if (n == 1) "1 $name" else "$n ${name}s" }
    }

    /** A value that the data does not have. */
    public open val missing: String get() = "missing"
    public open fun size(value: String): String = "size $value"
    public open fun band(from: String, to: String): String = "band $from to $to"
    public open fun median(value: String): String = "median $value"
    public open fun quartiles(from: String, to: String): String = "quartiles $from to $to"
    public open fun whiskers(from: String, to: String): String = "whiskers $from to $to"
    public open fun outliers(count: Int): String = if (count == 1) "1 outlier" else "$count outliers"
    public open fun open(price: String): String = "open $price"
    public open fun high(price: String): String = "high $price"
    public open fun low(price: String): String = "low $price"
    public open fun close(price: String): String = "close $price"

    /** Where the keyboard is: mark [number] of [count]. */
    public open fun position(number: Int, count: Int): String = "$number of $count"

    public open val resetView: String get() = "Reset view"
    public open val turnLeft: String get() = "Turn left"
    public open val turnRight: String get() = "Turn right"
    public open val playSound: String get() = "Play sound"
    public open val stopSound: String get() = "Stop sound"

    /** Shows a hidden series. [panel] names the panel of a figure when each has its own legend. */
    public open fun show(series: String, panel: String? = null): String = "Show $series" + inPanel(panel)
    public open fun hide(series: String, panel: String? = null): String = "Hide $series" + inPanel(panel)
    public open fun showOnly(series: String, panel: String? = null): String = "Show only $series" + inPanel(panel)
    public open val showOnlyThis: String get() = "Show only this"
    public open val loading: String get() = "Loading"
    public open val noData: String get() = "No data"

    private fun inPanel(panel: String?) = if (panel == null) "" else " in $panel"

    public companion object {
        public val English: PlotWords = PlotWords()
    }
}
