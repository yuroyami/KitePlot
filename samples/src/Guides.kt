/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.samples

import io.github.yuroyami.kitefont.KiteFont
import io.github.yuroyami.kiteplot.ExperimentalKitePlotApi
import io.github.yuroyami.kiteplot.FigureSpec
import io.github.yuroyami.kiteplot.KitePlotExtensionApi
import io.github.yuroyami.kiteplot.PlotSpec
import io.github.yuroyami.kiteplot.abline
import io.github.yuroyami.kiteplot.area
import io.github.yuroyami.kiteplot.bar
import io.github.yuroyami.kiteplot.callout
import io.github.yuroyami.kiteplot.color.Colormap
import io.github.yuroyami.kiteplot.colorBy
import io.github.yuroyami.kiteplot.coord.Coordinates
import io.github.yuroyami.kiteplot.data.stream.TimeSeriesRing
import io.github.yuroyami.kiteplot.export.video.writeMp4
import io.github.yuroyami.kiteplot.facetWrap
import io.github.yuroyami.kiteplot.format.NumberFormat
import io.github.yuroyami.kiteplot.histogram
import io.github.yuroyami.kiteplot.labelOf
import io.github.yuroyami.kiteplot.line
import io.github.yuroyami.kiteplot.mark
import io.github.yuroyami.kiteplot.markOf
import io.github.yuroyami.kiteplot.math
import io.github.yuroyami.kiteplot.pipeline.toScene
import io.github.yuroyami.kiteplot.plot
import io.github.yuroyami.kiteplot.point
import io.github.yuroyami.kiteplot.render.raster.PlotAnimation
import io.github.yuroyami.kiteplot.render.raster.RasterRenderer
import io.github.yuroyami.kiteplot.render.raster.toPng
import io.github.yuroyami.kiteplot.render.raster.toWebp
import io.github.yuroyami.kiteplot.render.svg.toSvg
import io.github.yuroyami.kiteplot.scene.SceneRect
import io.github.yuroyami.kiteplot.stream
import io.github.yuroyami.kiteplot.streamRaster
import io.github.yuroyami.kiteplot.text
import io.github.yuroyami.kiteplot.text.font.PlotFontFace
import io.github.yuroyami.kiteplot.text.font.PlotFonts
import io.github.yuroyami.kiteplot.tile
import kotlin.math.cos
import kotlin.math.sin
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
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

// --8<-- [start:waterfall]
fun waterfall(): PlotSpec {
    // Each sample is one spectrum: the level of 96 frequencies in decibels.
    val spectra = TimeSeriesRing(capacity = 1_000, channels = 96)
    val levels = FloatArray(96)
    for (t in 0L until 600L) {
        spectrum(t, levels)
        spectra.append(t * 20, levels)
    }
    return plot {
        streamRaster(spectra, window = 8_000, values = -90.0..0.0, y = 0.0..24.0)
        xAxis { title = "Time (ms)" }
        yAxis { title = "Frequency (kHz)" }
        colormap = Colormap.Inferno
    }
}
// --8<-- [end:waterfall]

// Two tones that move, over noise.
private fun spectrum(t: Long, levels: FloatArray) {
    val high = 48 + 30 * sin(t / 70f)
    val low = 12 + (t % 120) / 6f
    for (i in levels.indices) {
        val noise = -80f + ((t * 7919 + i * 104729L) % 97) / 8f
        levels[i] = maxOf(noise, -5f - (i - high) * (i - high) * 1.5f, -20f - (i - low) * (i - low) * 4f)
    }
}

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

class Trial(val measured: Double, val predicted: Double, val name: String)

val trials = listOf(
    Trial(1.2, 1.5, "A1"), Trial(2.4, 2.1, "A2"), Trial(3.1, 3.6, "A3"), Trial(4.6, 4.2, "A4"),
    Trial(5.3, 5.9, "A5"), Trial(6.8, 6.1, "A6"), Trial(7.7, 8.0, "A7"),
)

// --8<-- [start:reference]
fun predictions(): PlotSpec = plot {
    abline(slope = 1.0) { name = "Perfect" }
    point(trials, x = { it.measured }, y = { it.predicted }) { name = "Trials" }
    text(trials, x = { it.measured }, y = { it.predicted }) { label { it.name }; nudge(up = 10f) }
}
// --8<-- [end:reference]

class Split(val km: Int, val time: Duration, val pulse: Int)

val splits = listOf(312, 305, 301, 299, 304, 330, 342, 318, 300, 291).mapIndexed { i, s -> Split(i + 1, s.seconds, 128 + i * 6 - (if (i in 5..6) 14 else 0)) }

// --8<-- [start:durations]
fun splitTimes(): PlotSpec = plot {
    line(splits, x = { it.km }, y = { it.time })
    point(splits, x = { it.km }, y = { it.time }) { colorBy { it.pulse } }
    colorRange(max = 170.0)
    callout(7, 342.seconds, "Steep hill", right = -70f, up = 0f)
    xAxis { title = "Kilometer" }
}
// --8<-- [end:durations]

