/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.gallery

import io.github.yuroyami.kiteplot.FigureSpec
import io.github.yuroyami.kiteplot.PlotSpec
import io.github.yuroyami.kiteplot.Variable
import io.github.yuroyami.kiteplot.colorBy
import io.github.yuroyami.kiteplot.correlationMatrix
import io.github.yuroyami.kiteplot.density2d
import io.github.yuroyami.kiteplot.errorEllipse
import io.github.yuroyami.kiteplot.facetWrap
import io.github.yuroyami.kiteplot.hexbin
import io.github.yuroyami.kiteplot.pairPlot
import io.github.yuroyami.kiteplot.plot
import io.github.yuroyami.kiteplot.point
import io.github.yuroyami.kiteplot.smooth
import kotlin.random.Random

fun scatterWithFit(): PlotSpec = plot {
    title = "Longer flippers, heavier penguins"
    point(penguins, x = { it.flipper }, y = { it.mass }) { colorBy { it.species }; size(5f) }
    smooth(penguins, x = { it.flipper }, y = { it.mass }) { colorBy { it.species } }
    xAxis { title = "Flipper length (mm)" }
    yAxis { title = "Body mass (g)" }
}

fun bubbleChart(): PlotSpec {
    class City(val name: String, val rent: Double, val pay: Double, val people: Double, val coast: Boolean)

    val random = Random(19)
    val cities = List(26) {
        val rent = random.nextDouble(8.0, 26.0)
        City("City ${'A' + it}", rent, 1500 + rent * 95 + random.normal(0.0, 260.0), random.nextDouble(0.1, 4.0), it % 3 == 0)
    }
    return plot {
        title = "Rent and pay by city"
        point(cities, x = { it.rent }, y = { it.pay }) {
            sizeBy { it.people }
            colorBy { if (it.coast) "Coast" else "Inland" }
            alpha(0.7f)
            describe { it.name }
        }
        xAxis { title = "Rent per square meter" }
        yAxis { title = "Pay per month"; includeZero = false }
    }
}

fun hexbinChart(): PlotSpec {
    val random = Random(13)
    val stars = List(12_000) { random.normal(0.0, 1.0).let { a -> a to a * a * 0.6 + random.normal(0.0, 0.6) } }
    return plot {
        title = "12,000 points as hexagons"
        hexbin(stars, x = { it.first }, y = { it.second }, bins = 28)
    }
}

fun densityMap(): PlotSpec = plot {
    title = "Where the penguins are"
    density2d(penguins, x = { it.flipper }, y = { it.bill }, filled = true)
    point(penguins, x = { it.flipper }, y = { it.bill }) { size(2.5f) }
    xAxis { title = "Flipper length (mm)" }
    yAxis { title = "Bill length (mm)" }
}

fun errorEllipses(): PlotSpec = plot {
    title = "95% of each species"
    errorEllipse(penguins, x = { it.flipper }, y = { it.bill }, group = { it.species })
    point(penguins, x = { it.flipper }, y = { it.bill }) { colorBy { it.species }; size(4f) }
}

fun facets(): FigureSpec = facetWrap(penguins, by = { it.species }, columns = 3, title = "One panel for each species") { part ->
    point(part, x = { it.flipper }, y = { it.mass }) { colorBy { it.island }; size(4f) }
}

fun scatterMatrix(): FigureSpec = pairPlot(
    penguins,
    listOf(Variable("Flipper") { it.flipper }, Variable("Bill") { it.bill }, Variable("Mass") { it.mass }),
    group = { it.species },
)

fun correlations(): PlotSpec = plot {
    title = "Correlations"
    correlationMatrix(penguins, listOf(Variable("Flipper") { it.flipper }, Variable("Bill") { it.bill }, Variable("Mass") { it.mass }))
}
