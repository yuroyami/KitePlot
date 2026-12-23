/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.samples

import io.github.yuroyami.kiteplot.FigureSpec
import io.github.yuroyami.kiteplot.PlotSpec
import io.github.yuroyami.kiteplot.bar
import io.github.yuroyami.kiteplot.colorBy
import io.github.yuroyami.kiteplot.data.stream.TimeSeriesRing
import io.github.yuroyami.kiteplot.facetWrap
import io.github.yuroyami.kiteplot.format.NumberFormat
import io.github.yuroyami.kiteplot.histogram
import io.github.yuroyami.kiteplot.labelOf
import io.github.yuroyami.kiteplot.line
import io.github.yuroyami.kiteplot.mark
import io.github.yuroyami.kiteplot.markOf
import io.github.yuroyami.kiteplot.math
import io.github.yuroyami.kiteplot.plot
import io.github.yuroyami.kiteplot.render.raster.PlotAnimation
import io.github.yuroyami.kiteplot.render.raster.toPng
import io.github.yuroyami.kiteplot.render.raster.toWebp
import io.github.yuroyami.kiteplot.render.svg.toSvg
import io.github.yuroyami.kiteplot.stream
import kotlin.math.cos
import kotlin.math.sin
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import kotlinx.datetime.TimeZoneContext

class Load(val at: Instant, val share: Double)

val load = List(24 * 12) { i ->
    Load(Instant.parse("2026-03-02T00:00:00Z") + (i * 10).minutes, 0.45 + 0.3 * sin(i / 23.0) + 0.05 * cos(i * 1.7))
}

// --8<-- [start:time]
fun timeSeries(): PlotSpec = plot {
    title = "Server load"
    line(load, x = { it.at }, y = { it.share })
    xAxis { timeZone(TimeZoneContext.System.get("Europe/Paris")) }
    yAxis { format(NumberFormat.percent()) }
}
// --8<-- [end:time]

// --8<-- [start:stream]
fun livePlot(): PlotSpec {
    // Room for the last 100,000 samples of two channels.
    val ring = TimeSeriesRing(capacity = 100_000, channels = 2)
    val sample = FloatArray(2)
    for (t in 0L until 2_000L) {
        sample[0] = sin(t / 60f)
        sample[1] = cos(t / 40f) / 2
        ring.append(t, sample, 0)
    }
    return plot {
        stream(ring, window = 1_500, channel = 0)
        stream(ring, window = 1_500, channel = 1)
    }
}
// --8<-- [end:stream]

// --8<-- [start:facets]
fun facets(): FigureSpec = facetWrap(sales, by = { it.region }) { rows ->
    bar(rows, x = { it.product }, y = { it.total })
}
// --8<-- [end:facets]

// --8<-- [start:histogram]
fun distribution(): PlotSpec = plot {
    histogram(penguins, x = { it.flipper }) {
        binWidth(5.0)
        colorBy { it.species }
    }
    xAxis { title = "Flipper length (mm)" }
}
// --8<-- [end:histogram]

// --8<-- [start:math]
fun mathLabels(): PlotSpec = plot {
    title = labelOf("Decay ", math("e^{-t/\\tau}"))
    line(List(60) { it / 10.0 }, x = { it }, y = { kotlin.math.exp(-it / 2) })
    xAxis { title = labelOf("Time ", math("t")) }
}
// --8<-- [end:math]

class Wind(val lon: Double, val lat: Double, val angle: Float, val speed: Int)

val winds = List(30) { i -> Wind(i % 6 * 2.0, i / 6 * 1.5, i * 0.25f, 5 + i % 7) }

// --8<-- [start:mark]
val barb = markOf<Wind>("wind barb") {
    draw { wind, x, y -> line(x, y, x + 16f * cos(wind.angle), y - 16f * sin(wind.angle)) }
    describe { "wind ${it.speed} kn" }
}

fun windMap(): PlotSpec = plot { mark(barb, winds, x = { it.lon }, y = { it.lat }) }
// --8<-- [end:mark]

// --8<-- [start:export]
fun asSvg(): String = firstPlot().toSvg(width = 640f, height = 400f)

fun asPng(): ByteArray = firstPlot().toPng(width = 640f, height = 400f, pixelScale = 2f)

fun asWebp(): ByteArray = firstPlot().toWebp(width = 640f, height = 400f)   // or toJpeg

fun asGif(before: PlotSpec, after: PlotSpec): ByteArray =
    PlotAnimation.between(listOf(before, after), width = 640f, height = 400f).toGif()
// --8<-- [end:export]
