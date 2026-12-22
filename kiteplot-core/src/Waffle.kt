/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot

import io.github.yuroyami.kiteplot.format.NumberFormat
import kotlin.math.floor

/**
 * A waffle chart: a grid of small squares that shows shares of a whole. Each square stands for the same amount, so people can count
 * instead of comparing angles as in a pie.
 *
 * Rows with the same [category] count together. The squares fill the grid from the bottom, row by row. Their numbers are rounded
 * so they always fill the grid, which means a very small category can have none.
 *
 * @param rows the number of squares from bottom to top.
 * @param columns the number of squares from left to right.
 */
public fun <T> CartesianScope.waffle(
    data: List<T>, value: (T) -> Double, category: (T) -> String, rows: Int = 10, columns: Int = 10, style: ShapeScope<String>.() -> Unit = {},
) {
    require(rows >= 1 && columns >= 1) { "a waffle needs one row and one column or more, got $rows and $columns" }
    val sums = LinkedHashMap<String, Double>()
    for (row in data) {
        val v = value(row)
        require(!(v < 0)) { "a waffle needs values of 0 or more, got $v for ${category(row)}" }
        if (v.isFinite()) sums[category(row)] = (sums[category(row)] ?: 0.0) + v
    }
    val counts = apportion(sums.values.toDoubleArray(), rows * columns)
    val whole = sums.values.sum()
    val names = sums.keys.toList()
    val firsts = counts.runningFold(0) { a, b -> a + b }
    equalAspect()
    xAxis { hide(); limits(0.0, columns.toDouble()) }
    yAxis { hide(); limits(0.0, rows.toDouble()) }
    val number = NumberFormat.significant(3)
    shape(names, { name ->
        val k = names.indexOf(name)
        PlotShape((firsts[k] until firsts[k + 1]).map { cell ->
            val x = (cell % columns).toDouble()
            val y = (cell / columns).toDouble()
            listOf(doubleArrayOf(x + GAP, y + GAP, x + 1 - GAP, y + GAP, x + 1 - GAP, y + 1 - GAP, x + GAP, y + 1 - GAP))
        })
    }) {
        colorBy { it }
        lineWidth(0f)
        describe { "$it: ${if (whole > 0) number.format(sums.getValue(it) / whole * 100) else "0"}%" }
        style()
    }
}

private const val GAP = 0.06

/** Whole numbers with the sum [total], as close to the shares of [values] as they can be. The largest rests round up. */
internal fun apportion(values: DoubleArray, total: Int): List<Int> {
    val sum = values.sum()
    if (!(sum > 0)) return values.map { 0 }
    val exact = values.map { it / sum * total }
    val counts = exact.map { floor(it).toInt() }.toMutableList()
    val byRest = values.indices.sortedByDescending { exact[it] - counts[it] }
    for (k in 0 until total - counts.sum()) counts[byRest[k % byRest.size]]++
    return counts
}
