/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.gallery

import io.github.yuroyami.kiteplot.PlotSpec
import io.github.yuroyami.kiteplot.area
import io.github.yuroyami.kiteplot.finance.Indicators
import io.github.yuroyami.kiteplot.finance.Order
import io.github.yuroyami.kiteplot.finance.depthChart
import io.github.yuroyami.kiteplot.finance.kagiChart
import io.github.yuroyami.kiteplot.finance.pointAndFigureChart
import io.github.yuroyami.kiteplot.finance.renkoChart
import io.github.yuroyami.kiteplot.finance.volumeProfileChart
import io.github.yuroyami.kiteplot.line
import io.github.yuroyami.kiteplot.plot
import kotlin.random.Random

fun bollingerBands(): PlotSpec {
    val bands = Indicators.bollinger(prices)
    val days = prices.indices.toList()
    return plot {
        title = "Price with Bollinger bands"
        area(days, x = { day(it) }, y = { bands.upper[it] }) { yMin { bands.lower[it] }; name = "Two deviations"; alpha(0.3f) }
        line(days, x = { day(it) }, y = { bands.middle[it] }) { name = "Mean of 20 days"; sharesColor() }
        line(days, x = { day(it) }, y = { prices[it] }) { name = "Price" }
        yAxis { includeZero = false }
    }
}

fun renkoBricks(): PlotSpec = plot {
    title = "Renko, one brick for each 3 points"
    renkoChart(prices, size = 3.0)
}

fun kagiLines(): PlotSpec = plot {
    title = "Kagi, a turn after 5 points"
    kagiChart(prices, reversal = 5.0)
}

fun pointAndFigurePlot(): PlotSpec = plot {
    title = "Point and figure"
    pointAndFigureChart(prices, box = 1.5)
}

fun volumeAtPrice(): PlotSpec {
    val random = Random(12)
    return plot {
        title = "Volume at each price"
        volumeProfileChart(prices, DoubleArray(prices.size) { random.nextDouble(10.0, 100.0) })
    }
}

fun orderBook(): PlotSpec {
    val random = Random(4)
    val bids = List(40) { Order(price = 100 - 0.1 * (it + 1), size = random.nextDouble(1.0, 9.0)) }
    val asks = List(40) { Order(price = 100 + 0.1 * (it + 1), size = random.nextDouble(1.0, 9.0)) }
    return plot {
        title = "Order book"
        depthChart(bids, asks)
    }
}
