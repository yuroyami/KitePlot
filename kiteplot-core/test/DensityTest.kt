/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot

import io.github.yuroyami.kiteplot.interact.PlotAction
import io.github.yuroyami.kiteplot.interact.PlotView
import io.github.yuroyami.kiteplot.lod.PointIndex
import io.github.yuroyami.kiteplot.pipeline.PlotPipeline
import io.github.yuroyami.kiteplot.scene.PointBatch
import io.github.yuroyami.kiteplot.scene.RasterImage
import io.github.yuroyami.kiteplot.scene.Scene
import io.github.yuroyami.kiteplot.scene.SemanticAnchor
import io.github.yuroyami.kiteplot.scene.TextRun
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

@OptIn(ExperimentalKitePlotApi::class)
class DensityTest {
    private fun Scene.marks() = layers.first { it.id == "marks" }.items

    @Test
    fun thePointIndexFindsTheSamePointsAsAFullScan() {
        val rnd = Random(7)
        val n = 50_000
        val xs = DoubleArray(n) { if (it % 997 == 0) Double.NaN else rnd.nextDouble(-100.0, 100.0) }
        val ys = DoubleArray(n) { rnd.nextDouble(0.0, 1.0) * rnd.nextDouble(0.0, 50.0) }
        val index = PointIndex(xs, ys)
        assertEquals(n - (0 until n).count { it % 997 == 0 }, index.size)
        repeat(200) {
            val x0 = rnd.nextDouble(-110.0, 100.0); val x1 = x0 + rnd.nextDouble(0.0, 30.0)
            val y0 = rnd.nextDouble(-5.0, 50.0); val y1 = y0 + rnd.nextDouble(0.0, 10.0)
            val expected = (0 until n).filter { xs[it] in x0..x1 && ys[it] in y0..y1 }.toSet()
            assertEquals(expected, index.query(x0, y0, x1, y1).toSet())
        }
        assertEquals(0, PointIndex(DoubleArray(0), DoubleArray(0)).query(0.0, 0.0, 1.0, 1.0).size)
    }

    @Test
    fun aDenseScatterDrawsAsDensityAndAZoomBringsThePointsBack() {
        val rnd = Random(3)
        val pts = List(5_000) { rnd.nextDouble() to rnd.nextDouble() }
        val spec = plot { point(pts, x = { it.first }, y = { it.second }) { name = "cloud" } }
        val pipeline = PlotPipeline(densityThreshold = 1_000)
        val full = pipeline.scene(spec, 400f, 300f)
        assertTrue(full.marks().single() is RasterImage, "density image")
        val legend = full.layers.first { it.id == "legend" }
        assertTrue(legend.items.filterIsInstance<TextRun>().any { it.text == "cloud (density)" })
        val anchor = full.layers.first { it.id == "semantics" }.items.filterIsInstance<SemanticAnchor>().single { it.role == "legend" }
        assertEquals("cloud", anchor.series, "the key stays the series name, so a tap still toggles it")
        // A tenth of each axis holds about 50 points, under the limit.
        val zoomed = pipeline.scene(spec, 400f, 300f, view = PlotView.Initial.reduce(PlotAction.ZoomToBox(0.4, 0.4, 0.5, 0.5), pipeline.last!!.axes))
        assertTrue(zoomed.marks().single() is PointBatch, "points again")
        assertTrue(zoomed.layers.firstOrNull { it.id == "legend" }?.items.orEmpty().filterIsInstance<TextRun>().none { "density" in it.text })
    }

    @Test
    fun hoverOnAMillionPointsReadsOnlyTheRowsNearThePointer() {
        val rnd = Random(11)
        val n = 1_000_000
        val xs = DoubleArray(n) { rnd.nextDouble() * 100 }
        val ys = DoubleArray(n) { rnd.nextDouble() * 100 }
        val table = io.github.yuroyami.kiteplot.data.DataTable.of(
            "x" to io.github.yuroyami.kiteplot.data.DoubleColumn(xs),
            "y" to io.github.yuroyami.kiteplot.data.DoubleColumn(ys),
        )
        val pipeline = PlotPipeline()
        val scene = pipeline.scene(plot { point(table, "x", "y") }, 800f, 600f)
        assertTrue(scene.marks().single() is RasterImage)
        val panel = pipeline.last!!.panel
        assertNotNull(pipeline.last!!.nearest(panel.left + 100f, panel.top + 100f))
        // Inside the data: the axes add 5% of padding around it, where no point is.
        val probes = List(2_000) { (panel.left + (0.1f + 0.8f * rnd.nextFloat()) * panel.width) to (panel.top + (0.1f + 0.8f * rnd.nextFloat()) * panel.height) }
        var found = 0
        for ((x, y) in probes) if (pipeline.last!!.nearest(x, y) != null) found++
        assertEquals(probes.size, found)
        // A count of rows, not a time, so a busy machine cannot fail this test. The pointer box holds about 0.6% of them.
        val each = pipeline.last!!.hoverRowsRead / probes.size
        assertTrue(each < n / 100, "each hover read $each rows")
    }

    @Test
    fun aZoomedMillionCountsTheSamePointsAsAFullScan() {
        val rnd = Random(12)
        val n = 150_000
        val xs = DoubleArray(n) { if (it % 501 == 3) Double.NaN else rnd.nextDouble() * 100 }
        val ys = DoubleArray(n) { if (it % 701 == 3) Double.NaN else xs[it] + rnd.nextDouble() * 10 }
        val view = PlotView.Initial.zoomedTo(io.github.yuroyami.kiteplot.interact.ViewRange(20.0, 45.0), null)
        // Half of the points only, so both layers go their own way: one sorts its rows and one is too small for it.
        fun image(from: Int, to: Int): Pair<RasterImage, String> {
            val part = io.github.yuroyami.kiteplot.data.DataTable.of("x" to io.github.yuroyami.kiteplot.data.DoubleColumn(xs.copyOfRange(from, to)), "y" to io.github.yuroyami.kiteplot.data.DoubleColumn(ys.copyOfRange(from, to)))
            val f = PlotPipeline(densityThreshold = 1_000).frame(plot { point(part, "x", "y") { density(ColorNorm.Linear) } }, 400f, 300f, view = view)
            return f.scene.marks().single() as RasterImage to f.scene.layers.first { it.id == "axes" }.items.filterIsInstance<TextRun>().joinToString { it.text }
        }
        val (all, labels) = image(0, n)
        val (some, _) = image(0, 90_000)
        val inView = xs.indices.filter { xs[it] in 20.0..45.0 && !ys[it].isNaN() }
        val lo = inView.minOf { ys[it] }; val hi = inView.maxOf { ys[it] }; val pad = (hi - lo) * 0.05
        fun filled(rows: Int, image: RasterImage) = (0 until rows).filter { xs[it] in 20.0..45.0 && !ys[it].isNaN() }.map { i ->
            val v = (ys[i] - (lo - pad)) / (hi - lo + 2 * pad)
            ((1 - v) * image.pixelHeight).toInt() * image.pixelWidth + ((xs[i] - 20.0) / 25.0 * image.pixelWidth).toInt()
        }.toSet()
        val want = filled(n, all)
        val got = all.pixels.indices.filter { all.pixels[it] != 0 }.toSet()
        assertTrue((want - got).size + (got - want).size <= 4, "${(want - got).size} and ${(got - want).size} of ${want.size}, $labels")
        assertTrue(some.pixels.count { it != 0 } < got.size)
    }
}
