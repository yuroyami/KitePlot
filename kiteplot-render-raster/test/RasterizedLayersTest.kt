/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.render.raster

import io.github.yuroyami.kiteplot.ExperimentalKitePlotApi
import io.github.yuroyami.kiteplot.color.PlotColor
import io.github.yuroyami.kiteplot.scene.Clip
import io.github.yuroyami.kiteplot.scene.Group
import io.github.yuroyami.kiteplot.scene.Layer
import io.github.yuroyami.kiteplot.scene.MarkerShape
import io.github.yuroyami.kiteplot.scene.PointBatch
import io.github.yuroyami.kiteplot.scene.PolylineBatch
import io.github.yuroyami.kiteplot.scene.RasterImage
import io.github.yuroyami.kiteplot.scene.Scene
import io.github.yuroyami.kiteplot.scene.SceneRect
import io.github.yuroyami.kiteplot.scene.Stroke
import io.github.yuroyami.kiteplot.scene.TextRun
import io.github.yuroyami.kiteplot.scene.TextStyle
import io.github.yuroyami.kiteplot.scene.Transform
import io.github.yuroyami.kiteplot.text.TextMetrics
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertSame
import kotlin.test.assertTrue

@OptIn(ExperimentalKitePlotApi::class)
class RasterizedLayersTest {
    private val line = PolylineBatch(floatArrayOf(5f, 5f, 90f, 40f), intArrayOf(0), Stroke(PlotColor.rgb(0x2C29E2), 2f))
    private val text = TextRun("x", 0f, 9f, TextStyle(), TextMetrics(7f, 9f, 3f))

    private fun cloud(count: Int): PointBatch {
        var s = 5L
        fun next(to: Float): Float { s = (s * 1103515245 + 12345) % 2147483648; return s / 2147483648f * to }
        return PointBatch(MarkerShape.Circle, FloatArray(count * 2) { next(if (it % 2 == 0) 100f else 50f) }, floatArrayOf(4f), intArrayOf(PlotColor.rgb(0xD6336C).withAlpha(0.3f).argb))
    }

    private fun difference(a: Scene, b: Scene, scale: Float): Int {
        val p = RasterRenderer.renderToPixelBuffer(a, scale)
        val q = RasterRenderer.renderToPixelBuffer(b, scale)
        return (0 until p.height).maxOf { y -> (0 until p.width).maxOf { x -> (0..24 step 8).maxOf { abs((p.argbAt(x, y) ushr it and 255) - (q.argbAt(x, y) ushr it and 255)) } } }
    }

    @Test
    fun onlyTheHeavyItemsTurnIntoAnImageAndNothingMoves() {
        val clip = Clip.Rect(SceneRect(10f, 5f, 95f, 45f))
        val scene = Scene(100f, 50f, listOf(Layer("marks", listOf(line, cloud(300), line, text), clip), Layer("axis", listOf(line))))
        val out = scene.rasterized(dpi = 192f, limit = 100)
        val items = out.layers[0].items
        assertSame(line, items[0])
        assertTrue(assertIs<RasterImage>(items[1]).pixelWidth in 160..174)
        assertSame(line, items[2])
        assertSame(text, items[3])
        assertSame(scene.layers[1], out.layers[1])
        // Colors with alpha round once more on the way through the image.
        assertTrue(difference(scene, out, 2f) <= 3, "differs by ${difference(scene, out, 2f)}")
    }

    @Test
    fun movedAndScaledGroupsKeepTheirPlaceAndTheirResolution() {
        val group = Group(listOf(cloud(300)), Transform(0.5f, 0f, 0f, 0.5f, 20f, 10f))
        val scene = Scene(100f, 50f, listOf(Layer("panel", listOf(group), transform = Transform.translate(4f, 2f))))
        val out = scene.rasterized(dpi = 192f, limit = 100)
        val image = assertIs<RasterImage>(assertIs<Group>(out.layers[0].items[0]).items[0])
        // 100 units at half the size, with two pixels each.
        assertTrue(image.pixelWidth in 98..108, "${image.pixelWidth}")
        assertTrue(difference(scene, out, 2f) <= 3, "differs by ${difference(scene, out, 2f)}")
    }

    @Test
    fun aLightSceneStaysTheSame() {
        val scene = Scene(100f, 50f, listOf(Layer("marks", listOf(cloud(100)))))
        assertSame(scene.layers[0], scene.rasterized(limit = 100).layers[0])
        // Two batches of one kind count together.
        assertEquals(1, Scene(100f, 50f, listOf(Layer("marks", listOf(cloud(60), cloud(60))))).rasterized(limit = 100).layers[0].items.size)
    }
}
