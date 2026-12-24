/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.three

import io.github.yuroyami.kiteplot.ValueGrid
import io.github.yuroyami.kiteplot.scene.PointBatch
import io.github.yuroyami.kiteplot.scene.RasterImage
import io.github.yuroyami.kiteplot.scene.Scene
import io.github.yuroyami.kiteplot.scene.TriangleMesh
import io.github.yuroyami.kiteplot.theme.Theme
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotSame
import kotlin.test.assertSame
import kotlin.test.assertTrue

class Renderer3DTest {
    private class Recorder(private val draws: Boolean = true) : Renderer3D {
        val frames = ArrayList<Frame3D>()
        override fun render(frame: Frame3D): IntArray? {
            frames += frame
            return if (draws) IntArray(frame.width * frame.height) else null
        }
    }

    private fun Scene.marks() = layers.first { it.id == "marks" }.items

    @Test
    fun theMatrixPutsAPointWhereThePlotWithoutARendererDrawsIt() {
        val spec = plot3D {
            title = "Two"
            point(listOf(0.0, 1.0), x = { it }, y = { it * it }, z = { 1 - it })
        }
        for (view in listOf(View3D(), View3D(azimuth = 20.0, elevation = 50.0, zoom = 1.7, panX = 0.1, panY = -0.2, projection = Projection3D.Perspective()))) {
            val drawn = spec.toScene(401f, 300f, view).marks().filterIsInstance<PointBatch>().flatMap { b -> List(b.count) { b.points[it * 2] to b.points[it * 2 + 1] } }
            val frame = Recorder().also { spec.toScene(401f, 300f, view, renderer = it, pixelScale = 1.5f) }.frames.single()
            assertEquals(602, frame.width)
            assertEquals(450, frame.height)
            val m = frame.matrix
            val p = frame.shapes.points.single().positions
            for (i in 0 until 2) {
                fun row(r: Int) = m[r] * p[i * 3] + m[4 + r] * p[i * 3 + 1] + m[8 + r] * p[i * 3 + 2] + m[12 + r]
                val x = (row(0) / row(3) + 1) / 2 * frame.width / frame.pixelScale
                val y = (1 - row(1) / row(3)) / 2 * frame.height / frame.pixelScale
                assertTrue(drawn.any { (a, b) -> a in x - 0.01f..x + 0.01f && b in y - 0.01f..y + 0.01f }, "$x, $y is not in $drawn")
                assertTrue(row(2) / row(3) in -1f..1f)
            }
        }
    }

    @Test
    fun aTurnKeepsTheShapesAndAnotherThemeMakesNewOnes() {
        val spec = plot3D { surface(ValueGrid.of(4, 4) { c, r -> c + r }) }
        val r = Recorder()
        spec.toScene(200f, 200f, renderer = r)
        spec.toScene(200f, 200f, View3D.Top, renderer = r)
        spec.toScene(200f, 200f, theme = Theme.KiteDark, renderer = r)
        assertSame(r.frames[0].shapes, r.frames[1].shapes)
        assertNotSame(r.frames[0].shapes, r.frames[2].shapes)
    }

    @Test
    fun aHoleHasNoTriangleAndEveryNumberIsFinite() {
        val r = Recorder()
        val scene = plot3D {
            surface(ValueGrid.of(5, 4) { c, r -> if (c == 2 && r == 1) Float.NaN else c + r })
            line(listOf(0.0, 1.0, null, 2.0, 3.0), x = { it }, y = { 0 }, z = { 0 })
        }.toScene(200f, 100f, renderer = r)
        val shapes = r.frames.single().shapes
        val mesh = shapes.meshes.single()
        assertEquals((24 - 6) * 3, mesh.indices.size)
        assertTrue(7 !in mesh.indices && mesh.positions.all { it.isFinite() } && mesh.normals!!.all { it.isFinite() })
        assertEquals(2 * 6, shapes.lines.single().positions.size)
        val image = scene.marks().single() as RasterImage
        assertEquals(200, image.pixelWidth)
        assertEquals(200f, image.destination.right)
    }

    @Test
    fun aRendererThatCanNotDrawLeavesTheSortedTriangles() {
        val spec = plot3D { surface(ValueGrid.of(4, 4) { c, r -> c + r }) }
        assertTrue(spec.toScene(200f, 200f, renderer = Recorder(draws = false)).marks().first() is TriangleMesh)
        assertFailsWith<IllegalArgumentException> { spec.toScene(200f, 200f, pixelScale = 0f) }
    }
}
