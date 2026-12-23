/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.gallery

import io.github.yuroyami.kiteplot.FigureSpec
import io.github.yuroyami.kiteplot.FrequencyResponse
import io.github.yuroyami.kiteplot.PlotSpec
import io.github.yuroyami.kiteplot.ValueGrid
import io.github.yuroyami.kiteplot.bodePlot
import io.github.yuroyami.kiteplot.contour
import io.github.yuroyami.kiteplot.errorbar
import io.github.yuroyami.kiteplot.function
import io.github.yuroyami.kiteplot.implicit
import io.github.yuroyami.kiteplot.labelOf
import io.github.yuroyami.kiteplot.math
import io.github.yuroyami.kiteplot.parametric
import io.github.yuroyami.kiteplot.plot
import io.github.yuroyami.kiteplot.raster
import io.github.yuroyami.kiteplot.slopeField
import io.github.yuroyami.kiteplot.smithChart
import io.github.yuroyami.kiteplot.ternary
import io.github.yuroyami.kiteplot.vector
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

fun functions(): PlotSpec = plot {
    title = labelOf("A damped wave, ", math("e^{-x/4} \\cos(2x)"))
    function(0.0, 12.0, style = { name = "Wave" }) { x -> exp(-x / 4) * cos(2 * x) }
    function(0.0, 12.0, style = { name = "Envelope"; dash(4f, 4f) }) { x -> exp(-x / 4) }
}

fun errorBars(): PlotSpec {
    class Trial(val dose: Double, val effect: Double, val error: Double)

    val trials = listOf(Trial(1.0, 2.1, 0.4), Trial(2.0, 3.8, 0.5), Trial(4.0, 6.9, 0.6), Trial(8.0, 9.7, 0.9), Trial(16.0, 11.2, 1.1))
    return plot {
        title = "Effect of a dose"
        errorbar(trials, x = { it.dose }, y = { it.effect }, low = { it.effect - it.error }, high = { it.effect + it.error })
        xAxis { title = "Dose (mg)"; log(2.0) }
        yAxis { title = "Effect" }
    }
}

private val peaks = ValueGrid.of(90, 60) { column, row ->
    val x = column / 15.0 - 3
    val y = row / 10.0 - 3
    exp(-(x - 1) * (x - 1) - y * y) - 0.7 * exp(-(x + 1) * (x + 1) - (y - 1) * (y - 1))
}

fun filledContours(): PlotSpec = plot {
    title = "Two peaks"
    contour(peaks, x = -3.0..3.0, y = -3.0..3.0, count = 10, filled = true)
}

fun contourLines(): PlotSpec = plot {
    title = "Two peaks, with the height on each line"
    contour(peaks, x = -3.0..3.0, y = -3.0..3.0, count = 10, labels = true)
}

fun interference(): PlotSpec {
    val waves = ValueGrid.of(240, 160) { column, row ->
        val x = column / 20.0
        val y = row / 20.0
        sin(5 * sqrt((x - 4).pow(2) + y * y)) + sin(5 * sqrt((x - 8).pow(2) + y * y))
    }
    return plot {
        title = "Waves from two sources"
        raster(waves, x = 0.0..12.0, y = 0.0..8.0)
        equalAspect()
    }
}

fun vectorField(): PlotSpec {
    class Arrow(val x: Double, val y: Double)

    val arrows = (-6..6).flatMap { x -> (-4..4).map { y -> Arrow(x.toDouble(), y.toDouble()) } }
    return plot {
        title = "Rotation"
        vector(arrows, x = { it.x }, y = { it.y }, dx = { -it.y }, dy = { it.x }, scale = 0.12)
    }
}

fun directionField(): PlotSpec = plot {
    title = labelOf("Solution of ", math("y' = x - y"))
    slopeField(x = -3.0..3.0, y = -3.0..3.0, count = 18) { x, y -> x - y }
    function(-3.0, 3.0) { x -> x - 1 + 2 * exp(-x - 3) }
}

fun lissajous(): PlotSpec = plot {
    title = "Lissajous curve"
    parametric(0.0, 2 * PI, points = 600, x = { sin(3 * it) }, y = { sin(4 * it) })
    equalAspect()
}

fun heartCurve(): PlotSpec = plot {
    title = labelOf(math("(x^2 + y^2 - 1)^3 = x^2 y^3"))
    implicit(x = -1.5..1.5, y = -1.5..1.5) { x, y -> (x * x + y * y - 1).pow(3) - x * x * y * y * y }
    equalAspect()
}

fun ternaryPlot(): PlotSpec {
    class Soil(val sand: Double, val silt: Double, val clay: Double)

    val random = Random(2)
    val soils = List(60) { Soil(random.nextDouble(), random.nextDouble().pow(2), random.nextDouble()) }
    return plot {
        title = "Soil samples"
        ternary("Sand", "Silt", "Clay") { point(soils, { it.sand }, { it.silt }, { it.clay }) }
    }
}

fun smithPlot(): PlotSpec = plot {
    title = "Impedance of an antenna"
    smithChart {
        line(List(80) { it / 79.0 }, { 0.4 + 1.2 * it }, { -2 + 4.5 * it })
        point(listOf(0), { 1.0 }, { 0.0 })
    }
}

fun bodeDiagram(): FigureSpec {
    // The low-pass filter 1 / (1 + jw).
    val response = List(200) { i ->
        val w = 10.0.pow(-2 + 4 * i / 199.0)
        FrequencyResponse(w, 1 / (1 + w * w), -w / (1 + w * w))
    }
    return bodePlot(response, title = "Low-pass filter")
}
