/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.benchmarks

import io.github.yuroyami.kiteplot.ColorNorm
import io.github.yuroyami.kiteplot.PlotSpec
import io.github.yuroyami.kiteplot.TableRow
import io.github.yuroyami.kiteplot.bar
import io.github.yuroyami.kiteplot.colorBy
import io.github.yuroyami.kiteplot.data.DataTable
import io.github.yuroyami.kiteplot.data.DoubleColumn
import io.github.yuroyami.kiteplot.data.Signal
import io.github.yuroyami.kiteplot.data.stream.TimeSeriesRing
import io.github.yuroyami.kiteplot.interact.PlotView
import io.github.yuroyami.kiteplot.interact.ViewRange
import io.github.yuroyami.kiteplot.line
import io.github.yuroyami.kiteplot.mark
import io.github.yuroyami.kiteplot.markOf
import io.github.yuroyami.kiteplot.pipeline.PlotPipeline
import io.github.yuroyami.kiteplot.plot
import io.github.yuroyami.kiteplot.point
import io.github.yuroyami.kiteplot.render.raster.RasterRenderer
import io.github.yuroyami.kiteplot.render.raster.toPng
import io.github.yuroyami.kiteplot.signal
import io.github.yuroyami.kiteplot.stream
import kotlin.math.sin
import kotlin.random.Random

/** One thing that a plot does again and again. [frame] does it once, and its argument counts up from 0. */
class Scenario(val name: String, val frames: Int, val frame: (Int) -> Unit)

private class Row(val x: Double, val y: Double, val group: String)

private fun rows(n: Int): List<Row> = Random(1).let { rnd -> List(n) { Row(it.toDouble(), rnd.nextDouble(), "g${it % 3}") } }

private fun wave(n: Int): DataTable = Random(2).let { rnd ->
    DataTable.of("x" to DoubleColumn(DoubleArray(n) { it.toDouble() }), "y" to DoubleColumn(DoubleArray(n) { sin(it / 5000.0) + rnd.nextDouble() / 5 }))
}

/** The part of [n] rows that a pan shows in frame [i]. */
private fun panned(i: Int, n: Int): PlotView = (0.2 + i % 100 / 1000.0).let { PlotView(x = ViewRange(n * it, n * (it + 0.3))) }

fun scenarios(): List<Scenario> {
    val thousand = rows(1_000)
    fun small(): PlotSpec = plot { line(thousand, x = { it.x }, y = { it.y }) }
    val smallSpec = small()
    val scatter = rows(10_000).let { r -> plot { point(r, x = { it.x }, y = { it.y }) { colorBy { it.group } } } }
    val million = wave(1_000_000).let { t -> plot { line(t, x = "x", y = "y") } }
    val ring = TimeSeriesRing(200_000, 8)
    val sample = FloatArray(8)
    var time = 0L
    fun push(n: Int) = repeat(n) { sample.fill((time % 300).toFloat()); ring.append(time++, sample, 0) }
    push(100_000)
    val live = plot { for (c in 0 until 8) stream(ring, window = 10_000, channel = c) }
    val changed = plot { line(rows(1_000).map { Row(it.x, 1 - it.y, it.group) }, x = { it.x }, y = { it.y }) }
    val spikes = markOf<TableRow>("spikes") {
        drawAll {
            val lines = lines()
            for (i in 0 until size) if (isShown(i)) lines.segment(x(i), y(i), x(i), panel.bottom)
        }
    }
    val batch = wave(1_000_000).let { t -> plot { mark(spikes, t, x = "x", y = "y") } }
    val cloud = Random(3).let { rnd -> DataTable.of("x" to DoubleColumn(DoubleArray(1_000_000) { rnd.nextDouble() * 1e6 }), "y" to DoubleColumn(DoubleArray(1_000_000) { rnd.nextDouble() + rnd.nextDouble() })) }
        .let { t -> plot { point(t, x = "x", y = "y") } }
    val samples = Random(4).let { rnd -> Signal(FloatArray(10_000_000) { sin(it / 50_000f) + rnd.nextFloat() / 5 }) }
    val signalLine = plot { signal(samples) }
    val signalImage = plot { signal(samples, density = ColorNorm.Log) }
    val cloudPipe = PlotPipeline(); val signalPipe = PlotPipeline(); val imagePipe = PlotPipeline()
    val batchPipe = PlotPipeline()
    val smallPipe = PlotPipeline(); val scatterPipe = PlotPipeline(); val millionPipe = PlotPipeline(); val livePipe = PlotPipeline(); val tweenPipe = PlotPipeline()
    val still = PlotPipeline().frame(plot { line(thousand, x = { it.x }, y = { sin(it.x / 50) }) }, 800f, 400f).scene
    val report = plot {
        title = "Sales"
        val days = rows(60)
        bar(days, x = { it.x }, y = { 2 + it.y })
        line(days, x = { it.x }, y = { 3 + sin(it.x / 9) })
        point(days, x = { it.x }, y = { 3 + sin(it.x / 9) })
    }
    return listOf(
        Scenario("first frame of a line with 1,000 points", 100) { PlotPipeline().frame(small(), 800f, 400f) },
        Scenario("pan of a line with 1,000 points", 200) { smallPipe.frame(smallSpec, 800f, 400f, view = panned(it, 1_000)) },
        Scenario("pan of 10,000 points in three colors", 60) { scatterPipe.frame(scatter, 800f, 400f, view = panned(it, 10_000)) },
        Scenario("pan of a line with 1,000,000 points", 60) { millionPipe.frame(million, 800f, 400f, view = panned(it, 1_000_000)) },
        Scenario("pan of a density image of 1,000,000 points", 20) { cloudPipe.frame(cloud, 800f, 400f, view = panned(it, 1_000_000)) },
        Scenario("pan of a signal with 10,000,000 samples", 60) { signalPipe.frame(signalLine, 800f, 400f, view = panned(it, 10_000_000)) },
        Scenario("pan of a density image of 10,000,000 samples", 60) { imagePipe.frame(signalImage, 800f, 400f, view = panned(it, 10_000_000)) },
        Scenario("batch mark with 1,000,000 rows", 10) { batchPipe.frame(batch, 800f + it % 2, 400f) },
        Scenario("live frame of 8 channels at 10 kHz", 200) { push(166); livePipe.frame(live, 800f, 400f) },
        Scenario("frame between two lines with 1,000 points", 100) { tweenPipe.tween(smallSpec, changed, (it % 98 + 1) / 100.0, 800f, 400f) },
        Scenario("pixels of a smooth line with 1,000 points", 20) { RasterRenderer.renderToPixelBuffer(still) },
        Scenario("PNG file of 800 by 600 pixels", 20) { report.toPng(800f, 600f) },
    )
}
