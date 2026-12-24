/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot

import io.github.yuroyami.kiteplot.color.Colormap
import io.github.yuroyami.kiteplot.interact.PlotAction
import io.github.yuroyami.kiteplot.interact.PlotView
import io.github.yuroyami.kiteplot.pipeline.PlotPipeline
import io.github.yuroyami.kiteplot.scene.RasterImage
import io.github.yuroyami.kiteplot.scene.RectBatch
import io.github.yuroyami.kiteplot.scene.Scene
import io.github.yuroyami.kiteplot.scene.TextRun
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

@OptIn(ExperimentalKitePlotApi::class)
class HeatmapTest {
    private val gray = Colormap.of("gray", listOf(io.github.yuroyami.kiteplot.color.PlotColor.Black, io.github.yuroyami.kiteplot.color.PlotColor.White))

    private fun Scene.image(): RasterImage = layers.first { it.id == "marks" }.items.filterIsInstance<RasterImage>().single()

    // Row 0 is the lowest y, so a grid whose top row is bright shows bright at the top of the image.
    @Test
    fun theRowsOfARasterFollowTheYAxis() {
        val grid = ValueGrid.of(2, 2) { _, row -> row }
        val up = plot { colormap = gray; raster(grid) }.let { PlotPipeline().scene(it, 300f, 200f) }.image()
        assertEquals(2, up.pixelWidth)
        assertEquals(-1, up.pixels[0], "the top left pixel is the brightest")
        assertEquals(0xFF000000.toInt(), up.pixels[2])
        val down = plot { colormap = gray; raster(grid); yAxis { reverse() } }.let { PlotPipeline().scene(it, 300f, 200f) }.image()
        assertEquals(0xFF000000.toInt(), down.pixels[0], "a reversed y axis puts the lowest row on top")
    }

    // A colorbar at the bottom of a narrow plot lies flat, so the panel keeps its height.
    @Test
    fun aColorbarAtTheBottomLeavesRoomForThePanel() {
        val pipeline = PlotPipeline()
        pipeline.scene(plot { raster(ValueGrid.of(2, 2) { c, r -> c + r }) }, 300f, 200f)
        val panel = pipeline.last!!.panel
        assertTrue(panel.height > 100f, "panel $panel")
    }

    @Test
    fun aRasterFillsThePanelAndAZoomCopiesOnlyTheCellsInView() {
        val grid = ValueGrid.of(100, 50) { c, r -> c + r }
        val spec = plot { raster(grid, x = 0.0..10.0, y = -5.0..5.0) }
        val pipeline = PlotPipeline()
        val full = pipeline.scene(spec, 400f, 300f)
        val panel = pipeline.last!!.panel
        val img = full.image()
        assertEquals(100 to 50, img.pixelWidth to img.pixelHeight)
        assertEquals(panel.left, img.destination.left, 0.01f)
        assertEquals(panel.bottom, img.destination.bottom, 0.01f)
        val zoomed = pipeline.scene(spec, 400f, 300f, view = PlotView.Initial.reduce(PlotAction.ZoomToBox(0.0, 0.0, 0.5, 0.5), pipeline.last!!.axes)).image()
        assertTrue(zoomed.pixelWidth <= 51 && zoomed.pixelHeight <= 26, "zoomed ${zoomed.pixelWidth} × ${zoomed.pixelHeight}")
    }

    @Test
    fun aLogNormPutsTheMiddleColorbarLabelAtTheGeometricMean() {
        val grid = ValueGrid.of(5, 1) { c, _ -> listOf(1, 10, 100, 1000, 10000)[c] }
        val scene = PlotPipeline().scene(plot { raster(grid, norm = ColorNorm.Log) }, 400f, 300f)
        val labels = scene.layers.first { it.id == "legend" }.items.filterIsInstance<TextRun>().map { it.text }
        assertTrue("100" in labels, "labels $labels")
    }

