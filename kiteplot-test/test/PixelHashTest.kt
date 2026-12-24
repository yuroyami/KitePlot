/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.test

import io.github.yuroyami.kiteplot.ColorNorm
import io.github.yuroyami.kiteplot.Curve
import io.github.yuroyami.kiteplot.ExperimentalKitePlotApi
import io.github.yuroyami.kiteplot.PlotSpec
import io.github.yuroyami.kiteplot.ValueGrid
import io.github.yuroyami.kiteplot.area
import io.github.yuroyami.kiteplot.bar
import io.github.yuroyami.kiteplot.boxplot
import io.github.yuroyami.kiteplot.candlestick
import io.github.yuroyami.kiteplot.color.PlotColor
import io.github.yuroyami.kiteplot.colorBy
import io.github.yuroyami.kiteplot.contour
import io.github.yuroyami.kiteplot.data.Signal
import io.github.yuroyami.kiteplot.hband
import io.github.yuroyami.kiteplot.histogram
import io.github.yuroyami.kiteplot.hline
import io.github.yuroyami.kiteplot.line
import io.github.yuroyami.kiteplot.pipeline.PlotPipeline
import io.github.yuroyami.kiteplot.pipeline.toScene
import io.github.yuroyami.kiteplot.plot
import io.github.yuroyami.kiteplot.point
import io.github.yuroyami.kiteplot.raster
import io.github.yuroyami.kiteplot.signal
import io.github.yuroyami.kiteplot.smooth
import io.github.yuroyami.kiteplot.tile
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

/** The same pixels on every platform: these tests run on the JVM, on native code and in Wasm in a browser, with one set of hashes. */
@OptIn(ExperimentalKitePlotApi::class)
class PixelHashTest {
    // Whole numbers divided by a power of two are the same everywhere.
    private var seed = 42L
    private fun next(): Double { seed = (seed * 1103515245 + 12345) % 2147483648L; return seed / 2147483648.0 }

    private val names = listOf("North", "South", "East")
    private val walk: List<Pair<Double, Double>> = run { var y = 0.0; List(120) { y += next() - 0.5; it / 4.0 to y } }
    private val sales = listOf("Jan", "Feb", "Mar", "Apr").flatMap { m -> names.map { Triple(m, it, next() * 12 - 2) } }
    private val cloud = List(200) { Triple(next() * 10, next() * 8, names[it % 3]) }
    private val days = List(30) { i -> val o = 50 + next() * 10; val c = 50 + next() * 10; listOf(i.toDouble(), o, maxOf(o, c) + next(), minOf(o, c) - next(), c) }
    private val hill = ValueGrid.of(30, 20) { c, r -> val x = c / 8.0 - 2; val y = r / 5.0 - 2; 1 / (1 + x * x + y * y) }

    private val plots: Map<String, Pair<PlotSpec, String>> = mapOf(
        "line" to (plot { line(walk, x = { it.first }, y = { it.second }) } to "28286765db0d4aa7"),
        "smooth line and dots" to (plot { line(walk.take(20), x = { it.first }, y = { it.second }) { curve(Curve.Monotone); lineWidth(3f) }; point(walk.take(20), x = { it.first }, y = { it.second }) } to "1e31f20b42ba5be2"),
        "dashed" to (plot { line(walk, x = { it.first }, y = { it.second }) { dash(6f, 3f) }; hline(0.0) { color(PlotColor.rgb(0xDC2626)) }; hband(-1.0, 1.0) } to "f745baa77885592f"),
        "area" to (plot { area(walk, x = { it.first }, y = { it.second }) } to "65999735714a9af4"),
        "stacked bars" to (plot { bar(sales, x = { it.first }, y = { it.third }) { colorBy { it.second }; stack() } } to "3f6efd633e8b58ec"),
        "round bars" to (plot { bar(sales, x = { it.first }, y = { it.third }) { colorBy { it.second }; dodge(); cornerRadius(4f) }; flip() } to "7413a1b980ed419d"),
        "scatter" to (plot { point(cloud, x = { it.first }, y = { it.second }) { colorBy { it.third }; alpha(0.6f) } } to "78aaebb6fc5dcc5b"),
        "shapes" to (plot { point(cloud, x = { it.first }, y = { it.second }) { shapeBy { it.third }; sizeBy { it.first } } } to "7d5b5c06e4b5456c"),
        "histogram" to (plot { histogram(cloud, x = { it.first }, bins = 12) } to "0537e62e85217d13"),
        "boxes" to (plot { boxplot(cloud, x = { it.third }, y = { it.second }) } to "26a07897887dd466"),
        "fit" to (plot { smooth(cloud, x = { it.first }, y = { it.second }) } to "ce695b242c28d189"),
        "tiles" to (plot { tile(sales, x = { it.first }, y = { it.second }, value = { it.third }) } to "3d02bab10532ca7b"),
        "raster" to (plot { raster(hill, smooth = true) } to "68bf7f6402126259"),
        "contours" to (plot { contour(hill, filled = true); contour(hill) { lineWidth(1f) } } to "749542e37d8a0997"),
        "candles" to (plot { candlestick(days, x = { it[0] }, open = { it[1] }, high = { it[2] }, low = { it[3] }, close = { it[4] }) } to "3f6540f6cc7acd9c"),
        "signal" to (plot { signal(Signal(FloatArray(2_000) { next().toFloat() })) { lineWidth(0.5f) } } to "8ba50fa89f0d2906"),
    )

    @Test
    fun plotsHaveTheSamePixelsOnEveryPlatform() {
        val now = plots.mapValues { (_, p) -> p.first.toScene(400f, 300f).pixelHash() }
        assertEquals(plots.entries.joinToString("\n") { "${it.key}: ${it.value.second}" }, now.entries.joinToString("\n") { "${it.key}: ${it.value}" })
    }

    @Test
    fun aDarkPlotAtTwiceTheSizeAndADensityImage() {
        assertEquals("a205c95cfe163fdc", plots.getValue("scatter").first.toScene(400f, 300f, dark = true, pixelScale = 2f).pixelHash(2f))
        val dense = plot { signal(Signal(FloatArray(50_000) { (next() + next()).toFloat() }), density = ColorNorm.Linear) }
        assertEquals("60c0447ee7356d74", PlotPipeline(densityThreshold = 10_000).scene(dense, 400f, 300f).pixelHash())
    }

    @Test
    fun oneColorMakesAnotherHash() {
        fun hash(color: Int) = plot { line(walk, x = { it.first }, y = { it.second }) { color(PlotColor.rgb(color)) } }.toScene(200f, 100f).pixelHash()
        assertEquals(hash(0x2C29E2), hash(0x2C29E2))
        assertNotEquals(hash(0x2C29E2), hash(0x2C29E3))
    }
}
