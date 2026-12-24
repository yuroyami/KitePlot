/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot

import io.github.yuroyami.kiteplot.data.Signal
import io.github.yuroyami.kiteplot.interact.DrawingTool
import io.github.yuroyami.kiteplot.interact.PlotAction
import io.github.yuroyami.kiteplot.interact.PlotDrawing
import io.github.yuroyami.kiteplot.interact.PlotView
import io.github.yuroyami.kiteplot.interact.ViewRange
import io.github.yuroyami.kiteplot.lod.CountGrid
import io.github.yuroyami.kiteplot.lod.SignalCounts
import io.github.yuroyami.kiteplot.lod.SignalIndex
import io.github.yuroyami.kiteplot.pipeline.PlotFrame
import io.github.yuroyami.kiteplot.pipeline.PlotPipeline
import io.github.yuroyami.kiteplot.scene.PolylineBatch
import io.github.yuroyami.kiteplot.scene.RasterImage
import io.github.yuroyami.kiteplot.scene.Scene
import io.github.yuroyami.kiteplot.scene.TextRun
import kotlin.math.abs
import kotlin.math.floor
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.microseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

@OptIn(ExperimentalKitePlotApi::class)
class SignalTest {
    private fun Scene.marks() = layers.first { it.id == "marks" }.items
    private fun noise(n: Int, seed: Int = 5): FloatArray = Random(seed).let { r -> FloatArray(n) { if (it % 1013 == 7) Float.NaN else (r.nextFloat() + r.nextFloat() - 1f) * 3f } }

    @Test
    fun theIndexFindsTheSameRangeAsAFullScan() {
        val samples = noise(70_000)
        val index = SignalIndex(samples)
        val rnd = Random(1)
        val q = FloatArray(2)
        repeat(400) {
            val a = rnd.nextInt(samples.size)
            val b = rnd.nextInt(a, samples.size + 1)
            index.query(a, b, q)
            val part = samples.copyOfRange(a, b).filter { !it.isNaN() }
            assertEquals(part.minOrNull() ?: Float.POSITIVE_INFINITY, q[0])
            assertEquals(part.maxOrNull() ?: Float.NEGATIVE_INFINITY, q[1])
        }
    }

    private fun check(grid: CountGrid, samples: FloatArray, from: Int, to: Int, low: Double, high: Double) {
        val c0 = from ushr grid.shift
        val c1 = (to - 1) ushr grid.shift
        val r0 = floor(low / grid.rowHeight).toLong()
        val r1 = floor(high / grid.rowHeight).toLong()
        val want = HashMap<Pair<Int, Long>, Int>()
        for (i in samples.indices) if (!samples[i].isNaN()) want.merge(i ushr grid.shift, floor(samples[i] / grid.rowHeight).toLong())
        for (c in c0..c1) for (r in r0..r1) assertEquals(want[c to r] ?: 0, grid.at(c, r), "column $c, row $r")
    }

    private fun HashMap<Pair<Int, Long>, Int>.merge(c: Int, r: Long) { this[c to r] = (this[c to r] ?: 0) + 1 }

    @Test
    fun theCountsAreExactAndAPanCountsOnlyTheNewSamples() {
        val samples = noise(200_000)
        val counts = SignalCounts(samples, SignalIndex(samples))
        val a = counts.grid(20_000, 100_000, 9, 0.125, -2.0, 2.0, null)
        check(a, samples, 20_000, 100_000, -2.0, 2.0)
        val before = counts.read
        val b = counts.grid(30_000, 110_000, 9, 0.125, -2.1, 1.8, a)
        check(b, samples, 30_000, 110_000, -2.1, 1.8)
        assertTrue(counts.read - before <= 11_000, "read ${counts.read - before} samples")
        assertTrue(b === counts.grid(40_000, 100_000, 9, 0.125, -2.0, 1.5, b))
        // A wide view adds up the counts of blocks and reads no samples again.
        val read = counts.read
        check(counts.grid(0, samples.size, 15, 0.0625, -3.0, 3.0, null), samples, 0, samples.size, -3.0, 3.0)
        check(counts.grid(0, samples.size, 14, 0.001, -2.0, 2.0, null), samples, 0, samples.size, -2.0, 2.0)
        assertEquals(read, counts.read)
    }

