/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot

import io.github.yuroyami.kiteplot.pipeline.PlotPipeline
import io.github.yuroyami.kiteplot.scene.PathItem
import io.github.yuroyami.kiteplot.scene.ScenePath
import io.github.yuroyami.kiteplot.scene.SemanticAnchor
import io.github.yuroyami.kiteplot.scene.TextRun
import kotlin.math.sign
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalKitePlotApi::class)
class ShapeTest {
    private class Region(val name: String, val value: Double, val shape: PlotShape)

    private fun square(x: Double, y: Double, size: Double, turned: Boolean = false): DoubleArray =
        if (turned) doubleArrayOf(x, y, x, y + size, x + size, y + size, x + size, y)
        else doubleArrayOf(x, y, x + size, y, x + size, y + size, x, y + size)

    // A square with a hole, and a region of two islands.
    private fun regions(turned: Boolean = false) = listOf(
        Region("Ring", 1.0, PlotShape(listOf(listOf(square(0.0, 0.0, 10.0), square(4.0, 4.0, 2.0, turned))))),
        Region("Islands", 2.0, PlotShape(listOf(listOf(square(12.0, 0.0, 3.0)), listOf(square(12.0, 6.0, 4.0))))),
        Region("Nothing", 3.0, PlotShape(emptyList())),
    )

    private fun spec(rows: List<Region> = regions()) = plot { equalAspect(); shape(rows, { it.shape }) { label { it.name }; colorBy { it.value } } }

    /** The direction of each ring of [path] on the scene: 1.0 or -1.0. */
    private fun directions(path: ScenePath): List<Double> {
        val rings = ArrayList<ArrayList<Float>>()
        path.forEach { verb, p ->
            if (verb == ScenePath.Verb.MoveTo) rings += ArrayList<Float>()
            if (verb != ScenePath.Verb.Close) { rings.last() += p[0]; rings.last() += p[1] }
        }
        return rings.map { r ->
            val n = r.size / 2
            sign((0 until n).sumOf { i -> val j = (i + 1) % n; (r[2 * i] * r[2 * j + 1] - r[2 * j] * r[2 * i + 1]).toDouble() })
        }
    }

    @Test
    fun aHoleRunsAgainstItsOutlineInEitherInputDirection() {
        for (turned in listOf(false, true)) {
            val paths = PlotPipeline().scene(spec(regions(turned)), 400f, 300f).layers.first { it.id == "marks" }.items.filterIsInstance<PathItem>()
            assertEquals(2, paths.size, "one path for each region that has a shape")
            val ring = directions(paths[0].path)
            assertEquals(2, ring.size)
            assertEquals(-ring[0], ring[1], "the hole")
            val islands = directions(paths[1].path)
            assertEquals(islands[0], islands[1], "two islands fill the same way")
            assertNotEquals(paths[0].fill, paths[1].fill)
        }
    }

    @Test
    fun aPointerFindsTheShapeItIsInside() {
        val pipeline = PlotPipeline()
        val scene = pipeline.scene(spec(), 400f, 300f)
        val boxes = scene.layers.flatMap { it.items }.filterIsInstance<SemanticAnchor>().map { it.bounds }
        assertEquals(2, boxes.size)
        val (ring, islands) = boxes
        val hit = { x: Float, y: Float -> pipeline.last!!.nearest(x, y) }
        assertEquals(0, hit(ring.left + ring.width * 0.1f, ring.top + ring.height * 0.5f)?.row)
        assertNull(hit(ring.left + ring.width * 0.5f, ring.top + ring.height * 0.5f), "inside the hole")
        // The islands cover y 0 to 3 and 6 to 10, so the middle of their box is sea.
        assertNull(hit(islands.left + 5f, islands.bottom - islands.height * 0.45f), "between the islands")
        val found = hit(islands.left + 5f, islands.bottom - 5f)
        assertEquals(1, found?.row)
        assertTrue("Islands" in found!!.text && "2" in found.text, found.text)
    }

    @Test
    fun aSymbolOnARegionWinsAndARegionLetsGoAtItsBorder() {
        val rows = listOf(Region("A", 1.0, PlotShape(listOf(listOf(square(0.0, 0.0, 10.0))))), Region("B", 2.0, PlotShape(listOf(listOf(square(10.0, 0.0, 10.0))))))
        val pipeline = PlotPipeline()
        pipeline.scene(plot { shape(rows, { it.shape }) { name = "regions" }; point(listOf(5.0), x = { it }, y = { 5.0 }) { name = "city" } }, 400f, 300f)
        val frame = pipeline.last!!
        val city = frame.marks.single { it.series == "city" }
        assertEquals("city", frame.nearest(city.x + 5f, city.y)?.series)
        val (a, b) = frame.marks.filter { it.series == "regions" }
        val border = (a.x + b.x) / 2
        val inA = frame.nearest(border - 3f, city.y)!!
        assertEquals(0, inA.row)
        assertEquals(1, frame.nearest(border + 3f, city.y, previous = inA)?.row, "the pointer is in the next region")
    }

