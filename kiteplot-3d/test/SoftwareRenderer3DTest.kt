/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.three

import io.github.yuroyami.kiteplot.ValueGrid
import io.github.yuroyami.kiteplot.color.Colormap
import io.github.yuroyami.kiteplot.color.PlotColor
import io.github.yuroyami.kiteplot.scene.RasterImage
import kotlin.math.abs
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class SoftwareRenderer3DTest {
    private val red = PlotColor.rgb(0xFF0000)
    private val blue = PlotColor.rgb(0x0000FF)
    private val front = View3D(azimuth = 0.0, elevation = 0.0)
    private val renderer = SoftwareRenderer3D()

    private fun picture(view: View3D = front, pixelScale: Float = 1f, with: Renderer3D = renderer, block: Plot3DScope.() -> Unit): RasterImage =
        plot3D(block).toScene(200f, 160f, view, renderer = with, pixelScale = pixelScale).layers.first { it.id == "marks" }.items.single() as RasterImage

    private fun RasterImage.at(x: Int, y: Int) = PlotColor(pixels[y * pixelWidth + x])
    private fun RasterImage.isRed(x: Int, y: Int) = at(x, y).let { it.red > 150 && it.blue < 100 && it.alpha > 100 }
    private fun RasterImage.isBlue(x: Int, y: Int) = at(x, y).let { it.blue > 150 && it.red < 100 && it.alpha > 100 }

    /** A wall across the box that goes from [left] to [right] on the x axis, which points to the viewer. */
    private fun Plot3DScope.wall(left: Double, right: Double, tint: PlotColor) =
        mesh(doubleArrayOf(left, 0.0, 0.0, right, 1.0, 0.0, right, 1.0, 1.0, left, 0.0, 1.0), intArrayOf(0, 1, 2, 0, 2, 3)) { color = tint; lighting = false }

    @Test
    fun twoWallsThatCrossEachCoverTheOtherOnOneSide() {
        for (view in listOf(front, front.copy(projection = Projection3D.Perspective()))) {
            val p = picture(view) { wall(0.0, 1.0, red); wall(1.0, 0.0, blue) }
            assertTrue(p.isBlue(85, 80), "left ${p.at(85, 80)}")
            assertTrue(p.isRed(115, 80), "right ${p.at(115, 80)}")
            assertEquals(0, p.at(2, 2).alpha)
        }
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
    fun aSlantedLineIsAsWideAsItSays() {
        // Along the diagonal, a row cuts the line at 45 degrees on a square box.
        val p = picture { boxSize(1.0, 1.0, 1.0); line(listOf(0.0, 1.0), x = { 0 }, y = { it }, z = { it }) { color = blue; width = 10f } }
        val filled = (0 until p.pixelWidth).sumOf { p.at(it, 66).alpha } / 255.0
        assertEquals(10 * 1.4142, filled, 0.7)
    }

    @Test
    fun aWallCoversWhatIsBehindItAndNotWhatLiesOnIt() {
        val p = picture {
            wall(0.5, 0.5, red)
            point(listOf(0.0, 1.0), x = { it }, y = { if (it == 0.0) 0.3 else 0.5 }, z = { 0.5 }) { color = blue; size = 10f }
            point(listOf(0.5), x = { it }, y = { 0.7 }, z = { 0.5 }) { color = blue; size = 10f }
        }
        val centers = (0 until p.pixelWidth).filter { x -> (0 until p.pixelHeight).any { p.isBlue(x, it) } }
        assertTrue(centers.none { it < 90 } && centers.any { it in 95..105 } && centers.any { it > 110 }, "$centers")
    }

    @Test
    fun seeThroughWallsMixFromFarToNearInAnyOrderAndHaveNoSeam() {
        fun Plot3DScope.flat(x: Double, tint: PlotColor) = wall(x, x, tint.withAlpha(0.5f))
        val a = picture { flat(0.0, blue); flat(1.0, red) }
        val b = picture { flat(1.0, red); flat(0.0, blue) }
        assertTrue(a.pixels.contentEquals(b.pixels))
        val c = a.at(100, 70)
        // Half of the red and a quarter of the blue, out of three quarters.
        assertTrue(abs(c.alpha - 191) <= 2 && abs(c.red - 170) <= 3 && abs(c.blue - 85) <= 3, "$c")
        // The diagonal of the wall goes through here. A sample drawn twice or left out would show.
        val inside = (80..120).flatMap { x -> (50..90).map { a.at(x, it).alpha } }.toSet()
        assertEquals(1, inside.size, "$inside")
    }

    @Test
    fun theSurfaceHasNoGapsAndItsEdgeIsSmooth() {
        // From above, a wavy sheet is one full shape, so each row is full from end to end.
        val p = picture(View3D(azimuth = 20.0, elevation = 90.0)) { surface(ValueGrid.of(40, 40) { c, r -> sin(c / 6.0) * sin(r / 7.0) }) }
        for (y in 0 until p.pixelHeight) {
            val row = (0 until p.pixelWidth).filter { p.at(it, y).alpha > 0 }
            if (row.size > 10) assertTrue((row.first() + 4..row.last() - 4).all { p.at(it, y).alpha == 255 }, "row $y")
        }
        assertTrue(p.pixels.any { it ushr 24 in 1..254 })
        val rough = picture(View3D(), with = SoftwareRenderer3D(1)) { surface(ValueGrid.of(40, 40) { c, r -> sin(c / 6.0) * sin(r / 7.0) }) }
        assertTrue(rough.pixels.none { it ushr 24 in 1..254 })
        assertFailsWith<IllegalArgumentException> { SoftwareRenderer3D(0) }
    }

    @Test
    fun aSecondFrameStartsEmpty() {
        val before = picture { wall(0.0, 0.0, red) }
        picture { wall(0.0, 0.0, blue); wall(1.0, 1.0, blue) }
        assertTrue(before.pixels.contentEquals(picture { wall(0.0, 0.0, red) }.pixels))
    }

    /** A ball that is full inside [radius] and empty outside, in a cube of 21 nodes. */
    private fun Plot3DScope.ball(radius: Double, tint: PlotColor, share: Double) = volume(
        ValueCube.of(21, 21, 21) { c, r, l -> if (sqrt((c - 10.0) * (c - 10.0) + (r - 10.0) * (r - 10.0) + (l - 10.0) * (l - 10.0)) <= radius) 1 else Double.NaN },
        x = 0.0..1.0, y = 0.0..1.0, z = 0.0..1.0,
    ) { range = 0.0..1.0; colormap = Colormap.of("one", listOf(tint, tint)); opacity { share } }

    @Test
    fun aVolumeCoversAsMuchAsItSaysAndLetsTheWallBehindShow() {
        // The whole way through the cube covers half, in every direction along an edge.
        fun full(view: View3D, block: Plot3DScope.() -> Unit = {}) = picture(view) {
            boxSize(1.0, 1.0, 1.0)
            volume(ValueCube.of(5, 5, 5) { _, _, _ -> 1 }, 0.0..1.0, 0.0..1.0, 0.0..1.0) { range = 0.0..1.0; colormap = Colormap.of("one", listOf(red, red)); opacity { 0.5 } }
            block()
        }
        for (view in listOf(front, View3D(azimuth = 90.0, elevation = 0.0), View3D.Top)) full(view).at(100, 66).let { assertTrue(abs(it.alpha - 128) <= 3 && it.red > 250 && it.blue == 0, "$it") }
        full(front) { wall(0.0, 0.0, blue) }.at(100, 66).let { assertTrue(it.alpha == 255 && abs(it.red - 128) <= 3 && abs(it.blue - 127) <= 3, "$it") }
        // Half of the way ends at a wall in the middle: it covers 1 - sqrt(0.5).
        full(front) { wall(0.5, 0.5, blue) }.at(100, 66).let { assertTrue(it.alpha == 255 && abs(it.red - 75) <= 4, "$it") }
        full(front) { wall(1.0, 1.0, blue) }.at(100, 66).let { assertTrue(it.red < 6 && it.blue > 250, "$it") }
    }

    @Test
    fun emptySpaceInAVolumeIsClear() {
        val p = picture { boxSize(1.0, 1.0, 1.0); ball(5.0, red, 0.99) }
        assertTrue(p.at(100, 66).alpha > 180, "${p.at(100, 66)}")
        val filled = (0 until p.pixelWidth).count { p.at(it, 66).alpha > 40 }
        val box = (0 until 1).map { picture { boxSize(1.0, 1.0, 1.0); ball(100.0, red, 0.99) } }.single().let { b -> (0 until b.pixelWidth).count { b.at(it, 66).alpha > 40 } }
        // The ball is ten and a half to eleven nodes wide of twenty.
        assertTrue(filled.toDouble() / box in 0.45..0.6, "$filled of $box")
    }
}
