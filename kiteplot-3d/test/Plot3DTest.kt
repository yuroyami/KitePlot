/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.three

import io.github.yuroyami.kiteplot.ValueGrid
import io.github.yuroyami.kiteplot.color.Colormap
import io.github.yuroyami.kiteplot.color.PlotColor
import io.github.yuroyami.kiteplot.scene.PointBatch
import io.github.yuroyami.kiteplot.scene.PolylineBatch
import io.github.yuroyami.kiteplot.scene.RasterImage
import io.github.yuroyami.kiteplot.scene.Scene
import io.github.yuroyami.kiteplot.scene.TextRun
import io.github.yuroyami.kiteplot.scene.TriangleMesh
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

class Plot3DTest {
    private val red = PlotColor.rgb(0xFF0000)
    private val blue = PlotColor.rgb(0x0000FF)
    private fun Scene.marks() = layers.first { it.id == "marks" }.items
    private fun Scene.texts() = layers.first { it.id == "labels" }.items.filterIsInstance<TextRun>()

    @Test
    fun aSurfaceHasTwoTrianglesPerCellAndAHoleForAMissingValue() {
        val full = plot3D { surface(ValueGrid.of(5, 4) { c, r -> c + r }) }.toScene(400f, 300f)
        assertEquals(4 * 3 * 2, full.marks().filterIsInstance<TriangleMesh>().sumOf { it.triangleCount })
        val hole = plot3D { surface(ValueGrid.of(5, 4) { c, r -> if (c == 2 && r == 1) Float.NaN else c + r }) }.toScene(400f, 300f)
        assertEquals(24 - 6, hole.marks().filterIsInstance<TriangleMesh>().sumOf { it.triangleCount })
    }

    @Test
    fun theNearerTriangleDrawsLastFromBothSides() {
        fun wall(x: Double) = doubleArrayOf(x, 0.0, 0.0, x, 1.0, 0.0, x, 0.0, 1.0)
        val spec = plot3D {
            mesh(wall(0.0), intArrayOf(0, 1, 2)) { color = red; lighting = false }
            mesh(wall(1.0), intArrayOf(0, 1, 2)) { color = blue; lighting = false }
        }
        fun last(view: View3D) = spec.toScene(400f, 300f, view).marks().filterIsInstance<TriangleMesh>().last().colors.last()
        assertEquals(blue.argb, last(View3D(azimuth = 10.0)))
        assertEquals(red.argb, last(View3D(azimuth = 170.0)))
    }

    @Test
    fun pointsAndLinesKeepTheirPlaceBetweenTriangles() {
        val rows = listOf(0.0, 1.0, null, 3.0, 4.0)
        val scene = plot3D {
            point(rows, x = { it }, y = { 0 }, z = { 1 })
            line(rows, x = { it }, y = { 1 }, z = { it })
        }.toScene(400f, 300f)
        assertEquals(4, scene.marks().filterIsInstance<PointBatch>().sumOf { it.count })
        assertEquals(2, scene.marks().filterIsInstance<PolylineBatch>().sumOf { it.lineCount })
    }

    @Test
    fun lightMakesASlopeDarkerThanAFaceTowardTheViewer() {
        fun color(view: View3D) = plot3D {
            mesh(doubleArrayOf(0.0, 0.0, 0.0, 1.0, 0.0, 0.0, 0.0, 1.0, 0.0), intArrayOf(0, 1, 2)) { color = red }
        }.toScene(400f, 300f, view).marks().filterIsInstance<TriangleMesh>().single().colors[0]
        assertTrue(PlotColor(color(View3D.Top)).red > PlotColor(color(View3D(elevation = 20.0))).red)
    }

    @Test
    fun theLabelsStayInThePictureAtEveryAngle() {
        val spec = plot3D {
            title = "Waves"
            xAxis { title = "East" }; yAxis { title = "North" }; zAxis { title = "Height" }
            surface(ValueGrid.of(20, 20) { c, r -> sin(c / 4.0) * r }, x = 0.0..500.0, y = -20.0..20.0)
        }
        for (azimuth in -180..180 step 20) for (elevation in -90..90 step 30) {
            val scene = spec.toScene(480f, 360f, View3D(azimuth.toDouble(), elevation.toDouble()))
            for (t in scene.texts()) {
                val b = t.bounds()
                assertTrue(b.left >= 0f && b.top >= 0f && b.right <= 480f && b.bottom <= 360f, "'${t.text}' at $azimuth, $elevation: $b")
            }
        }
        // Along an axis, that axis has no length to label.
        assertEquals(setOf("East", "Height"), spec.toScene(480f, 360f, View3D.Front).texts().map { it.text }.filter { it in setOf("East", "North", "Height") }.toSet())
    }

