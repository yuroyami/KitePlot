/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot

import io.github.yuroyami.kiteplot.format.NumberFormat
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

/** Icons for a [pictogram]. An icon is a [PlotShape] in the square from 0, 0 to 1, 1, where y grows upwards. */
public object Icons {
    /** A person: a round head above a body with round shoulders. */
    public val Person: PlotShape = PlotShape(listOf(listOf(arc(0.5, 0.8, 0.17, 0.0, 2 * PI, 24)), listOf(body())))

    /** A round dot. */
    public val Dot: PlotShape = PlotShape(listOf(listOf(arc(0.5, 0.5, 0.45, 0.0, 2 * PI, 32))))

    private fun arc(x: Double, y: Double, r: Double, from: Double, to: Double, steps: Int) =
        DoubleArray(2 * steps) { k -> (from + (to - from) * (k / 2) / steps).let { if (k % 2 == 0) x + r * cos(it) else y + r * sin(it) } }

    private fun body(): DoubleArray = doubleArrayOf(0.22, 0.0, 0.78, 0.0) + arc(0.5, 0.3, 0.28, 0.0, PI, 16) + doubleArrayOf(0.22, 0.3)
}

/**
 * A pictogram: a row of icons for each category, where one icon stands for [unit]. The last icon of a row is cut when the value is
 * not a whole number of units. Rows of [data] with the same [category] count together.
 *
 * @param icon the picture to repeat, in the square from 0, 0 to 1, 1. See [Icons].
 */
public fun <T> CartesianScope.pictogram(
    data: List<T>, value: (T) -> Double, category: (T) -> String, unit: Double = 1.0, icon: PlotShape = Icons.Person, style: ShapeScope<String>.() -> Unit = {},
) {
    require(unit > 0 && unit.isFinite()) { "a pictogram needs a unit above 0, got $unit" }
    val sums = LinkedHashMap<String, Double>()
    for (row in data) {
        val v = value(row)
        require(!(v < 0)) { "a pictogram needs values of 0 or more, got $v for ${category(row)}" }
        if (v.isFinite()) sums[category(row)] = (sums[category(row)] ?: 0.0) + v
    }
    val names = sums.keys.toList()
    val most = (sums.values.maxOrNull() ?: 0.0) / unit
    require(most <= MAX_ICONS) { "a pictogram draws up to $MAX_ICONS icons in a row, got ${ceil(most)}. Use a larger unit" }
    equalAspect()
    xAxis { hide(); limits(0.0, max(1.0, ceil(most - 1e-9))) }
    yAxis {
        limits(0.0, max(1, names.size).toDouble())
        ticks(names.indices.map { names.size - it - 0.5 }, names)
        hideGrid()
    }
    val number = NumberFormat.significant(6)
    shape(names, { name ->
        val count = sums.getValue(name) / unit
        val bottom = names.size - 1 - names.indexOf(name) + (1 - ICON) / 2
        PlotShape((0 until ceil(count - 1e-9).toInt()).flatMap { k ->
            val share = count - k
            icon.parts.mapNotNull { part ->
                part.map { ring -> if (share < 1 - 1e-9) cutRight(ring, share) else ring }.takeIf { it[0].size >= 6 }?.filter { it.size >= 6 }?.map { ring ->
                    DoubleArray(ring.size) { i -> if (i % 2 == 0) k + (1 - ICON) / 2 + ring[i] * ICON else bottom + ring[i] * ICON }
                }
            }
        })
    }) {
        colorBy { it }
        lineWidth(0f)
        describe { "$it: ${number.format(sums.getValue(it))}" }
        showInLegend = false
        style()
    }
}

private const val ICON = 0.84
private const val MAX_ICONS = 1000

/** The part of [ring] that is left of x = [limit]. */
internal fun cutRight(ring: DoubleArray, limit: Double): DoubleArray {
    val out = ArrayList<Double>(ring.size + 4)
    var px = ring[ring.size - 2]
    var py = ring[ring.size - 1]
    for (i in ring.indices step 2) {
        val x = ring[i]
        val y = ring[i + 1]
        if ((px <= limit) != (x <= limit)) {
            out += limit
            out += py + (y - py) * (limit - px) / (x - px)
        }
        if (x <= limit) { out += x; out += y }
        px = x
        py = y
    }
    return out.toDoubleArray()
}