    @Test
    fun aSmallSignalDrawsEachSampleAndAGap() {
        val s = Signal(floatArrayOf(1f, 3f, Float.NaN, 2f, 5f), start = 10.0, step = 2.0)
        val line = PlotPipeline().scene(plot { signal(s) }, 400f, 300f).marks().single() as PolylineBatch
        assertEquals(8, line.points.size)
        assertContentEquals(intArrayOf(0, 2), line.starts)
        val same = PlotPipeline().scene(plot { line(listOf(1.0, 3.0, 0.0, 2.0, 5.0).withIndex().toList(), x = { 10.0 + it.index * 2 }, y = { if (it.index == 2) null else it.value }) }, 400f, 300f)
        assertContentEquals((same.marks().single() as PolylineBatch).points, line.points)
    }

    @Test
    fun aLongSignalKeepsItsPeaksAndTheZoomFitsTheValuesInView() {
        val samples = FloatArray(3_000_000) { (it % 100) / 100f }
        samples[1_234_567] = 50f
        samples[2_500_000] = -7f
        val spec = plot { signal(Signal(samples)) }
        val pipeline = PlotPipeline()
        val f = pipeline.frame(spec, 600f, 300f)
        val points = (f.scene.marks().single() as PolylineBatch).points
        assertTrue(points.size < 40_000, "${points.size}")
        assertTrue("lowest −7 at 2,500,000, highest 50 at 1,235,000, last 0.99" in f.summary && "(x)" !in f.summary, f.summary)
        val y = f.plotY(50.0)
        assertTrue(points.indices.any { it % 2 == 1 && abs(points[it] - y) < 0.01f })
        val zoomed = pipeline.frame(spec, 600f, 300f, view = PlotView.Initial.zoomedTo(ViewRange(100_000.0, 200_000.0), null))
        assertEquals(1.0, zoomed.valueAt(0.0), 0.1)
        assertEquals(0.0, zoomed.valueAt(1.0), 0.1)
        // The tooltip has the range of the pixel, and near by the value of one sample.
        val hit = assertNotNull(f.nearest((f.panel.left + f.panel.right) / 2, f.plotY(0.5)))
        assertTrue("from 0 to 0.99" in hit.text, hit.text)
        assertNull(f.nearest((f.panel.left + f.panel.right) / 2, f.plotY(30.0)))
        assertEquals(1, f.atX(f.panel.left + 50f).size)
        val close = pipeline.frame(spec, 600f, 300f, view = PlotView.Initial.zoomedTo(ViewRange(500.0, 510.0), null))
        assertTrue(close.atX((close.panel.left + close.panel.right) / 2).single().text.endsWith("505, 0.05"), close.atX((close.panel.left + close.panel.right) / 2).single().text)
    }

    @Test
    fun aDenseSignalDrawsAsAnImageAndAZoomBringsTheLineBack() {
        val spec = plot { signal(Signal(noise(300_000)), density = ColorNorm.EqualHistogram) { name = "noise" } }
        val pipeline = PlotPipeline(densityThreshold = 50_000)
        val full = pipeline.scene(spec, 400f, 300f)
        val image = full.marks().single() as RasterImage
        assertTrue(image.pixelWidth in 130..400 && image.pixelHeight in 100..300, "${image.pixelWidth} by ${image.pixelHeight}")
        assertTrue(full.layers.first { it.id == "legend" }.items.filterIsInstance<TextRun>().any { it.text == "noise (density)" })
        // The middle of the values is the busiest, so it has the end of the colormap.
        val panel = pipeline.last!!.panel
        assertTrue(abs(image.destination.left - panel.left) < 30 && abs(image.destination.right - panel.right) < 30, "${image.destination} in $panel")
        val zoomed = pipeline.scene(spec, 400f, 300f, view = PlotView.Initial.zoomedTo(ViewRange(1000.0, 2000.0), null))
        assertTrue(zoomed.marks().single() is PolylineBatch)
        val log = plot { signal(Signal(noise(300_000)), density = ColorNorm.Log); xAxis { log() } }
        assertTrue(PlotPipeline(densityThreshold = 50_000).scene(log, 400f, 300f).marks().single() is PolylineBatch, "a log axis has no even cells")
    }

