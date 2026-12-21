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
import kotlin.time.measureTime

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
        val panel = assertNotNull(pipeline.panel)
        assertTrue(panel.height > 100f, "panel $panel")
    }

    @Test
    fun aRasterFillsThePanelAndAZoomCopiesOnlyTheCellsInView() {
        val grid = ValueGrid.of(100, 50) { c, r -> c + r }
        val spec = plot { raster(grid, x = 0.0..10.0, y = -5.0..5.0) }
        val pipeline = PlotPipeline()
        val full = pipeline.scene(spec, 400f, 300f)
        val panel = assertNotNull(pipeline.panel)
        val img = full.image()
        assertEquals(100 to 50, img.pixelWidth to img.pixelHeight)
        assertEquals(panel.left, img.destination.left, 0.01f)
        assertEquals(panel.bottom, img.destination.bottom, 0.01f)
        val zoomed = pipeline.scene(spec, 400f, 300f, view = PlotView.Initial.reduce(PlotAction.ZoomToBox(0.0, 0.0, 0.5, 0.5))).image()
        assertTrue(zoomed.pixelWidth <= 51 && zoomed.pixelHeight <= 26, "zoomed ${zoomed.pixelWidth} × ${zoomed.pixelHeight}")
    }

    @Test
    fun aMillionCellGridBuildsFast() {
        val grid = ValueGrid.of(1000, 1000) { c, r -> kotlin.math.sin(c / 30.0) * kotlin.math.cos(r / 40.0) }
        val spec = plot { raster(grid) }
        PlotPipeline().scene(plot { raster(ValueGrid.of(10, 10) { c, _ -> c }) }, 400f, 300f)
        val took = measureTime { PlotPipeline().scene(spec, 800f, 600f) }
        println("1000 × 1000 raster scene: $took")
        assertTrue(took.inWholeMilliseconds < 500, "took $took")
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
        val hit = assertNotNull(pipeline.nearest((rects.rects[12] + rects.rects[14]) / 2, (rects.rects[13] + rects.rects[15]) / 2))
        assertTrue(hit.text.endsWith("9"), hit.text)
    }

    @Test
    fun hoverOnARasterGivesTheCellValue() {
        val grid = ValueGrid.of(4, 4) { c, r -> c * 10 + r }
        val pipeline = PlotPipeline()
        pipeline.scene(plot { raster(grid) }, 400f, 300f)
        val panel = assertNotNull(pipeline.panel)
        // Column 3, row 0: the right end, at the bottom.
        val hit = assertNotNull(pipeline.nearest(panel.right - 2f, panel.bottom - 2f))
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
}
