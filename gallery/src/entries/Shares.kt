/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.gallery

import io.github.yuroyami.kiteplot.PieLabels
import io.github.yuroyami.kiteplot.PlotSpec
import io.github.yuroyami.kiteplot.calendarHeatmap
import io.github.yuroyami.kiteplot.gauge
import io.github.yuroyami.kiteplot.line
import io.github.yuroyami.kiteplot.pictogram
import io.github.yuroyami.kiteplot.pie
import io.github.yuroyami.kiteplot.plot
import io.github.yuroyami.kiteplot.point
import io.github.yuroyami.kiteplot.polarPlot
import io.github.yuroyami.kiteplot.rose
import io.github.yuroyami.kiteplot.tile
import io.github.yuroyami.kiteplot.waffle
import kotlin.random.Random

private val budget = listOf("Rent" to 900.0, "Food" to 420.0, "Travel" to 260.0, "Fun" to 180.0, "Books" to 60.0)

fun donutChart(): PlotSpec = polarPlot {
    title = "Budget of one month"
    innerRadius = 0.55
    pie(budget, value = { it.second }, category = { it.first }, labels = PieLabels.Outside)
}

fun waffleChart(): PlotSpec = plot {
    title = "Budget, one square for each percent"
    waffle(budget, value = { it.second }, category = { it.first })
}

fun pictogramChart(): PlotSpec {
    val commuters = listOf("Bus" to 62.0, "Bike" to 38.0, "Walk" to 25.0)
    return plot {
        title = "Way to work, one icon for 10 people"
        pictogram(commuters, value = { it.second }, category = { it.first }, unit = 10.0)
    }
}

fun gaugeChart(): PlotSpec = plot {
    title = "Battery"
    gauge(68.0, label = "68%")
}

fun radarChart(): PlotSpec {
    val skills = listOf("Speed" to 7, "Power" to 5, "Range" to 8, "Safety" to 9, "Comfort" to 6, "Price" to 4)
    return polarPlot {
        title = "Profile of a car"
        line(skills, x = { it.first }, y = { it.second })
        point(skills, x = { it.first }, y = { it.second })
    }
}

fun windRose(): PlotSpec {
    class Wind(val direction: String, val strength: String, val hours: Double)

    val random = Random(61)
    val winds = listOf("N", "NE", "E", "SE", "S", "SW", "W", "NW").flatMapIndexed { i, direction ->
        listOf("Calm", "Breeze", "Gale").map { Wind(direction, it, (if (i in 4..6) 9.0 else 3.0) + random.nextDouble(0.0, 4.0)) }
    }
    return polarPlot {
        title = "Hours of wind by direction"
        rose(winds, direction = { it.direction }, value = { it.hours }, group = { it.strength })
    }
}

fun heatmap(): PlotSpec {
    class Visits(val day: String, val hour: String, val count: Int)

    val random = Random(29)
    val visits = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun").flatMapIndexed { d, day ->
        listOf("0-4", "4-8", "8-12", "12-16", "16-20", "20-24").mapIndexed { h, hour ->
            Visits(day, hour, 10 + (if (d < 5) 40 - 12 * kotlin.math.abs(h - 3) else 15 + 5 * h) + random.nextInt(12))
        }
    }
    return plot {
        title = "Visits by day and hour"
        tile(visits, x = { it.day }, y = { it.hour }, value = { it.count })
    }
}

fun calendar(): PlotSpec {
    val random = Random(5)
    val commits = List(182) { Reading(day(it), if (it % 7 >= 5) random.nextDouble(0.0, 3.0) else random.nextDouble(2.0, 12.0)) }
    return plot {
        title = "Commits per day"
        calendarHeatmap(commits, date = { it.date }, value = { it.value })
    }
}