    @Test
    fun ticksStayInsideTheDataAndLabelsDoNotTouch() {
        val spec = plot3D { surface(ValueGrid.of(10, 10) { c, r -> sin(c + r * 1.0) }, x = -7.4..7.4, y = -7.4..7.4) }
        for (azimuth in -180..180 step 20) for (elevation in -90..90 step 15) {
            val labels = spec.toScene(480f, 360f, View3D(azimuth.toDouble(), elevation.toDouble())).texts()
            assertTrue(labels.none { it.text == "8" || it.text == "−8" }, "a tick lies outside the box: ${labels.map { it.text }}")
            for (i in labels.indices) for (j in 0 until i) {
                val a = labels[i].bounds(); val b = labels[j].bounds()
                assertTrue(a.right <= b.left || b.right <= a.left || a.bottom <= b.top || b.bottom <= a.top, "'${labels[i].text}' covers '${labels[j].text}' at $azimuth, $elevation")
            }
        }
    }

    @Test
    fun aGrownTriangleMovesItsEdgesOutAndANeedleGetsWider() {
        for (flip in listOf(false, true)) {
            fun corners(x: Float, y: Float) = if (flip) floatArrayOf(0f, 0f, x, y, 40f, 0f) else floatArrayOf(0f, 0f, 40f, 0f, x, y)
            fun ys(c: FloatArray) = c.filterIndexed { i, _ -> i % 2 == 1 }
            val wide = corners(0f, 30f).also { grow(it, 0.35f) }
            assertEquals(-0.35f, ys(wide).min(), 1e-4f)
            assertEquals(-0.35f, wide.filterIndexed { i, _ -> i % 2 == 0 }.min(), 1e-4f)
            val needle = corners(20f, 0.5f).also { grow(it, 0.35f) }
            assertTrue(ys(needle).max() - ys(needle).min() >= 0.8f, "${needle.toList()}")
            assertTrue(needle[0] >= -1.1f, "a sharp corner does not run away")
        }
        val flat = floatArrayOf(0f, 0f, 1f, 1f, 2f, 2f)
        assertEquals(flat.toList(), flat.copyOf().also { grow(it, 0.35f) }.toList())
    }

    @Test
    fun aPlotWithNoDataAndABadMeshAreHandled() {
        assertTrue(plot3D { }.toScene(300f, 200f).marks().isEmpty())
        assertTrue(plot3D { point(emptyList<Double>(), { it }, { it }, { it }) }.toScene(300f, 200f).marks().isEmpty())
        assertFailsWith<IllegalArgumentException> { plot3D { mesh(DoubleArray(9), intArrayOf(0, 1, 3)) } }
        assertFailsWith<IllegalArgumentException> { plot3D { surface(ValueGrid.of(1, 5) { _, _ -> 0 }) } }
    }

    @Test
    fun theSummaryNamesTheMarksAndTheRanges() {
        val spec = plot3D {
            title = "Path"
            zAxis { title = "Height" }
            line(listOf(0, 4), x = { it }, y = { it * 2 }, z = { it / 8.0 })
            repeat(2) { point(listOf(1), x = { it }, y = { it }, z = { 0.25 }) }
        }
        assertEquals("Path. 3D plot with 1 line, 2 point layers. x from 0 to 4. y from 0 to 8. Height from 0 to 0.5", spec.summary)
        assertEquals("Empty 3D plot", plot3D { }.summary)
    }

    private class City(val x: Double, val y: Double, val z: Double, val kind: String?, val people: Double?)

    private val cities = listOf(City(0.0, 0.0, 0.0, "a", 1.0), City(1.0, 0.0, 1.0, "b", 5.0), City(0.0, 1.0, 0.5, "a", 9.0), City(1.0, 1.0, 0.2, null, null))

    @Test
    fun pointsTakeOneColorPerCategoryWithALegend() {
        val scene = plot3D { point(cities, x = { it.x }, y = { it.y }, z = { it.z }) { colorBy { it.kind } } }.toScene(400f, 300f)
        val fills = scene.marks().filterIsInstance<PointBatch>().flatMap { it.fills.toList() }
        assertEquals(4, fills.size)
        assertEquals(3, fills.distinct().size, "a, b and the missing one")
        assertTrue(listOf("a", "b").all { name -> scene.texts().any { it.text == name } })
    }