    @Test
    fun tilesFillTheirBandsAndHoverShowsTheValue() {
        data class Cell(val day: String, val hour: String, val count: Int)
        val cells = listOf(Cell("Mon", "AM", 3), Cell("Mon", "PM", 7), Cell("Tue", "AM", 1), Cell("Tue", "PM", 9))
        val spec = plot { tile(cells, x = { it.day }, y = { it.hour }, value = { it.count }) }
        val pipeline = PlotPipeline()
        val scene = pipeline.scene(spec, 400f, 300f)
        val rects = scene.layers.first { it.id == "marks" }.items.filterIsInstance<RectBatch>().single()
        assertEquals(16, rects.rects.size)
        // Neighbors touch: the right edge of the first column is the left edge of the second.
        val rights = (0 until 4).map { rects.rects[it * 4 + 2] }.toSet()
        val lefts = (0 until 4).map { rects.rects[it * 4] }.toSet()
        assertTrue(rights.any { r -> lefts.any { kotlin.math.abs(it - r) < 0.01f } }, "lefts $lefts rights $rights")
        assertNotEquals(rects.fills[0], rects.fills[3])
        val hit = assertNotNull(pipeline.last!!.nearest((rects.rects[12] + rects.rects[14]) / 2, (rects.rects[13] + rects.rects[15]) / 2))
        assertTrue(hit.text.endsWith("9"), hit.text)
    }

    @Test
    fun hoverOnARasterGivesTheCellValue() {
        val grid = ValueGrid.of(4, 4) { c, r -> c * 10 + r }
        val pipeline = PlotPipeline()
        pipeline.scene(plot { raster(grid) }, 400f, 300f)
        val panel = pipeline.last!!.panel
        // Column 3, row 0: the right end, at the bottom.
        val hit = assertNotNull(pipeline.last!!.nearest(panel.right - 2f, panel.bottom - 2f))
        assertEquals(3, hit.row)
        assertTrue(hit.text.endsWith("30"), hit.text)
    }

    @Test
    fun bin2dCountsTheRowsOfEachCellAndLeavesEmptyCellsBlank() {
        val pts = listOf(0.0 to 0.0, 0.1 to 0.1, 0.9 to 0.9, 1.0 to 1.0, 1.0 to 0.0, Double.NaN to 0.5)
        val built = io.github.yuroyami.kiteplot.pipeline.Builder.build(
            plot { bin2d(pts, x = { it.first }, y = { it.second }, bins = 2) }, io.github.yuroyami.kiteplot.theme.Theme.KiteLight,
        )
        val layer = built.layers.single()
        assertEquals(3, layer.n, "three of the four cells have rows")
        val byCell = (0 until layer.n).associate { (layer.xStart!![it] to layer.yMin!![it]) to layer.colorKeys!!.numbers!![it] }
        assertEquals(2.0, byCell[0.0 to 0.0]); assertEquals(2.0, byCell[0.5 to 0.5]); assertEquals(1.0, byCell[0.5 to 0.0])
        val scene = PlotPipeline().scene(plot { bin2d(pts, x = { it.first }, y = { it.second }, bins = 2) }, 300f, 300f)
        val rects = scene.layers.first { it.id == "marks" }.items.filterIsInstance<RectBatch>().single()
        assertEquals(12, rects.rects.size)
        assertEquals(2, rects.fills.toSet().size, "counts of 1 and 2 get two colors")
    }

