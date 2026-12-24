/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot

import io.github.yuroyami.kiteplot.color.Colormap
import io.github.yuroyami.kiteplot.data.stream.TimeSeriesRing
import io.github.yuroyami.kiteplot.pipeline.PlotPipeline
import io.github.yuroyami.kiteplot.scene.RasterImage
import io.github.yuroyami.kiteplot.scene.Scene
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

@OptIn(ExperimentalKitePlotApi::class)
class StreamRasterTest {
    private val map = Colormap.Viridis

    // Sample t has the time 10 * t, and row r holds a value from 0 to 1.
    private fun value(t: Int, r: Int) = ((t * 7 + r * 13) % 50) / 50f
    private fun TimeSeriesRing.fill(from: Int, to: Int) = also { for (t in from until to) append(t * 10L, FloatArray(channels) { r -> value(t, r) }) }
    private fun Scene.images() = layers.first { it.id == "marks" }.items.filterIsInstance<RasterImage>()

    /** The color that the images show at a scene point. */
    private fun Scene.colorAt(x: Float, y: Float): Int? = images().lastOrNull { x >= it.destination.left && x < it.destination.right && y >= it.destination.top && y < it.destination.bottom }?.let {
        val c = ((x - it.destination.left) / it.destination.width * it.pixelWidth).toInt()
        val r = ((y - it.destination.top) / it.destination.height * it.pixelHeight).toInt()
        it.pixels[r * it.pixelWidth + c]
    }

    @Test
    fun eachSampleIsOneColumnAndChannelZeroIsTheLowestRow() {
        val ring = TimeSeriesRing(2_000, 4).fill(0, 500)
        val pipeline = PlotPipeline()
        val scene = pipeline.scene(plot { streamRaster(ring, window = 1_000, values = 0.0..1.0) }, 640f, 300f)
        val panel = pipeline.last!!.panel
        // The window ends at the newest sample, and a column covers the ten time units up to its sample.
        for (back in listOf(0, 1, 37, 99)) for (r in 0 until 4) {
            val x = panel.right - (back + 0.5f) * panel.width / 100
            val y = panel.bottom - (r + 0.5f) * panel.height / 4
            assertEquals(map.map(value(499 - back, r).toDouble()).argb, scene.colorAt(x, y), "column $back from the right, row $r")
        }
        val hit = assertNotNull(pipeline.last!!.nearest(panel.right - 1.5f * panel.width / 100, panel.bottom - 1f))
        assertTrue(hit.text.endsWith(value(498, 0).toString()), hit.text)
        assertTrue(pipeline.last!!.summary.startsWith("Live"), pipeline.last!!.summary)
    }

    @Test
    fun theNewestSampleCanSitOnTheLeftAndTimeCanRunDown() {
        val ring = TimeSeriesRing(2_000, 4).fill(0, 500)
        fun color(back: Int, r: Int) = map.map(value(499 - back, r).toDouble()).argb
        val pipeline = PlotPipeline()
        val left = pipeline.scene(plot { xAxis { reverse() }; streamRaster(ring, window = 1_000, values = 0.0..1.0) }, 640f, 300f)
        val a = pipeline.last!!.panel
        for (back in listOf(0, 3, 98)) for (r in 0 until 4) {
            assertEquals(color(back, r), left.colorAt(a.left + (back + 0.5f) * a.width / 100, a.bottom - (r + 0.5f) * a.height / 4), "left: column $back, row $r")
        }
        val down = pipeline.scene(plot { flip(); streamRaster(ring, window = 1_000, values = 0.0..1.0) }, 640f, 400f)
        val b = pipeline.last!!.panel
        val newestOnTop = down.colorAt(b.left + b.width / 8, b.top + 1f) == color(0, 0)
        for (back in listOf(0, 3, 98)) for (r in 0 until 4) {
            val y = (back + 0.5f) * b.height / 100
            assertEquals(color(back, r), down.colorAt(b.left + (r + 0.5f) * b.width / 4, if (newestOnTop) b.top + y else b.bottom - y), "down: column $back, row $r")
        }
    }

