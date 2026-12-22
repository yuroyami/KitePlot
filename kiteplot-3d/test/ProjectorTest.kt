/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.three

import io.github.yuroyami.kiteplot.scene.SceneRect
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ProjectorTest {
    private val panel = SceneRect(10f, 20f, 310f, 220f)

    private fun at(view: View3D, x: Double, y: Double, z: Double): DoubleArray =
        DoubleArray(3).also { Projector(view, panel).project(x, y, z, it) }

    @Test
    fun theNamedViewsPointTheAxesTheRightWay() {
        val o = at(View3D.Top, 0.0, 0.0, 0.0)
        assertEquals(160.0, o[0], 1e-9); assertEquals(120.0, o[1], 1e-9)
        val topX = at(View3D.Top, 0.5, 0.0, 0.0); val topY = at(View3D.Top, 0.0, 0.5, 0.0)
        assertTrue(topX[0] > o[0] + 1); assertEquals(o[1], topX[1], 1e-9)
        assertTrue(topY[1] < o[1] - 1); assertEquals(o[0], topY[0], 1e-9)
        val frontX = at(View3D.Front, 0.5, 0.0, 0.0); val frontZ = at(View3D.Front, 0.0, 0.0, 0.5)
        assertTrue(frontX[0] > o[0] + 1); assertTrue(frontZ[1] < o[1] - 1)
        assertTrue(at(View3D.Side, 0.0, 0.5, 0.0)[0] > o[0] + 1)
    }

    @Test
    fun theBoxStaysInThePanelAtEveryAngleAndNearerIsSmaller() {
        for (projection in listOf(Projection3D.Orthographic, Projection3D.Perspective(), Projection3D.Perspective(100.0)))
            for (azimuth in -180..180 step 15) for (elevation in -90..90 step 15) {
                val p = Projector(View3D(azimuth.toDouble(), elevation.toDouble(), projection = projection), panel)
                val out = DoubleArray(3)
                for (i in 0 until 8) {
                    p.project((i and 1) - 0.5, (i shr 1 and 1) - 0.5, (i shr 2) - 0.5, out)
                    assertTrue(out[0] in 9.999..310.001 && out[1] in 19.999..220.001, "$projection $azimuth $elevation: ${out.toList()}")
                    assertTrue(out[2] in -1.0..1.0)
                }
                p.project(p.towardX / 2, p.towardY / 2, p.towardZ / 2, out)
                val near = out[2]
                p.project(-p.towardX / 2, -p.towardY / 2, -p.towardZ / 2, out)
                assertTrue(near < out[2])
            }
    }

    @Test
    fun aViewStopsAtThePolesAndSnapsToAnAxis() {
        assertEquals(90.0, View3D(elevation = 80.0).orbited(0.0, 30.0).elevation)
        assertEquals(-170.0, View3D(azimuth = 170.0).orbited(20.0, 0.0).azimuth, 1e-9)
        assertEquals(View3D.Front, View3D(azimuth = -88.0, elevation = 2.0).snapped())
        assertEquals(View3D.Top, View3D(azimuth = -91.0, elevation = 88.0).snapped())
        assertEquals(View3D(), View3D().snapped())
    }

    @Test
    fun aZoomKeepsThePointUnderTheFinger() {
        for (projection in listOf(Projection3D.Orthographic, Projection3D.Perspective())) {
            val view = View3D(zoom = 1.5, panX = 0.1, panY = -0.2, projection = projection)
            val before = DoubleArray(3).also { Projector(view, panel).project(0.2, 0.1, 0.3, it) }
            val x = (before[0] - 160) / 300
            val y = (before[1] - 120) / 200
            val after = DoubleArray(3).also { Projector(view.zoomedAt(2.0, x, y), panel).project(0.2, 0.1, 0.3, it) }
            assertEquals(before[0], after[0], 1e-3)
            assertEquals(before[1], after[1], 1e-3)
        }
        assertEquals(100.0, View3D().zoomedAt(1e9).zoom)
    }
}