    @Test
    fun aSignalOnATimeAxisAndOnAFlippedReversedPlot() {
        val start = Instant.parse("2026-03-01T12:00:00Z")
        val f = PlotPipeline().frame(plot { signal(Signal(noise(48_000), start, (1_000_000.0 / 48_000).microseconds)) }, 500f, 300f)
        assertTrue(f.summary.contains("12:00"), f.summary)
        val whole = PlotPipeline().frame(plot { signal(Signal(noise(100), start, 1.seconds)); flip(); xAxis { reverse() } }, 500f, 300f)
        assertTrue(whole.scene.marks().single() is PolylineBatch)
        val image = PlotPipeline(densityThreshold = 1000).scene(plot { signal(Signal(FloatArray(60_000) { it / 1000f }), density = ColorNorm.Linear); flip(); xAxis { reverse() } }, 500f, 300f).marks().single() as RasterImage
        // x runs down the screen from its low end, so the ramp goes from the top left to the bottom right.
        fun filled(row: Int) = (0 until image.pixelWidth).first { image.pixels[row * image.pixelWidth + it] != 0 }
        assertTrue(filled(2) + image.pixelWidth / 2 < filled(image.pixelHeight - 3), "${filled(2)} and ${filled(image.pixelHeight - 3)}")
    }

    @Test
    fun wrongSignalsAreRefusedAndMissingOnesDraw() {
        assertFailsWith<IllegalArgumentException> { Signal(FloatArray(0)) }
        assertFailsWith<IllegalArgumentException> { Signal(FloatArray(2), step = 0.0) }
        PlotPipeline().scene(plot { signal(Signal(FloatArray(10) { Float.NaN })) }, 400f, 300f)
        PlotPipeline(densityThreshold = 10).scene(plot { signal(Signal(FloatArray(40_000) { 4f }), density = ColorNorm.Log) }, 400f, 300f)
        PlotPipeline().scene(plot { signal(Signal(FloatArray(1) { 4f }), density = ColorNorm.Log) }, 400f, 300f)
    }

    @Test
    fun theColorsOfADenseScatterFollowTheNorm() {
        val rnd = Random(3)
        val pts = List(20_000) { rnd.nextDouble() * rnd.nextDouble() to rnd.nextDouble() * rnd.nextDouble() }
        fun pixels(norm: ColorNorm?) = (PlotPipeline(densityThreshold = 1_000).scene(plot { point(pts, x = { it.first }, y = { it.second }) { norm?.let { density(it) } } }, 200f, 150f).marks().single() as RasterImage).pixels
        assertContentEquals(pixels(null), pixels(ColorNorm.Log))
        val all = ColorNorm.entries.map { pixels(it) }
        assertEquals(3, all.map { it.toList() }.distinct().size)
        // Each norm gives a color to the same cells.
        assertEquals(1, all.map { p -> p.map { it != 0 } }.distinct().size)
    }

    // The value at a share of the height, from the top.
    private fun PlotFrame.valueAt(share: Double): Double {
        val y = (panel.top + 0.01f + share * (panel.height - 0.02f)).toFloat()
        return ((drawingDrag(DrawingTool.HorizontalLine, panel.left + 1, y, 0f)!!.tap() as PlotAction.SetDrawings).drawings.single() as PlotDrawing.HorizontalLine).at.y
    }

    private fun PlotFrame.plotY(value: Double): Float {
        val top = valueAt(0.0)
        return (panel.top + 0.01f + (value - top) / (valueAt(1.0) - top) * (panel.height - 0.02f)).toFloat()
    }
}