    @Test
    fun aNewSampleDrawsOnlyTheNewestChunkAgain() {
        val ring = TimeSeriesRing(5_000, 8).fill(0, 1_000)
        val pipeline = PlotPipeline()
        val spec = plot { streamRaster(ring, window = 4_000, values = 0.0..1.0) }
        var before = pipeline.scene(spec, 640f, 300f).images().map { it.pixels }
        assertTrue(before.size in 3..13, "${before.size} images")
        for (t in 1_000 until 1_200) {
            ring.fill(t, t + 1)
            val now = pipeline.scene(spec, 640f, 300f).images().map { it.pixels }
            assertTrue(now.count { p -> before.none { it === p } } <= 2, "sample $t made new images")
            before = now
        }
    }

    @Test
    fun noSpaceShowsBetweenTheImages() {
        val ring = TimeSeriesRing(5_000, 2).fill(0, 3_333)
        val images = PlotPipeline().scene(plot { streamRaster(ring, window = 7_777, values = 0.0..1.0) }, 631f, 300f).images()
        assertTrue(images.size > 2)
        images.zipWithNext { a, b ->
            val column = a.destination.width / a.pixelWidth
            assertTrue(a.destination.right - b.destination.left in column - 1f..column + 1f, "one column of the next image lies under it")
        }
    }

    @Test
    fun aPixelWithManySamplesShowsTheHighestOne() {
        val ring = TimeSeriesRing(100_000, 1)
        for (t in 0 until 60_000) ring.append(t.toLong(), if (t == 41_234) 1f else 0f)
        val pipeline = PlotPipeline()
        val scene = pipeline.scene(plot { streamRaster(ring, window = 50_000, values = 0.0..1.0) }, 640f, 300f)
        assertTrue(scene.images().sumOf { it.pixelWidth } <= 640)
        assertEquals(1, scene.images().sumOf { image -> image.pixels.count { it == map.map(1.0).argb } })
        val panel = pipeline.last!!.panel
        val image = scene.images().single { i -> i.pixels.any { it == map.map(1.0).argb } }
        val x = image.destination.left + (image.pixels.indexOf(map.map(1.0).argb) + 0.5f) * image.destination.width / image.pixelWidth
        assertTrue(abs(x - (panel.left + panel.width * (41_234 - 9_999) / 50_000)) < 2f)
    }

    @Test
    fun aPauseStaysEmptyAndTheOldSamplesOfAFullRingGoAway() {
        val ring = TimeSeriesRing(128, 2)
        for (t in 0L until 100L) ring.append(t, floatArrayOf(0f, 1f))
        for (t in 200L until 300L) ring.append(t, floatArrayOf(0f, 1f))
        val pipeline = PlotPipeline()
        val scene = pipeline.scene(plot { streamRaster(ring, window = 300, values = 0.0..1.0) }, 640f, 300f)
        val panel = pipeline.last!!.panel
        fun at(t: Float) = scene.colorAt(panel.left + panel.width * (t + 1) / 300f, panel.top + 5f)
        assertNotNull(at(250.5f))
        assertNotNull(at(90.5f))
        assertEquals(null, at(150.5f), "the pause")
        assertEquals(null, at(20.5f), "no longer in the ring")
    }

    @Test
    fun wrongRangesGiveAClearError() {
        val ring = TimeSeriesRing(128, 2)
        assertFailsWith<IllegalArgumentException> { plot { streamRaster(ring, window = 300, values = 1.0..0.0) } }
        assertFailsWith<IllegalArgumentException> { plot { streamRaster(ring, window = 300, values = 0.0..1.0, norm = ColorNorm.Log) } }
        assertTrue(plot { streamRaster(ring, window = 300, values = 0.0..1.0) }.isLive)
        PlotPipeline().scene(plot { streamRaster(ring, window = 300, values = 0.0..1.0) }, 640f, 300f)
    }
}
