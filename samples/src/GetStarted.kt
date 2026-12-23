/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.samples

import io.github.yuroyami.kiteplot.PlotSpec
import io.github.yuroyami.kiteplot.bar
import io.github.yuroyami.kiteplot.colorBy
import io.github.yuroyami.kiteplot.data.Columns
import io.github.yuroyami.kiteplot.data.DataTable
import io.github.yuroyami.kiteplot.data.DoubleColumn
import io.github.yuroyami.kiteplot.hband
import io.github.yuroyami.kiteplot.line
import io.github.yuroyami.kiteplot.plot
import io.github.yuroyami.kiteplot.point
import io.github.yuroyami.kiteplot.smooth
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus

// --8<-- [start:data]
class Day(val date: LocalDate, val steps: Int)

val days = listOf(6200, 8100, 7400, 11300, 9800, 12500, 4300).mapIndexed { i, steps ->
    Day(LocalDate(2026, 3, 2).plus(DatePeriod(days = i)), steps)
}
// --8<-- [end:data]

// --8<-- [start:first]
fun firstPlot(): PlotSpec = plot {
    title = "Steps per day"
    line(days, x = { it.date }, y = { it.steps })
}
// --8<-- [end:first]

// --8<-- [start:layers]
fun layeredPlot(): PlotSpec = plot {
    title = "Steps per day"
    hband(8000.0, 12000.0) { name = "Goal" }
    line(days, x = { it.date }, y = { it.steps }) { name = "Steps" }
    point(days, x = { it.date }, y = { it.steps }) { name = "One day" }
    yAxis { title = "Steps" }
}
// --8<-- [end:layers]

class Penguin(val species: String, val flipper: Double, val mass: Double)

val penguins = listOf("Adelie" to 190.0, "Chinstrap" to 196.0, "Gentoo" to 217.0).flatMap { (species, middle) ->
    List(40) { i ->
        val spread = ((i * 37) % 40 - 20) / 20.0
        val flipper = middle + spread * 13
        Penguin(species, flipper, flipper * 49 - 5800 + ((i * 53) % 40 - 20) * 28)
    }
}

// --8<-- [start:color]
fun coloredPlot(): PlotSpec = plot {
    point(penguins, x = { it.flipper }, y = { it.mass }) { colorBy { it.species } }
    smooth(penguins, x = { it.flipper }, y = { it.mass }) { colorBy { it.species } }
    xAxis { title = "Flipper length (mm)" }
    yAxis { title = "Body mass (g)" }
}
// --8<-- [end:color]

class Sale(val region: String, val product: String, val total: Double)

val sales = listOf("North", "South", "West").flatMapIndexed { r, region ->
    listOf("Tea", "Coffee").mapIndexed { p, product -> Sale(region, product, 40.0 + r * 12 + p * 25 - r * p * 9) }
}

// --8<-- [start:table]
fun plotFromColumns(): PlotSpec {
    val table = DataTable.of(
        "region" to Columns.strings(listOf("North", "South", "West")) { it },
        "total" to DoubleColumn(doubleArrayOf(105.0, 120.0, 135.0)),
    )
    return plot { bar(table, x = "region", y = "total") }
}
// --8<-- [end:table]
