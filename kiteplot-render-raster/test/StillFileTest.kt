/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.render.raster

import io.github.yuroyami.imagekodec.ImageFormat
import io.github.yuroyami.imagekodec.ImageKodec
import io.github.yuroyami.kiteplot.bar
import io.github.yuroyami.kiteplot.color.PlotColor
import io.github.yuroyami.kiteplot.figure
import io.github.yuroyami.kiteplot.line
import io.github.yuroyami.kiteplot.pipeline.toScene
import io.github.yuroyami.kiteplot.plot
import io.github.yuroyami.kiteplot.theme.Theme
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class StillFileTest {
    // Bars and straight lines only: no sine or cosine, which platforms can round in different ways.
    private val spec = plot {
        bar(listOf(1 to 3.0, 2 to 5.0, 3 to 2.0), x = { it.first }, y = { it.second })
        line(listOf(1 to 1.0, 2 to 4.0, 3 to 3.5), x = { it.first }, y = { it.second })
    }
    private val pixels = RasterRenderer.renderToPixelBuffer(spec.toScene(200f, 120f)).ints

    @Test
    fun aLosslessWebpKeepsEveryPixel() {
        val file = spec.toWebp(200f, 120f)
        assertEquals(ImageFormat.WEBP, ImageKodec.detect(file))
        assertContentEquals(pixels, ImageKodec.decode(file).argb)
        assertTrue(spec.toWebp(200f, 120f, quality = 40).size < spec.toWebp(200f, 120f, quality = 95).size)
    }

    @Test
    fun aJpegStaysCloseToThePixels() {
        val file = spec.toJpeg(200f, 120f)
        assertEquals(ImageFormat.JPEG, ImageKodec.detect(file))
        val read = ImageKodec.decode(file)
        assertEquals(listOf(200, 120), listOf(read.width, read.height))
        fun error(shift: Int) = pixels.indices.sumOf { abs(((pixels[it] ushr shift) and 255) - ((read.argb[it] ushr shift) and 255)) } / pixels.size.toDouble()
        for (shift in listOf(0, 8, 16)) assertTrue(error(shift) < 2.0, "channel $shift is off by ${error(shift)}")
        assertTrue(spec.toJpeg(200f, 120f, quality = 40).size < file.size)
    }

    @Test
    fun theThemeDecidesTheBackground() {
        val clear = plot { theme = Theme.KiteLight.copy(background = PlotColor.Transparent); bar(listOf(1 to 3.0), x = { it.first }, y = { it.second }) }
        for (file in listOf(clear.toPng(200f, 120f), clear.toWebp(200f, 120f))) assertEquals(0, ImageKodec.decode(file).argb[0] ushr 24)
        assertEquals(PlotColor.White.argb, ImageKodec.decode(clear.toJpeg(200f, 120f)).argb[0])
        val scene = clear.toScene(200f, 120f)
        assertFailsWith<IllegalArgumentException> { RasterRenderer.renderToJpeg(scene, background = PlotColor.White.withAlpha(0.5f)) }
        assertFailsWith<IllegalArgumentException> { spec.toWebp(200f, 120f, quality = 101) }
    }

    @Test
    fun aFigureHasTheSameFiles() {
        val both = figure(1, 2) { panel(spec, 0, 0); panel(spec, 0, 1) }
        assertContentEquals(ImageKodec.decode(both.toPng(300f, 120f)).argb, ImageKodec.decode(both.toWebp(300f, 120f)).argb)
        assertEquals(300, ImageKodec.decode(both.toJpeg(300f, 120f)).width)
    }

    @Test
    fun everyPlatformWritesTheSameBytes() {
        fun sum(bytes: ByteArray) = bytes.fold(-3750763034362895579L) { h, b -> (h xor (b.toLong() and 255)) * 1099511628211L }.toULong().toString(16)
        assertEquals("5bd7e873369e20c8, 769b6ebf4b31eaa, a2ef9d6a65e2566c", listOf(spec.toPng(200f, 120f), spec.toWebp(200f, 120f), spec.toJpeg(200f, 120f)).joinToString { sum(it) })
    }
}