class Station(val east: Int, val north: Int, val dust: Double)

val stations = List(8 * 5) { i -> Station(i % 8, i / 8, 6 + 9 * (i % 8) * (1 + sin(i / 8 * 1.1)) + i % 3 * 4) }

// --8<-- [start:steps]
fun airQuality(): PlotSpec = plot {
    tile(stations, x = { it.east }, y = { it.north }, value = { it.dust })
    colorSteps(listOf(0.0, 12.0, 35.0, 55.0, 90.0))
    colorUnit("µg/m³")
    colormap = Colormap.YlOrRd
}
// --8<-- [end:steps]

class MonthlySale(val month: Int, val value: Double, val kind: String)

val monthlySales = listOf("Actual", "Plan", "Last year").flatMapIndexed { k, kind -> List(12) { m -> MonthlySale(m + 1, 40 + 3.0 * m * (1 - k * 0.2) + 6 * sin(m * 0.9 + k), kind) } }

// --8<-- [start:dashes]
fun salesByKind(): PlotSpec = plot {
    line(monthlySales, x = { it.month }, y = { it.value }) {
        colorBy { it.kind }
        dashBy { it.kind }
    }
}
// --8<-- [end:dashes]

class Plays(val week: Int, val genre: String, val count: Double)

val plays = listOf("Jazz", "Rock", "Folk", "Soul").flatMapIndexed { g, genre ->
    List(40) { w -> Plays(w, genre, 30 + 18 * sin(w / (4.0 + g) + g * 1.3) + 4 * g) }
}

// --8<-- [start:streamgraph]
fun streamGraph(): PlotSpec = plot {
    area(plays, x = { it.week }, y = { it.count }) { colorBy { it.genre }; stack(centered = true) }
    yAxis { hide() }
}
// --8<-- [end:streamgraph]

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

// --8<-- [start:batch]
class Sample(val second: Double, val force: Double)

val samples = List(1_500) { Sample(it / 100.0, sin(it * 0.02) * cos(it * 0.0171) * (1 + it % 7) / 7) }

val spikes = markOf<Sample>("spikes") {
    drawAll {
        val lines = lines(width = 0.5f)
        val zero = panel.top + panel.height / 2
        for (i in 0 until size) if (isShown(i)) lines.segment(x(i), y(i), x(i), zero)
    }
}

fun spikePlot(): PlotSpec = plot {
    mark(spikes, samples, x = { it.second }, y = { it.force })
    yAxis { limits(-1.0, 1.0) }
}
// --8<-- [end:batch]

// --8<-- [start:coordinates]
/** A floor that runs away from the viewer: it gets narrower toward the top. */
@OptIn(KitePlotExtensionApi::class)
object Floor : Coordinates {
    override val isLinear get() = false

    private fun inset(v: Double, panel: SceneRect) = panel.width * 0.3 * v

    override fun forward(u: Double, v: Double, panel: SceneRect, out: FloatArray, offset: Int) {
        val inset = inset(v, panel)
        out[offset] = (panel.left + inset + u * (panel.width - 2 * inset)).toFloat()
        out[offset + 1] = (panel.bottom - v * panel.height).toFloat()
    }

    override fun inverse(x: Float, y: Float, panel: SceneRect): DoubleArray {
        val v = (panel.bottom - y).toDouble() / panel.height
        val inset = inset(v, panel)
        return doubleArrayOf((x - panel.left - inset) / (panel.width - 2 * inset), v)
    }
}

fun floorPlot(): PlotSpec = plot {
    coordinates(Floor)
    line(samples.take(600), x = { it.second }, y = { sin(it.second) })
}
// --8<-- [end:coordinates]

// --8<-- [start:export]
fun asSvg(): String = firstPlot().toSvg(width = 640f, height = 400f)

fun asPng(): ByteArray = firstPlot().toPng(width = 640f, height = 400f, pixelScale = 2f)

fun asWebp(): ByteArray = firstPlot().toWebp(width = 640f, height = 400f)   // or toJpeg

fun asGif(before: PlotSpec, after: PlotSpec): ByteArray =
    PlotAnimation.between(listOf(before, after), width = 640f, height = 400f).toGif()
// --8<-- [end:export]

// --8<-- [start:text]
@OptIn(ExperimentalKitePlotApi::class)
fun pngWithText(spec: PlotSpec, fontFile: ByteArray): ByteArray {
    val fonts = PlotFonts(PlotFontFace(KiteFont.parse(fontFile)))
    val scene = spec.toScene(640f, 400f, shaper = fonts)
    return RasterRenderer.renderToPng(fonts.outline(scene), pixelScale = 2f)
}
// --8<-- [end:text]

// --8<-- [start:video]
fun writeVideo(before: PlotSpec, after: PlotSpec, path: String) {
    PlotAnimation.between(listOf(before, after), width = 640f, height = 400f, pixelScale = 2f).writeMp4(path)
}
// --8<-- [end:video]
