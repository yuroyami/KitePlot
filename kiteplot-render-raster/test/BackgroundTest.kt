/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.render.raster

import io.github.yuroyami.kiteplot.color.PlotColor
import io.github.yuroyami.kiteplot.scene.Clip
import io.github.yuroyami.kiteplot.scene.Layer
import io.github.yuroyami.kiteplot.scene.RectBatch
import io.github.yuroyami.kiteplot.scene.Scene
import io.github.yuroyami.kiteplot.scene.SceneRect
import io.github.yuroyami.kiteplot.scene.Transform
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals

/** A rectangle over the whole picture takes a short way. A radius of 0 in the list turns that off, so both ways can be compared. */
class BackgroundTest {
    private val box = RectBatch(floatArrayOf(3f, 2f, 9f, 7f), intArrayOf(0x80FF0000.toInt()))

    private fun pixels(rect: FloatArray, argb: Int, isLong: Boolean, scale: Float = 1f, layer: (List<RectBatch>) -> Layer = { Layer("all", it) }): IntArray =
        RasterRenderer.renderToPixelBuffer(Scene(20f, 10f, listOf(Layer("under", listOf(box)), layer(listOf(RectBatch(rect, intArrayOf(argb), if (isLong) floatArrayOf(0f) else null), box)))), scale).ints

    @Test
    fun theShortWayGivesTheSamePixels() {
        val blue = 0xFF2030C0.toInt()
        val full = floatArrayOf(0f, 0f, 20f, 10f)
        val layers = listOf<(List<RectBatch>) -> Layer>(
            { Layer("all", it) },
            { Layer("clipped", it, clip = Clip.Rect(SceneRect(4f, 0f, 12f, 10f))) },
            { Layer("faded", it, opacity = 0.5f) },
            { Layer("moved", it, transform = Transform(1f, 0f, 0f, 1f, 3f, 0f)) },
        )
        for (scale in listOf(1f, 1.33f, 2f)) for (argb in listOf(blue, 0x802030C0.toInt())) for ((k, layer) in layers.withIndex()) {
            for (rect in listOf(full, floatArrayOf(20f, 10f, 0f, 0f), floatArrayOf(-5f, -5f, 30f, 30f), floatArrayOf(0f, 0f, 19.5f, 10f))) {
                assertContentEquals(pixels(rect, argb, isLong = true, scale, layer), pixels(rect, argb, isLong = false, scale, layer), "scale $scale, layer $k, ${rect.toList()}")
            }
        }
        assertEquals(blue, pixels(full, blue, isLong = false).last())
        assertEquals(PlotColor.White.argb, pixels(full, blue, isLong = false, layer = layers[1]).last())
    }
}