    @Test
    fun hexbinPutsEachRowInTheNearestHexagon() {
        val rnd = kotlin.random.Random(5)
        val pts = List(500) { rnd.nextDouble(0.0, 10.0) to rnd.nextDouble(0.0, 6.0) } + listOf(0.0 to 0.0, 10.0 to 6.0)
        val layer = io.github.yuroyami.kiteplot.pipeline.Builder.build(
            plot { hexbin(pts, x = { it.first }, y = { it.second }, bins = 5) }, io.github.yuroyami.kiteplot.theme.Theme.KiteLight,
        ).layers.single()
        val (sx, sy) = layer.hexagons!!.let { it.width to it.height }
        assertEquals(2.0, sx); assertEquals(2.0, sy, "ny = round(5 / sqrt 3) = 3 rows over 6 units")
        val cx = layer.x!!.numbers!!; val cy = layer.y!!.numbers!!
        assertEquals(502.0, layer.colorKeys!!.numbers!!.sum())
        // Every center of both lattices, in cell units, and the count each should get by brute force.
        val all = (0..10).flatMap { i -> (0..6).map { j -> i / 2.0 to j / 2.0 } }.filter { (u, v) -> (u * 2).toInt() % 2 == (v * 2).toInt() % 2 }
        val expected = HashMap<Pair<Double, Double>, Int>()
        for ((x, y) in pts) {
            val u = x / sx; val v = y / sy
            val best = all.minBy { (a, b) -> (u - a) * (u - a) + 3 * (v - b) * (v - b) }
            expected[best.first * sx to best.second * sy] = (expected[best.first * sx to best.second * sy] ?: 0) + 1
        }
        val actual = (0 until layer.n).associate { (cx[it] to cy[it]) to layer.colorKeys!!.numbers!![it].toInt() }
        assertEquals(expected, actual)
        val scene = PlotPipeline().scene(plot { hexbin(pts, x = { it.first }, y = { it.second }, bins = 5) }, 300f, 300f)
        @OptIn(ExperimentalKitePlotApi::class)
        val mesh = scene.layers.first { it.id == "marks" }.items.filterIsInstance<io.github.yuroyami.kiteplot.scene.TriangleMesh>().single()
        assertEquals(layer.n * 4, mesh.triangleCount)
    }

    @Test
    fun anImageKeepsItsTopRowAtTheTopAndHasNoColorbar() {
        // Red top left, green top right, blue bottom left, white bottom right.
        val px = intArrayOf(0xFFFF0000.toInt(), 0xFF00FF00.toInt(), 0xFF0000FF.toInt(), 0xFFFFFFFF.toInt())
        val scene = io.github.yuroyami.kiteplot.pipeline.PlotPipeline().scene(plot { image(px, 2, 2) }, 300f, 300f)
        val img = scene.layers.first { it.id == "marks" }.items.filterIsInstance<io.github.yuroyami.kiteplot.scene.RasterImage>().single()
        assertEquals(px.toList(), img.pixels.toList())
        assertTrue(scene.layers.none { it.id == "legend" }, "an image has no colorbar")
        fun width(spec: io.github.yuroyami.kiteplot.PlotSpec) = io.github.yuroyami.kiteplot.pipeline.PlotPipeline().scene(spec, 300f, 300f)
            .layers.first { it.id == "marks" }.items.filterIsInstance<io.github.yuroyami.kiteplot.scene.RasterImage>().single().destination.width
        val alone = width(plot { image(px, 2, 2, x = 10.0..14.0, y = 0.0..1.0) })
        val half = width(plot { image(px, 2, 2, x = 10.0..14.0, y = 0.0..1.0); point(listOf(18.0 to 0.5), x = { it.first }, y = { it.second }) })
        assertTrue(half in alone * 0.4f..alone * 0.6f, "the picture covers its data range: $half of $alone")
    }

    @Test
    fun wideTilesAreCrispAndThinOnesAreSmooth() {
        fun batch(columns: Int) = PlotPipeline().scene(plot { tile(List(columns) { it }, x = { it }, y = { 0 }, value = { it }) }, 300f, 200f)
            .layers.flatMap { it.items }.filterIsInstance<io.github.yuroyami.kiteplot.scene.RectBatch>().single { it.count == columns }
        assertTrue(batch(10).isCrisp)
        // A cell thinner than a pixel can vanish without smooth edges.
        assertTrue(!batch(1_000).isCrisp)
    }
}