    @Test
    fun pointsTakeAColormapForNumbersWithAColorbar() {
        val spec = plot3D { point(cities, x = { it.x }, y = { it.y }, z = { it.z }) { name = "People"; colorBy { it.people }; colormap = Colormap.Viridis } }
        val scene = spec.toScene(400f, 300f)
        val fills = scene.marks().filterIsInstance<PointBatch>().flatMap { it.fills.toList() }
        assertTrue(Colormap.Viridis.map(0.0).argb in fills && Colormap.Viridis.map(1.0).argb in fills)
        val bar = scene.layers.first { it.id == "labels" }.items.filterIsInstance<RasterImage>().single().destination
        assertTrue(bar.left >= spec.panelIn(400f, 300f).right, "the colorbar is next to the panel")
        assertTrue(scene.texts().any { it.text == "People" })
        for (t in scene.texts()) assertTrue(t.bounds().let { it.right <= 400f && it.bottom <= 300f }, t.text)
    }

    @Test
    fun aSurfaceShowsAColorbarOnlyWhenAsked() {
        fun bars(on: Boolean) = plot3D { surface(ValueGrid.of(4, 4) { c, r -> c + r }) { colorbar = on } }.toScene(400f, 300f)
            .layers.first { it.id == "labels" }.items.count { it is RasterImage }
        assertEquals(0, bars(false))
        assertEquals(1, bars(true))
        val narrow = plot3D { surface(ValueGrid.of(4, 4) { c, r -> c + r }) { colorbar = true } }.toScene(80f, 300f)
        assertTrue(narrow.layers.first { it.id == "labels" }.items.none { it is RasterImage }, "a narrow plot drops the legend")
    }

    @Test
    fun aHitFindsThePointAndItsRow() {
        val spec = plot3D { point(cities, x = { it.x }, y = { it.y }, z = { it.z }) { name = "City"; colorBy { it.kind } } }
        for (view in listOf(View3D(), View3D(azimuth = 100.0, elevation = -10.0, projection = Projection3D.Perspective()))) {
            val drawn = spec.toScene(400f, 300f, view).marks().filterIsInstance<PointBatch>().flatMap { b -> List(b.count) { b.points[it * 2] to b.points[it * 2 + 1] } }
            val rows = drawn.map { (x, y) -> spec.hitAt(x + 1f, y, 400f, 300f, view)!!.also { assertEquals(1f, it.distance, 1e-3f) }.row }
            assertEquals(listOf(0, 1, 2, 3), rows.sorted())
        }
        val (x, y) = spec.toScene(400f, 300f).marks().filterIsInstance<PointBatch>().flatMap { b -> List(b.count) { b.points[it * 2] to b.points[it * 2 + 1] } }.maxBy { it.first }
        assertTrue(spec.hitAt(x, y, 400f, 300f)!!.text.startsWith("City"))
        assertNull(spec.hitAt(2f, 2f, 400f, 300f))
    }

    @Test
    fun aSurfaceGivesTheValueUnderThePointerAndHidesThePointsBehindIt() {
        val flat = ValueGrid.of(3, 3) { c, _ -> c * 10 }
        val spec = plot3D {
            surface(flat) { name = "Slope" }
            point(listOf(-40.0), x = { 1 }, y = { 1 }, z = { it }) { name = "Under" }
        }
        val panel = spec.panelIn(400f, 300f)
        val x = (panel.left + panel.right) / 2
        val y = (panel.top + panel.bottom) / 2
        assertEquals("Slope: x 1, y 1, z 10", spec.hitAt(x, y, 400f, 300f, View3D.Top)!!.text)
        assertEquals("Under", spec.hitAt(x, y, 400f, 300f, View3D(azimuth = -90.0, elevation = -90.0))!!.series)
    }

    @Test
    fun theHitFollowsTheViewAndAgreesWithTheHeightEverywhere() {
        // Seen from above, the place under the pointer gives x and y, so the height is known.
        val spec = plot3D { surface(ValueGrid.of(60, 60) { c, r -> c + 2 * r }) { name = "Slope" } }
        for (view in listOf(View3D(azimuth = -90.0, elevation = 90.0), View3D(azimuth = -90.0, elevation = 90.0, zoom = 6.0, panX = 0.3))) {
            var found = 0
            for (x in 5 until 400 step 13) for (y in 5 until 300 step 11) {
                val hit = spec.hitAt(x.toFloat(), y.toFloat(), 400f, 300f, view) ?: continue
                val (a, b, c) = Regex("[xyz] ([0-9.]+)").findAll(hit.text).map { it.groupValues[1].toDouble() }.toList()
                assertEquals(a + 2 * b, c, 0.2, hit.text)
                found++
            }
            assertTrue(found > 100, "$found")
        }
        assertNull(spec.hitAt(2f, 2f, 400f, 300f, View3D.Top))
        assertNull(plot3D { }.hitAt(100f, 100f, 400f, 300f))
    }
}
