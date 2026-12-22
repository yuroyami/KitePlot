/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot

import io.github.yuroyami.kiteplot.interact.MarkKey
import io.github.yuroyami.kiteplot.interact.PlotView
import io.github.yuroyami.kiteplot.interact.ViewRange
import io.github.yuroyami.kiteplot.mark.Swarm
import io.github.yuroyami.kiteplot.pipeline.PlotPipeline
import io.github.yuroyami.kiteplot.scene.PathItem
import io.github.yuroyami.kiteplot.scene.PointBatch
import io.github.yuroyami.kiteplot.scene.PolylineBatch
import io.github.yuroyami.kiteplot.scene.RasterImage
import io.github.yuroyami.kiteplot.scene.RectBatch
import io.github.yuroyami.kiteplot.scene.Scene
import io.github.yuroyami.kiteplot.scene.ScenePath
import io.github.yuroyami.kiteplot.scene.SceneRect
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** The pointer finds each mark where it is drawn, in every coordinate system and at every size. */
class MarkGeometryTest {
    private class P(val x: Double, val y: Double, val group: String = "a")

    private fun Scene.marks() = layers.first { it.id == "marks" }.items

    @Test
    fun hoverFindsEachTileOfALargeHeatmap() {
        val side = 60
        val cells = List(side * side) { P((it % side).toDouble(), (it / side).toDouble()) }
        val p = PlotPipeline()
        val scene = p.scene(plot { tile(cells, x = { it.x }, y = { it.y }, value = { it.x + it.y }) }, 600f, 600f)
        val rects = scene.marks().filterIsInstance<RectBatch>().single().rects
        for (i in listOf(0, 1_999, 2_000, 2_001, 3_599)) {
            val hit = p.last!!.nearest((rects[4 * i] + rects[4 * i + 2]) / 2, (rects[4 * i + 1] + rects[4 * i + 3]) / 2)
            assertEquals(i, hit?.row, "tile $i")
        }
    }

    @Test
    fun aBrushSelectsEveryMarkInItsBox() {
        val rnd = Random(3)
        val rows = List(5_000) { P(rnd.nextDouble(), rnd.nextDouble()) }
        val p = PlotPipeline()
        p.scene(plot { point(rows, x = { it.x }, y = { it.y }) { name = "s" } }, 400f, 300f)
        val panel = p.last!!.panel
        assertEquals(5_000, p.last!!.marksIn(panel).size)
        val left = SceneRect(panel.left, panel.top, (panel.left + panel.right) / 2, panel.bottom)
        val keys = p.last!!.marksIn(left)
        assertTrue(keys.size in 2_300..2_700, "${keys.size} marks in the left half")
        assertTrue(rows.withIndex().filter { it.value.x < 0.4 }.all { MarkKey("s", it.index.toString()) in keys })
    }

    @Test
    fun hoverFindsASwarmPointWhereItIsDrawn() {
        val rnd = Random(1)
        val rows = List(200) { P(0.0, rnd.nextDouble()) }
        val p = PlotPipeline()
        val dots = p.scene(plot { point(rows, x = { it.group }, y = { it.y }) { swarm() } }, 400f, 300f).marks().filterIsInstance<PointBatch>().single()
        for (i in 0 until 200 step 7) {
            val hit = assertNotNull(p.last!!.nearest(dots.points[2 * i], dots.points[2 * i + 1], 3f))
            assertEquals(i, hit.row)
            assertTrue(hit.distance < 0.01f)
        }
    }

    @Test
    fun hoverFindsAJitteredPointWhereItIsDrawn() {
        val rows = List(40) { P(0.0, it.toDouble()) }
        val p = PlotPipeline()
        val dots = p.scene(plot { point(rows, x = { it.group }, y = { it.y }) { jitter(0.8f) } }, 400f, 300f).marks().filterIsInstance<PointBatch>().single()
        for (i in rows.indices) assertEquals(i, p.last!!.nearest(dots.points[2 * i], dots.points[2 * i + 1], 3f)?.row)
    }

    @Test
    fun swarmPointsTouchButNeverOverlap() {
        val rnd = Random(9)
        val along = DoubleArray(600) { rnd.nextDouble() * 300 }.also { it.sort() }
        val side = Swarm.offsets(along, 5.0)
        for (a in along.indices) for (b in 0 until a) {
            assertTrue(hypot(side[a] - side[b], along[a] - along[b]) > 5.0 - 1e-4, "$a and $b overlap")
        }
        // Each point sits as near to the center as it can: at the center, or touching another point.
        for (a in along.indices) {
            val touches = (0 until a).any { abs(hypot(side[a] - side[it], along[a] - along[it]) - 5.0) < 1e-4 }
            assertTrue(side[a] == 0.0 || touches, "point $a floats at ${side[a]}")
        }
    }

