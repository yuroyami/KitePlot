/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot

import io.github.yuroyami.kiteplot.color.Colormap
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** One number of a row, with its name. */
public class Variable<T>(public val name: String, public val value: (T) -> Double)

/**
 * A pair plot: each of [variables] against each other one as points, and a histogram of each one on the diagonal. [group] colors
 * the rows. It gives a first look at a table of numbers. A selection in one panel shows the same rows in all of them.
 */
public fun <T> pairPlot(data: List<T>, variables: List<Variable<T>>, group: ((T) -> Any?)? = null, title: CharSequence? = null): FigureSpec {
    require(variables.size >= 2) { "a pair plot needs 2 variables or more, got ${variables.size}" }
    val n = variables.size
    return figure(n, n) {
        this.title = title
        // The histograms count rows, so their y axis is not the axis of the row.
        shareX = Share.Column
        shareSelection = true
        for (r in 0 until n) for (c in 0 until n) panel(r, c) {
            if (r == n - 1) xAxis { this.title = variables[c].name }
            if (c == 0) yAxis { this.title = variables[r].name }
            if (r == c) histogram(data, x = variables[c].value) { name = "Rows"; if (group != null) colorBy(group) else showInLegend = false }
            else point(data, x = variables[c].value, y = variables[r].value) { size(4f); alpha(0.7f); if (group != null) colorBy(group) else showInLegend = false }
        }
    }
}

/** The correlation of Pearson of two lists, from -1 to 1. It reads the rows that have both numbers, and it is NaN without a spread. */
public fun correlation(x: DoubleArray, y: DoubleArray): Double {
    require(x.size == y.size) { "both lists need the same size, got ${x.size} and ${y.size}" }
    val rows = x.indices.filter { x[it].isFinite() && y[it].isFinite() }
    val mx = rows.sumOf { x[it] } / rows.size
    val my = rows.sumOf { y[it] } / rows.size
    var xx = 0.0
    var yy = 0.0
    var xy = 0.0
    for (i in rows) { xx += (x[i] - mx) * (x[i] - mx); yy += (y[i] - my) * (y[i] - my); xy += (x[i] - mx) * (y[i] - my) }
    return if (xx > 0 && yy > 0) (xy / sqrt(xx) / sqrt(yy)).coerceIn(-1.0, 1.0) else Double.NaN
}

/** A correlation matrix: a cell for each two of [variables], with their [correlation] in color and as a number. Blue is positive and red is negative. */
public fun <T> CartesianScope.correlationMatrix(data: List<T>, variables: List<Variable<T>>) {
    val n = variables.size
    require(n >= 2) { "a correlation matrix needs 2 variables or more, got $n" }
    val columns = variables.map { v -> DoubleArray(data.size) { v.value(data[it]) } }
    val places = (0 until n).map { it + 0.5 }
    equalAspect()
    if (colormap == null) colormap = Colormap.RdBu
    colorRange(-1.0, 1.0)
    xAxis { limits(0.0, n.toDouble()); ticks(places, variables.map { it.name }) }
    yAxis { limits(0.0, n.toDouble()); ticks(places, variables.map { it.name }.asReversed()) }
    class Cell(val row: Int, val column: Int, val r: Double)
    val cells = (0 until n * n).map { Cell(it / n, it % n, if (it / n == it % n) 1.0 else correlation(columns[it / n], columns[it % n])) }
    fun text(r: Double): String {
        if (r.isNaN()) return "–"
        val h = abs(r * 100).roundToInt()
        return (if (r < 0 && h > 0) "−" else "") + "${h / 100}." + (h % 100).toString().padStart(2, '0')
    }
    shape(cells, { c ->
        val x = c.column.toDouble()
        val y = n - 1.0 - c.row
        PlotShape(listOf(listOf(doubleArrayOf(x, y, x + 1, y, x + 1, y + 1, x, y + 1))))
    }) {
        colorBy { it.r }
        label { text(it.r) }
        describe { "${variables[it.row].name} and ${variables[it.column].name}: ${text(it.r)}" }
        showLabels()
        showInLegend = false
    }
}
