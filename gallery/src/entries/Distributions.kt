/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.gallery

import io.github.yuroyami.kiteplot.PlotSpec
import io.github.yuroyami.kiteplot.boxplot
import io.github.yuroyami.kiteplot.colorBy
import io.github.yuroyami.kiteplot.density
import io.github.yuroyami.kiteplot.ecdf
import io.github.yuroyami.kiteplot.histogram
import io.github.yuroyami.kiteplot.plot
import io.github.yuroyami.kiteplot.point
import io.github.yuroyami.kiteplot.raincloud
import io.github.yuroyami.kiteplot.ridgeline
import io.github.yuroyami.kiteplot.violin
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

fun histogramChart(): PlotSpec = plot {
    title = "Flipper length of penguins"
    histogram(penguins, x = { it.flipper }) { colorBy { it.species }; binWidth(5.0) }
    xAxis { title = "Millimeters" }
    yAxis { title = "Penguins" }
}

fun densityChart(): PlotSpec = plot {
    title = "Flipper length of penguins"
    density(penguins, x = { it.flipper }) { colorBy { it.species } }
    xAxis { title = "Millimeters" }
}

fun boxPlot(): PlotSpec = plot {
    title = "Body mass by species and island"
    boxplot(penguins, x = { it.species }, y = { it.mass }) { colorBy { it.island } }
    yAxis { title = "Grams"; includeZero = false }
}

fun violinPlot(): PlotSpec = plot {
    title = "Body mass by species"
    violin(penguins, x = { it.species }, y = { it.mass })
    yAxis { title = "Grams"; includeZero = false }
}

fun beeswarm(): PlotSpec = plot {
    title = "Every penguin once"
    point(penguins, x = { it.species }, y = { it.mass }) { colorBy { it.species }; swarm(); size(5f) }
    yAxis { title = "Grams"; includeZero = false }
}

fun raincloudPlot(): PlotSpec = plot {
    title = "Bill length by species"
    raincloud(penguins, group = { it.species }, value = { it.bill })
}

fun ridgelinePlot(): PlotSpec {
    val random = Random(53)
    val temperatures = listOf("Jan", "Mar", "May", "Jul", "Sep", "Nov").flatMapIndexed { m, month ->
        List(90) { month to 4 + 18 * sin(PI * m / 5.0) + random.normal(0.0, 3.5) }
    }
    return plot {
        title = "Temperature by month (°C)"
        ridgeline(temperatures, group = { it.first }, value = { it.second })
    }
}

fun cumulativeShare(): PlotSpec = plot {
    title = "Share of penguins up to a mass"
    ecdf(penguins, x = { it.mass }) { colorBy { it.species } }
    xAxis { title = "Grams" }
}