    @Test
    fun hoverFindsTheSliceOfAPie() {
        val rows = listOf(P(0.0, 3.0, "a"), P(0.0, 1.0, "b"))
        val p = PlotPipeline()
        p.scene(polarPlot { pie(rows, value = { it.y }, category = { it.group }) }, 300f, 300f)
        val panel = p.last!!.panel
        val cx = (panel.left + panel.right) / 2
        val cy = (panel.top + panel.bottom) / 2
        // The first slice covers the right half and the lower left quarter, the second one the upper left quarter.
        assertTrue("a" in assertNotNull(p.last!!.nearest(cx + 30f, cy)).text)
        assertTrue("b" in assertNotNull(p.last!!.nearest(cx - 30f, cy - 30f)).text)
        assertEquals(null, p.last!!.nearest(panel.left + 1f, panel.top + 1f))
    }

    @Test
    fun theEdgesOfStackedAreasMeetOnEveryCurve() {
        val rows = List(6) { P(it.toDouble(), listOf(1.0, 5.0, 2.0, 8.0, 3.0, 6.0)[it], "low") } + List(6) { P(it.toDouble(), 2.0 + it % 2, "high") }
        for (shape in Curve.entries) {
            val scene = PlotPipeline().scene(plot { area(rows, x = { it.x }, y = { it.y }) { colorBy { it.group }; stack(); curve(shape) } }, 400f, 300f)
            val fills = scene.marks().filterIsInstance<PathItem>().map { points(it) }
            val top = scene.marks().filterIsInstance<PolylineBatch>().first().points.toList().chunked(2)
            val under = fills[1].takeLast(top.size).reversed()
            assertEquals(top.size, under.size)
            for (k in top.indices) assertTrue(abs(top[k][0] - under[k][0]) < 0.01f && abs(top[k][1] - under[k][1]) < 0.01f, "$shape: ${top[k]} against ${under[k]}")
        }
    }

    private fun points(item: PathItem): List<List<Float>> {
        val out = ArrayList<List<Float>>()
        item.path.forEach { verb, p -> if (verb != ScenePath.Verb.Close) out += listOf(p[0], p[1]) }
        return out
    }

    @Test
    fun aMissingValueLeavesAGapInAnArea() {
        val rows = List(7) { P(it.toDouble(), if (it == 3) Double.NaN else 1.0 + it) }
        val scene = PlotPipeline().scene(plot { area(rows, x = { it.x }, y = { it.y }) }, 400f, 300f)
        assertEquals(2, scene.marks().filterIsInstance<PathItem>().size)
    }

    @Test
    fun hoverOnAFlippedHeatmapFindsTheCellThatIsDrawn() {
        val grid = ValueGrid.of(4, 3) { c, r -> r * 4 + c }
        val p = PlotPipeline()
        val scene = p.scene(plot { raster(grid); flip() }, 400f, 300f)
        val image = scene.marks().filterIsInstance<RasterImage>().single()
        val d = image.destination
        for (oy in 0 until image.pixelHeight) for (ox in 0 until image.pixelWidth) {
            val hit = assertNotNull(p.last!!.nearest(d.left + (ox + 0.5f) * d.width / image.pixelWidth, d.top + (oy + 0.5f) * d.height / image.pixelHeight))
            // x runs up the panel and y to the right.
            assertEquals(ox * 4 + (image.pixelHeight - 1 - oy), hit.row, "pixel $ox, $oy")
        }
    }

    @Test
    fun hoverStillWorksAfterAZoom() {
        val rows = List(20) { P(it.toDouble(), 1.0 + it) }
        val p = PlotPipeline()
        val view = PlotView.Initial.zoomedTo(ViewRange(4.5, 8.5), null)
        val rects = p.scene(plot { bar(rows, x = { it.x }, y = { it.y }) }, 400f, 300f, view = view).marks().filterIsInstance<RectBatch>().single().rects
        assertEquals(6, p.last!!.nearest((rects[24] + rects[26]) / 2, rects[27] - 1f)?.row)
    }
}
