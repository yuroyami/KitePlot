/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.gpu

import io.github.yuroyami.kiteplot.ValueGrid
import io.github.yuroyami.kiteplot.color.PlotColor
import io.github.yuroyami.kiteplot.scene.RasterImage
import io.github.yuroyami.kiteplot.three.Plot3DScope
import io.github.yuroyami.kiteplot.three.View3D
import io.github.yuroyami.kiteplot.three.plot3D
import io.github.yuroyami.kiteplot.three.toScene
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class WebGlRendererTest {
    private val red = PlotColor.rgb(0xFF0000)
    private val blue = PlotColor.rgb(0x0000FF)
    private val front = View3D(azimuth = 0.0, elevation = 0.0)

    private fun picture(view: View3D = front, pixelScale: Float = 1f, block: Plot3DScope.() -> Unit): RasterImage {
        val scene = plot3D(block).toScene(200f, 160f, view, renderer = assertNotNull(gpuRenderer(), "no WebGL 2 here"), pixelScale = pixelScale)
        return scene.layers.first { it.id == "marks" }.items.single() as RasterImage
    }

    private fun RasterImage.at(x: Int, y: Int) = PlotColor(pixels[y * pixelWidth + x])
    private fun RasterImage.isRed(x: Int, y: Int) = at(x, y).let { it.red > 150 && it.blue < 100 }
    private fun RasterImage.isBlue(x: Int, y: Int) = at(x, y).let { it.blue > 150 && it.red < 100 }

    /** A wall across the box that goes from [left] to [right] on the x axis, which points to the viewer. */
    private fun Plot3DScope.wall(left: Double, right: Double, tint: PlotColor) =
        mesh(doubleArrayOf(left, 0.0, 0.0, right, 1.0, 0.0, right, 1.0, 1.0, left, 0.0, 1.0), intArrayOf(0, 1, 2, 0, 2, 3)) { color = tint; lighting = false }

    @Test
    fun twoWallsThatCrossEachCoverTheOtherOnOneSide() {
        val p = picture { wall(0.0, 1.0, red); wall(1.0, 0.0, blue) }
        // The red wall is near on the right, the blue one on the left.
        assertTrue(p.isBlue(85, 80), "left ${p.at(85, 80)}")
        assertTrue(p.isRed(115, 80), "right ${p.at(115, 80)}")
        assertEquals(0, p.at(2, 2).alpha)
    }

    @Test
    fun theRowsStartAtTheTop() {
        val p = picture {
            mesh(doubleArrayOf(0.0, 0.0, 0.0, 0.0, 1.0, 0.0, 0.0, 0.5, 0.4), intArrayOf(0, 1, 2)) { color = red; lighting = false }
            point(listOf(1.0), x = { 0.0 }, y = { 0.5 }, z = { it }) { color = blue; size = 12f }
        }
        val rows = (0 until p.pixelHeight).filter { p.isBlue(100, it) }
        assertTrue(rows.isNotEmpty() && rows.last() < 80, "$rows")
        assertTrue((0 until p.pixelHeight).first { p.isRed(100, it) } > rows.last())
    }

    @Test
    fun pointsAndLinesKeepTheirSizeAtEveryPixelScale() {
        for (scale in listOf(1f, 2f)) {
            val p = picture(pixelScale = scale) {
                point(listOf(0.0, 1.0), x = { it }, y = { 0.5 }, z = { 0.5 }) { color = red; size = 20f }
                line(listOf(0.0, 1.0), x = { 0.5 }, y = { it }, z = { 0 }) { color = blue; width = 6f }
            }
            val middle = (100 * scale).toInt()
            val high = (0 until p.pixelHeight).count { p.isRed(middle, it) }
            val thick = (0 until p.pixelHeight).count { p.isBlue(middle, it) }
            assertTrue(abs(high - 20 * scale) <= 1, "point $high at $scale")
            assertTrue(abs(thick - 6 * scale) <= 1, "line $thick at $scale")
        }
    }

    @Test
    fun aWallCoversWhatIsBehindItAndNotWhatLiesOnIt() {
        val p = picture {
            mesh(doubleArrayOf(0.5, 0.0, 0.0, 0.5, 1.0, 0.0, 0.5, 1.0, 1.0, 0.5, 0.0, 1.0), intArrayOf(0, 1, 2, 0, 2, 3)) { color = red; lighting = false }
            point(listOf(0.0, 1.0), x = { it }, y = { if (it == 0.0) 0.3 else 0.5 }, z = { 0.5 }) { color = blue; size = 10f }
            point(listOf(0.5), x = { it }, y = { 0.7 }, z = { 0.5 }) { color = blue; size = 10f }
        }
        val centers = (0 until p.pixelWidth).filter { x -> (0 until p.pixelHeight).any { p.isBlue(x, it) } }
        assertTrue(centers.none { it < 90 } && centers.any { it in 95..105 } && centers.any { it > 110 }, "$centers")
    }

    @Test
    fun seeThroughWallsMixInAnyOrder() {
        fun mixed(isTurned: Boolean): PlotColor {
            fun Plot3DScope.flat(x: Double, tint: PlotColor) =
                mesh(doubleArrayOf(x, 0.0, 0.0, x, 1.0, 0.0, x, 1.0, 1.0, x, 0.0, 1.0), intArrayOf(0, 1, 2, 0, 2, 3)) { color = tint.withAlpha(0.5f); lighting = false }
            return picture { if (isTurned) { flat(1.0, red); flat(0.0, blue) } else { flat(0.0, blue); flat(1.0, red) } }.at(100, 80)
        }
        val a = mixed(false)
        assertEquals(a, mixed(true))
        // Two halves let a quarter through, and the red one is in front.
        assertTrue(abs(a.alpha - 192) <= 2 && a.red > a.blue, "$a")
    }

    @Test
    fun aSlopeIsDarkerThanAFaceTowardTheViewerAndEdgesAreSmooth() {
        fun top(view: View3D) = picture(view) { surface(ValueGrid.of(3, 3) { c, _ -> c * 0f }) { color = PlotColor.rgb(0x808080) } }
        val above = top(View3D(azimuth = 30.0, elevation = 90.0))
        assertTrue(above.at(100, 80).red > top(View3D(azimuth = 30.0, elevation = 30.0)).at(100, 80).red + 20)
        assertTrue(above.pixels.any { it ushr 24 in 1..254 })
    }

    @Test
    fun aHoleStaysOpenAndManyPlotsShareTheRenderer() {
        val p = picture(View3D(azimuth = -90.0, elevation = 90.0)) { surface(ValueGrid.of(5, 5) { c, r -> if (c == 2 && r == 2) Float.NaN else (c + r).toFloat() }) }
        assertEquals(0, p.at(100, 80).alpha)
        val specs = List(12) { i -> plot3D { surface(ValueGrid.of(3, 3) { _, _ -> 1f }) { color = if (i % 2 == 0) red else blue; lighting = false } } }
        for (round in 0 until 2) for ((i, spec) in specs.withIndex()) {
            val image = spec.toScene(200f, 160f, View3D(elevation = 90.0), renderer = gpuRenderer()).layers.first { it.id == "marks" }.items.single() as RasterImage
            assertTrue(if (i % 2 == 0) image.isRed(100, 80) else image.isBlue(100, 80), "plot $i in round $round")
        }
    }
}
