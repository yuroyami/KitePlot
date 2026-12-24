/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.render.raster

import io.github.yuroyami.imagekodec.ImageKodec
import io.github.yuroyami.kiteplot.ExperimentalKitePlotApi
import io.github.yuroyami.kiteplot.color.PlotColor
import io.github.yuroyami.kiteplot.scene.Layer
import io.github.yuroyami.kiteplot.scene.MarkerShape
import io.github.yuroyami.kiteplot.scene.PointBatch
import io.github.yuroyami.kiteplot.scene.PolylineBatch
import io.github.yuroyami.kiteplot.scene.RasterImage
import io.github.yuroyami.kiteplot.scene.RectBatch
import io.github.yuroyami.kiteplot.scene.Scene
import io.github.yuroyami.kiteplot.scene.SceneRect
import io.github.yuroyami.kiteplot.scene.Stroke
import io.github.yuroyami.kiteplot.scene.TextRun
import io.github.yuroyami.kiteplot.scene.TextStyle
import io.github.yuroyami.kiteplot.scene.Transform
import io.github.yuroyami.kiteplot.scene.TriangleMesh
import io.github.yuroyami.kiteplot.text.TextMetrics
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalKitePlotApi::class)
class RasterRendererTest {
    private val blue = PlotColor.rgb(0x2C29E2)

    private fun bars() = Scene(
        100f, 50f,
        listOf(
            Layer("bars", listOf(RectBatch(floatArrayOf(10f, 10f, 30f, 50f, 60f, 20f, 80f, 50f), intArrayOf(blue.argb)))),
            Layer("label", listOf(TextRun("x", 0f, 0f, TextStyle(), TextMetrics(7f, 9f, 3f)))),
        ),
    )

    @Test
    fun barsFillTheirPixels() {
        val result = RasterRenderer.render(bars())
        val p = result.pixels
        assertEquals(100, p.width)
        assertEquals(50, p.height)
        assertEquals(blue.argb, p.argbAt(20, 30))
        assertEquals(PlotColor.White.argb, p.argbAt(45, 30))
        // Pixel-aligned edges have no blending.
        assertEquals(blue.argb, p.argbAt(10, 10))
        assertEquals(PlotColor.White.argb, p.argbAt(30, 10))
        assertEquals(mapOf("text" to 1), result.skipped)
    }

    @Test
    fun crispRectanglesThatTouchShowNoLine() {
        val touching = RectBatch(floatArrayOf(2.3f, 2f, 10.4f, 18f, 10.4f, 2f, 19.7f, 18f), intArrayOf(blue.argb), isCrisp = true)
        for (scale in listOf(1f, 1.5f, 2.6f)) {
            val scene = Scene(24f, 20f, listOf(Layer("tiles", listOf(touching), transform = Transform.translate(0.37f, 0f))))
            val p = RasterRenderer.renderToPixelBuffer(scene, pixelScale = scale)
            val row = (0 until p.width).map { p.argbAt(it, p.height / 2) }
            assertEquals(setOf(blue.argb, PlotColor.White.argb), row.toSet(), "no blended pixel at scale $scale")
            assertEquals(1, row.zipWithNext().count { (a, b) -> a == blue.argb && b != a }, "one block at scale $scale")
        }
    }

    @Test
    fun pixelScaleDoublesTheSize() {
        val p = RasterRenderer.renderToPixelBuffer(bars(), pixelScale = 2f)
        assertEquals(200, p.width)
        assertEquals(blue.argb, p.argbAt(40, 60))
        // One inch wide at 300 dpi is 300 pixels for a 100 unit scene.
        assertEquals(3f, RasterRenderer.pixelScaleForPrint(100f, 25.4f, 300f), 1e-4f)
    }

    @Test
    fun theSameSceneGivesTheSamePngBytes() {
        val a = RasterRenderer.renderToPng(bars())
        val b = RasterRenderer.renderToPng(bars())
        assertContentEquals(a, b)
        // The bytes are pinned, so a run on another platform must match the JVM.
        assertEquals(PINNED_PNG_HASH, fnv1a(a), "PNG bytes changed: ${fnv1a(a)}")
        val decoded = ImageKodec.decode(a)
        assertEquals(100, decoded.width)
        assertEquals(blue.argb, decoded[20, 30])
    }

    @Test
    fun linesPointsAndImagesDraw() {
        val red = PlotColor.rgb(0xD41101)
        val scene = Scene(
            40f, 40f,
            listOf(
                Layer(
                    "marks",
                    listOf(
                        PolylineBatch(floatArrayOf(0f, 5.5f, 40f, 5.5f), intArrayOf(0), Stroke(red, 1f)),
                        PointBatch(MarkerShape.Square, floatArrayOf(20f, 20f), floatArrayOf(10f), intArrayOf(blue.argb)),
                        RasterImage(intArrayOf(red.argb, blue.argb, blue.argb, red.argb), 2, 2, SceneRect(30f, 30f, 40f, 40f)),
                    ),
                ),
            ),
        )
        val p = RasterRenderer.renderToPixelBuffer(scene, background = null)
        assertEquals(red.argb, p.argbAt(10, 5))
        assertEquals(0, p.argbAt(10, 15) ushr 24)
        assertEquals(blue.argb, p.argbAt(20, 20))
        // The 2 by 2 image is drawn upright: red at its top left.
        assertEquals(red.argb, p.argbAt(31, 31))
        assertEquals(blue.argb, p.argbAt(38, 31))
        assertTrue(RasterRenderer.render(scene).skipped.isEmpty())
    }

    @Test
    fun neighborTrianglesOfOneColorLeaveNoSeam() {
        // Two triangles that turn opposite ways share the diagonal of a square.
        val mesh = TriangleMesh(
            floatArrayOf(10f, 10f, 40f, 10f, 40f, 40f, 10f, 10f, 10f, 40f, 40f, 40f),
            IntArray(6) { blue.argb },
        )
        val p = RasterRenderer.render(Scene(50f, 50f, listOf(Layer("mesh", listOf(mesh))))).pixels
        for (k in 11 until 39) assertEquals(blue.argb, p.argbAt(k, k), "pixel $k, $k on the shared edge")
    }

    private fun fnv1a(bytes: ByteArray): Long {
        var h = -0x340d631b7bdddcdbL
        for (b in bytes) h = (h xor (b.toLong() and 0xFF)) * 0x100000001b3L
        return h
    }

    private companion object {
        const val PINNED_PNG_HASH = -2228393138511368059L
    }
}
