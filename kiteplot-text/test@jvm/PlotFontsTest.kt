/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.text.font

import io.github.yuroyami.kitefont.KiteFont
import io.github.yuroyami.kiteplot.line
import io.github.yuroyami.kiteplot.plot
import io.github.yuroyami.kiteplot.pipeline.toScene
import io.github.yuroyami.kiteplot.render.raster.RasterRenderer
import io.github.yuroyami.kiteplot.scene.FontWeight
import io.github.yuroyami.kiteplot.scene.TextAnchor
import io.github.yuroyami.kiteplot.scene.TextRun
import io.github.yuroyami.kiteplot.scene.TextStyle
import java.io.File
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class PlotFontsTest {

    private fun font(name: String): KiteFont = KiteFont.parse(checkNotNull(javaClass.getResourceAsStream("/$name")).use { it.readBytes() })

    private val latin = PlotFontFace(font("NotoSerif-Regular.otf"))
    private val arabic = PlotFontFace(font("NotoNaskhArabic-Regular.otf"))
    private val fonts = PlotFonts(latin, arabic)

    private fun run(text: String, align: TextAnchor.Horizontal = TextAnchor.Horizontal.Start, rotation: Float = 0f, size: Float = 20f): TextRun {
        val style = TextStyle(size)
        return TextRun(text, 100f, 50f, style, fonts.measure(text, style), align, rotation)
    }

    @Test
    fun aLabelMeasuresWithKerning() {
        // HarfBuzz gives 3779 units of 1000 for this word in this font.
        assertEquals(37.79f, fonts.measure("AVATAR", TextStyle(10f)).width, 0.01f)
        val m = fonts.measure("A", TextStyle(10f))
        assertTrue(m.ascent > m.descent && m.descent > 0f)
        assertEquals(0f, fonts.measure("", TextStyle(10f)).width)
    }

    @Test
    fun theInkSitsWhereTheRunSays() {
        for (align in TextAnchor.Horizontal.entries) for (rotation in listOf(0f, -90f, 45f)) {
            val run = run("Total", align, rotation)
            val ink = assertNotNull(assertNotNull(fonts.outline(run)).path.bounds())
            val box = run.bounds()
            assertTrue(
                ink.left >= box.left - 1 && ink.right <= box.right + 1 && ink.top >= box.top - 1 && ink.bottom <= box.bottom + 1,
                "$align at $rotation: ink $ink is outside of $box",
            )
        }
        assertNull(fonts.outline(run("  ")), "spaces have no ink")
    }

    @Test
    fun aSecondFontDrawsWhatTheFirstOneLacks() {
        val style = TextStyle(10f)
        val mixed = fonts.measure("abc سلام", style)
        assertTrue(mixed.missingCodePoints.isEmpty())
        val parts = fonts.measure("abc ", style).width + fonts.measure("سلام", style).width
        assertTrue(abs(parts - mixed.width) < 0.05f, "$parts and ${mixed.width}")
        assertEquals(setOf(0x4E2D), fonts.measure("a中", style).missingCodePoints)
    }

    @Test
    fun theFamilyThenTheWeightPicksTheFace() {
        val regular = PlotFontFace(latin.font, family = "Serif")
        val bold = PlotFontFace(arabic.font, family = "Serif", weight = FontWeight.Bold)
        val book = PlotFonts(regular, bold)
        val heavy = book.measure("1", TextStyle(10f, weight = FontWeight.Bold, family = "serif"))
        assertEquals((arabic.font.ascent * 10 / arabic.font.unitsPerEm).toFloat(), heavy.ascent)
        val light = book.measure("1", TextStyle(10f, family = "serif"))
        assertEquals((latin.font.ascent * 10 / latin.font.unitsPerEm).toFloat(), light.ascent)
    }

    @Test
    fun aPlotDrawsItsTextIntoPixels() {
        val rows = listOf(12.0, 18.5, 15.0, 24.0).mapIndexed { i, v -> Triple("North", i + 1.0, v) } +
            listOf(8.0, 9.5, 14.0, 13.0).mapIndexed { i, v -> Triple("South", i + 1.0, v) }
        val spec = plot {
            title = "Sales by region (مبيعات)"
            xAxis { title = "Quarter" }
            yAxis { title = "Revenue, € million" }
            line(rows, x = { it.second }, y = { it.third }) { colorBy { it.first } }
        }
        val scene = spec.toScene(640f, 400f, shaper = fonts)
        assertTrue(RasterRenderer.render(scene).skipped.getValue("text") > 5)
        val drawn = fonts.outline(scene)
        assertEquals(emptyMap(), RasterRenderer.render(drawn).skipped)
        assertSame(scene.layers.first().transform, drawn.layers.first().transform)
        System.getenv("KITEPLOT_TEXT_PICTURE")?.let { File(it).writeBytes(RasterRenderer.renderToPng(drawn, 2f)) }
    }
}
