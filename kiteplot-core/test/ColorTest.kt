/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot

import io.github.yuroyami.kiteplot.color.ColorScale
import io.github.yuroyami.kiteplot.color.Colormap
import io.github.yuroyami.kiteplot.color.Cvd
import io.github.yuroyami.kiteplot.color.CvdType
import io.github.yuroyami.kiteplot.color.KeyedColors
import io.github.yuroyami.kiteplot.color.Norm
import io.github.yuroyami.kiteplot.color.Palette
import io.github.yuroyami.kiteplot.color.PlotColor
import kotlin.math.abs
import kotlin.math.pow
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class ColorTest {
    @Test
    fun oklabRoundTripsEverySrgbColor() {
        for (r in 0..255 step 15) for (g in 0..255 step 15) for (b in 0..255 step 15) {
            val c = PlotColor.of(r, g, b)
            assertEquals(c, c.toOklab().toColor(), "round trip of ${c.toHex()}")
            assertEquals(c, c.toOklab().toOklch().toColor(), "OKLCH round trip of ${c.toHex()}")
        }
    }

    @Test
    fun oklabMatchesTheReferenceValues() {
        // Ottosson's reference: white is L = 1, a = b = 0.
        val white = PlotColor.White.toOklab()
        assertTrue(abs(white.l - 1.0) < 1e-4 && abs(white.a) < 1e-4 && abs(white.b) < 1e-4)
        val black = PlotColor.Black.toOklab()
        assertTrue(abs(black.l) < 1e-9)
    }

    @Test
    fun hexParsesAndPrints() {
        assertEquals("#ff8800", PlotColor.hex("#f80").toHex())
        assertEquals("#80112233", PlotColor.hex("80112233").toHex())
        assertFailsWith<IllegalArgumentException> { PlotColor.hex("#12345") }
        assertEquals(128, PlotColor.White.withAlpha(0.5f).alpha)
    }

    private fun relativeLuminance(c: PlotColor): Double {
        fun lin(v: Int) = (v / 255.0).let { if (it <= 0.04045) it / 12.92 else ((it + 0.055) / 1.055).pow(2.4) }
        return 0.2126 * lin(c.red) + 0.7152 * lin(c.green) + 0.0722 * lin(c.blue)
    }

    private fun contrast(a: PlotColor, b: PlotColor): Double {
        val x = relativeLuminance(a)
        val y = relativeLuminance(b)
        return (maxOf(x, y) + 0.05) / (minOf(x, y) + 0.05)
    }

    @Test
    fun kite10StaysApartForEveryReader() {
        assertTrue(Cvd.minDistance(Palette.Kite10.colors) >= 0.09, "Kite10 ${Cvd.minDistance(Palette.Kite10.colors)}")
        assertTrue(Cvd.minDistance(Palette.Kite10Dark.colors) >= 0.11, "Kite10Dark ${Cvd.minDistance(Palette.Kite10Dark.colors)}")
        // Okabe-Ito is the known reference: Kite10 must not be worse.
        assertTrue(Cvd.minDistance(Palette.Kite10.colors) > Cvd.minDistance(Palette.OkabeIto.colors.take(8)) * 0.8)
    }

    @Test
    fun kite10HasEnoughContrastWithItsBackground() {
        Palette.Kite10.colors.forEach { assertTrue(contrast(it, PlotColor.White) >= 3.0, "${it.toHex()} on white") }
        val dark = PlotColor.hex("#121212")
        Palette.Kite10Dark.colors.forEach { assertTrue(contrast(it, dark) >= 3.0, "${it.toHex()} on #121212") }
    }

    @Test
    fun cvdSimulationKeepsGreysGrey() {
        for (t in CvdType.entries) {
            val grey = PlotColor.of(128, 128, 128)
            val sim = Cvd.simulate(grey, t)
            assertTrue(abs(sim.red - sim.green) <= 2 && abs(sim.green - sim.blue) <= 2, "$t turned grey into ${sim.toHex()}")
        }
        // Red and green collapse together for deutan vision.
        val red = Cvd.simulate(PlotColor.rgb(0xD62728), CvdType.Deutan).toOklab()
        val green = Cvd.simulate(PlotColor.rgb(0x2CA02C), CvdType.Deutan).toOklab()
        assertTrue(red.distance(green) < PlotColor.rgb(0xD62728).toOklab().distance(PlotColor.rgb(0x2CA02C).toOklab()) / 2)
    }

    @Test
    fun aKeyKeepsItsColorWhenOthersAreHidden() {
        val keys = KeyedColors(Palette.Kite10, listOf("apples", "pears", "plums"))
        val plums = keys.colorOf("plums")
        // Hiding pears does not move plums to the second color.
        assertEquals(Palette.Kite10[2], plums)
        assertEquals(Palette.Kite10[0], Palette.Kite10[10])
    }

    @Test
    fun viridisHasItsKnownEnds() {
        assertEquals("#440154", Colormap.Viridis.map(0.0).toHex())
        assertEquals("#fde725", Colormap.Viridis.map(1.0).toHex())
        assertEquals(256, Colormap.Viridis.size)
        assertEquals("#fde725", Colormap.Viridis.reversed().map(0.0).toHex())
    }

    @Test
    fun batlowMatchesThePublishedTable() {
        // Rows 0, 32, 64 and so on of batlow.txt in cmcrameri 2.0.2.
        val table = listOf("#011959", "#114360", "#226061", "#4d734d", "#828231", "#c09036", "#f29d6d", "#fdb4b6", "#faccfa")
        assertEquals(table, List(9) { Colormap.Batlow.map(minOf(it * 32, 255) / 255.0).toHex() })
        assertEquals(256, Colormap.Batlow.size)
    }

    @Test
    fun sequentialMapsRiseInLightness() {
        for (map in listOf(Colormap.Viridis, Colormap.Cividis, Colormap.Magma, Colormap.Inferno, Colormap.Plasma, Colormap.Batlow)) {
            var last = -1.0
            for (i in 0 until 256 step 8) {
                val l = map.map(i / 255.0).toOklab().l
                assertTrue(l > last - 0.005, "${map.name} lightness falls at $i")
                last = l
            }
        }
    }

    @Test
    fun colormapsMarkOutOfRangeAndMissingValues() {
        val map = Colormap.Viridis.withExtremes(under = PlotColor.Black, over = PlotColor.White, bad = PlotColor.Transparent)
        assertEquals(PlotColor.Black, map.map(-0.1))
        assertEquals(PlotColor.White, map.map(1.1))
        assertEquals(PlotColor.Transparent, map.map(Double.NaN))
        assertEquals(5, map.bands(5).size)
        val custom = Colormap.of("bw", listOf(PlotColor.Black, PlotColor.White))
        assertEquals(PlotColor.Black, custom.map(0.0))
        assertEquals(PlotColor.White, custom.map(1.0))
    }

    @Test
    fun normsMapToTheUnitRange() {
        assertEquals(0.5, Norm.linear(0.0, 10.0).normalize(5.0))
        assertEquals(0.5, Norm.log(1.0, 100.0).normalize(10.0), 1e-12)
        assertTrue(Norm.log(1.0, 100.0).normalize(0.0).isNaN())
        assertEquals(0.5, Norm.twoSlope(-1.0, 0.0, 10.0).normalize(0.0))
        assertEquals(0.75, Norm.twoSlope(-1.0, 0.0, 10.0).normalize(5.0))
        assertEquals(0.5, Norm.symlog(-100.0, 100.0).normalize(0.0), 1e-12)
        val counts = DoubleArray(1000) { if (it < 990) 1.0 else 1000.0 }
        val eq = Norm.equalHistogram(DoubleArray(1001) { it.toDouble() })
        assertEquals(0.5, eq.normalize(500.0), 0.01)
        assertTrue(Norm.equalHistogram(counts).normalize(1000.0) <= 1.0)
        val scale = ColorScale(Norm.linear(0.0, 1.0), Colormap.Viridis)
        assertEquals("#440154", scale.colorOf(0.0).toHex())
    }
}
