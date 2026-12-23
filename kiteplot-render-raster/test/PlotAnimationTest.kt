/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.render.raster

import io.github.yuroyami.imagekodec.ImageKodec
import io.github.yuroyami.kiteplot.PlotSpec
import io.github.yuroyami.kiteplot.bar
import io.github.yuroyami.kiteplot.color.PlotColor
import io.github.yuroyami.kiteplot.pipeline.toScene
import io.github.yuroyami.kiteplot.plot
import io.github.yuroyami.kiteplot.scene.Layer
import io.github.yuroyami.kiteplot.scene.RectBatch
import io.github.yuroyami.kiteplot.scene.Scene
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class PlotAnimationTest {

    private fun bars(vararg totals: Double): PlotSpec =
        plot { bar(totals.toList().mapIndexed { i, v -> "ABC"[i].toString() to v }, x = { it.first }, y = { it.second }) }

    private val plots = listOf(bars(1.0, 5.0, 3.0), bars(4.0, 2.0, 6.0))

    private fun animation(fps: Int = 25) = PlotAnimation.between(plots, 120f, 80f, holdMillis = 400, moveMillis = 200, framesPerSecond = fps, loops = 3)

    private fun box(x: Float) = Scene(20f, 10f, listOf(Layer("box", listOf(RectBatch(floatArrayOf(x, 0f, x + 5f, 10f), intArrayOf(PlotColor.Black.argb))))))

    @Test
    fun theSameAnimationGivesTheSameBytes() {
        assertContentEquals(animation().toGif(), animation().toGif())
        assertContentEquals(animation().toApng(), animation().toApng())
        assertContentEquals(animation().toWebp(), animation().toWebp())
    }

    @Test
    fun aLosslessFileKeepsTheFramesTheTimeAndTheLoops() {
        for (bytes in listOf(animation().toApng(), animation().toWebp())) {
            val read = ImageKodec.decodeAnimation(bytes)
            assertEquals(1000, read.durationMillis)
            assertEquals(3L, read.loopCount)
            // The two plots at rest are one frame each, with 4 to 5 frames of 40 ms between them.
            assertTrue(read.frames.size in 5..7, "${read.frames.size} frames")
            assertTrue(read.frames.first().delayMillis >= 400 && read.frames.last().delayMillis >= 400)
            val ends = plots.map { RasterRenderer.renderToPixelBuffer(it.toScene(120f, 80f)).ints }
            assertContentEquals(ends[0], read.frames.first().bitmap.argb)
            assertContentEquals(ends[1], read.frames.last().bitmap.argb)
        }
    }

    @Test
    fun aGifPlaysForTheWholeTimeAtAnyFrameRate() {
        // 30 frames each second do not fit the 10 ms steps of a GIF, so the steps vary and the sum stays right.
        for (fps in listOf(7, 24, 30, 50)) {
            val moving = PlotAnimation(1000, fps) { box(it / 100f) }
            val read = ImageKodec.decodeAnimation(moving.toGif())
            assertEquals(1000, read.durationMillis, "$fps frames each second")
            assertEquals(fps, read.frames.size)
        }
    }

    @Test
    fun aSpecGivesAPngOfItsScene() {
        val scene = plots[0].toScene(120f, 80f, pixelScale = 2f)
        assertContentEquals(RasterRenderer.renderToPng(scene, 2f), plots[0].toPng(120f, 80f, pixelScale = 2f))
    }

    @Test
    fun aStillPlotIsOneFrame() {
        val still = PlotAnimation.between(plots.take(1), 120f, 80f)
        assertEquals(1, ImageKodec.decodeAnimation(still.toApng()).frames.size)
    }

    @Test
    fun mapChangesEveryScene() {
        val shifted = PlotAnimation(100, 10) { box(0f) }.map { box(10f) }
        assertContentEquals(PlotAnimation(100, 10) { box(10f) }.toApng(), shifted.toApng())
    }

    @Test
    fun wrongInputSaysWhatIsWrong() {
        assertFailsWith<IllegalArgumentException> { PlotAnimation(0) { box(0f) } }
        assertFailsWith<IllegalArgumentException> { PlotAnimation(100, framesPerSecond = 60) { box(0f) } }
        assertFailsWith<IllegalArgumentException> { PlotAnimation.between(emptyList(), 100f, 100f) }
        val grows = PlotAnimation(100) { Scene(10f + it, 10f, emptyList()) }
        assertTrue("another size" in assertFailsWith<IllegalArgumentException> { grows.toGif() }.message.orEmpty())
    }
}