    @Test
    fun screenReadersGetShapesAndCustomMarks() {
        val pipeline = PlotPipeline()
        val dot = markOf<Double>("dot") { draw { _, x, y -> circle(x, y, 3f) }; describe { "dot $it" } }
        pipeline.scene(plot { shape(regions(), { it.shape }) { label { it.name } }; mark(dot, listOf(1.0), x = { it }, y = { it }) }, 400f, 300f)
        val texts = pipeline.last!!.marks.map { it.text }
        assertEquals(3, texts.size, texts.toString())
        assertTrue("Ring" in texts[0] && "Islands" in texts[1] && texts[2] == "dot 1.0", texts.toString())
        assertEquals(3, pipeline.last!!.markBounds.size)
    }

    @Test
    fun aPointerFindsALineOfAShapeNearIt() {
        val road = PlotShape(emptyList(), listOf(doubleArrayOf(0.0, 0.0, 10.0, 10.0)))
        val pipeline = PlotPipeline()
        pipeline.scene(plot { shape(listOf(road), { it }) { name = "road" } }, 300f, 300f)
        val frame = pipeline.last!!
        val m = frame.marks.single()
        assertEquals(0f, frame.nearest(m.x, m.y)!!.distance, 0.01f)
        assertEquals(10f, frame.nearest(m.x + 14.142f, m.y, radius = 24f)!!.distance, 1.5f)
        assertNull(frame.nearest(m.x + 60f, m.y - 0f, radius = 24f))
        assertNotEquals(road, PlotShape(emptyList(), listOf(doubleArrayOf(0.0, 0.0, 10.0, 11.0))))
    }

    @Test
    fun describeGivesTheTextOfARowOfAnyMark() {
        val rows = listOf("Oslo" to 1.0, "Rome" to 2.0)
        val pipeline = PlotPipeline()
        pipeline.scene(plot { point(rows, x = { it.second }, y = { it.second }) { describe { it.first } } }, 300f, 300f)
        assertEquals(listOf("Oslo", "Rome"), pipeline.last!!.marks.map { it.text })
        pipeline.scene(plot { bar(rows, x = { it.first }, y = { it.second }) { describe { "${it.first}!" } } }, 300f, 300f)
        assertEquals(listOf("Oslo!", "Rome!"), pipeline.last!!.marks.map { it.text })
        pipeline.scene(plot { histogram(rows, x = { it.second }) { describe { "never" } } }, 300f, 300f)
        assertTrue(pipeline.last!!.marks.none { it.text == "never" }, "a bin is not one row")
    }

    @Test
    fun aLabelShowsOnlyInsideAShapeThatHasRoomForIt() {
        fun texts(name: String, size: Double) = PlotPipeline().scene(plot {
            xAxis { limits(0.0, 10.0); hide() }
            yAxis { limits(0.0, 10.0); hide() }
            shape(listOf(PlotShape(listOf(listOf(square(1.0, 1.0, size))))), { it }) { label { name }; showLabels() }
        }, 300f, 300f).layers.first { it.id == "marks" }.items.filterIsInstance<TextRun>().map { it.text }
        assertEquals(listOf("Oslo"), texts("Oslo", 5.0))
        assertEquals(emptyList(), texts("Oslo", 0.5))
        assertEquals(emptyList(), texts("A name that is far too long for its shape", 5.0))
    }

    @Test
    fun aShapeIsEqualByContentAndRefusesBadRings() {
        assertEquals(regions()[0].shape, regions()[0].shape)
        assertNotEquals(regions()[0].shape, regions()[1].shape)
        assertFailsWith<IllegalArgumentException> { PlotShape(listOf(listOf(doubleArrayOf(1.0, 2.0, 3.0)))) }
        assertFailsWith<IllegalArgumentException> { PlotShape(listOf(listOf(doubleArrayOf(1.0, Double.NaN)))) }
    }

    @Test
    fun aPlotOfEmptyShapesDraws() {
        PlotPipeline().scene(spec(listOf(regions()[2])), 200f, 200f)
        PlotPipeline().scene(spec(emptyList()), 200f, 200f)
    }
}
