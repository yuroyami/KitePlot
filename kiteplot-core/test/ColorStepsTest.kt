/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot

import io.github.yuroyami.kiteplot.color.Colormap
import io.github.yuroyami.kiteplot.color.PlotColor
import io.github.yuroyami.kiteplot.pipeline.Builder
import io.github.yuroyami.kiteplot.pipeline.ColorScales
import io.github.yuroyami.kiteplot.pipeline.FigurePipeline
import io.github.yuroyami.kiteplot.pipeline.PlotFrame
import io.github.yuroyami.kiteplot.pipeline.PlotPipeline
import io.github.yuroyami.kiteplot.scene.PointBatch
import io.github.yuroyami.kiteplot.scene.RasterImage
import io.github.yuroyami.kiteplot.scene.TextRun
import io.github.yuroyami.kiteplot.theme.Theme
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class ColorStepsTest {
    private val values = listOf(0.0, 3.0, 9.0, 12.0, 27.0, 41.0, 58.0, 97.0)

    private fun spec(values: List<Double> = this.values, block: CartesianScope.() -> Unit): PlotSpec =
        plot { point(values, x = { it }, y = { it }) { colorBy { it } }; block() }

    private fun scale(spec: PlotSpec): ColorScales.Continuous = Builder.build(spec, Theme.KiteLight).color.continuous!!
    private fun frame(spec: PlotSpec): PlotFrame = PlotPipeline().frame(spec, 480f, 320f)
    private fun PlotFrame.legend() = scene.layers.filter { it.id == "legend" }.flatMap { it.items }

    @Test
    fun stepsHaveRoundEdgesThatHoldAllValues() {
        val s = scale(spec { colorSteps(5) })
        assertEquals(listOf(0.0, 20.0, 40.0, 60.0, 80.0, 100.0), s.edges)
        fun color(v: Double) = s.scale.colorOf(v)
        assertEquals(color(0.0), color(19.99))
        assertNotEquals(color(19.99), color(20.0))
        assertEquals(color(80.0), color(100.0))
        assertEquals(5, (0..100).map { color(it.toDouble()) }.distinct().size)
    }

    @Test
    fun stepsBetweenSetEndsAreEqual() {
        assertEquals(listOf(3.0, 6.0, 9.0, 12.0), scale(spec { colorSteps(3); colorRange(min = 3.0, max = 12.0) }).edges)
        val centered = scale(spec(listOf(-4.0, 10.0)) { colorSteps(4); colorRange(center = 0.0) })
        assertEquals(listOf(-10.0, -5.0, 0.0, 5.0, 10.0), centered.edges)
    }

    @Test
    fun ownEdgesColorValuesOutsideLikeTheNearestEnd() {
        val s = scale(spec { colorSteps(listOf(5.0, 10.0, 50.0)) })
        assertEquals(s.scale.colorOf(6.0), s.scale.colorOf(1.0))
        assertEquals(s.scale.colorOf(30.0), s.scale.colorOf(97.0))
        assertNotEquals(s.scale.colorOf(6.0), s.scale.colorOf(30.0))
        assertTrue(s.hasUnder && s.hasOver)
        val red = PlotColor(0xFFFF0000.toInt())
        assertEquals(red, scale(spec { colorSteps(listOf(5.0, 10.0)); colormap = Colormap.Viridis.withExtremes(over = red) }).scale.colorOf(11.0))
    }

    @Test
    fun quantilesHoldTheSameNumberOfValues() {
        val skewed = List(100) { (it * it * it).toDouble() }
        val s = scale(spec(skewed) { colorQuantiles(4) })
        assertEquals(listOf(25, 25, 25, 25), skewed.groupingBy { s.scale.colorOf(it) }.eachCount().values.toList())
        // Too few different values for quantiles give the plain scale, not a crash.
        assertEquals(null, scale(spec(listOf(2.0, 2.0)) { colorQuantiles(4) }).edges)
        assertEquals(null, scale(spec(emptyList()) { colorQuantiles(4) }).edges)
    }

    @Test
    fun theColorbarShowsFlatStepsWithALabelAtEachEdge() {
        val f = frame(spec { colorSteps(5) })
        val bar = f.legend().filterIsInstance<RasterImage>().single()
        assertEquals(5, bar.pixelHeight)
        assertEquals(false, bar.smooth)
        val labels = f.legend().filterIsInstance<TextRun>()
        assertEquals(listOf("0", "20", "40", "60", "80", "100"), labels.map { it.text })
        val gaps = labels.map { it.y }.zipWithNext { a, b -> a - b }
        assertTrue(gaps.all { abs(it - gaps[0]) < 0.01f }, "each color has the same length: $gaps")
    }

    @Test
    fun quantileLabelsAreShort() {
        val f = frame(spec(List(50) { it * it / 7.0 }) { colorQuantiles(4) })
        for (t in f.legend().filterIsInstance<TextRun>()) assertTrue(t.text.length <= 5, t.text)
    }

    @Test
    fun wrongStepsFailWithAReason() {
        for (edges in listOf(listOf(1.0), listOf(2.0, 1.0), listOf(1.0, 1.0), listOf(0.0, Double.NaN))) assertFailsWith<IllegalArgumentException> { plot { colorSteps(edges) } }
        assertFailsWith<IllegalArgumentException> { plot { colorSteps(0) } }
        assertFailsWith<IllegalArgumentException> { plot { colorQuantiles(0) } }
    }

    private enum class State { Ok, Error }

    @Test
    fun aCategoryKeepsTheColorThatTheUserGave() {
        val red = PlotColor(0xFFCC0000.toInt())
        val rows = listOf(State.Ok, State.Error, State.Ok)
        val spec = plot { point(rows, x = { it.ordinal }, y = { 1 }) { colorBy { it } }; categoryColors(mapOf(State.Error to red)) }
        val built = Builder.build(spec, Theme.KiteLight)
        assertEquals(red, built.layers.single().colorOf(1))
        assertEquals(Theme.KiteLight.palette[0], built.layers.single().colorOf(0))
        val key = frame(spec).legend().filterIsInstance<PointBatch>().map { it.fills[0] }
        assertEquals(listOf(Theme.KiteLight.palette[0].argb, red.argb), key)
    }

    @Test
    fun oneColorbarStandsForEveryPanel() {
        class Cell(val panel: String, val x: Double, val v: Double)
        val cells = listOf(Cell("a", 0.0, 0.0), Cell("a", 1.0, 10.0), Cell("b", 0.0, 10.0), Cell("b", 1.0, 100.0))
        fun figure(block: CartesianScope.() -> Unit = {}) = facetWrap(cells, by = { it.panel }) { rows -> point(rows, x = { it.x }, y = { it.x }) { colorBy { it.v } }; block() }
        fun colors(f: FigureSpec): List<Int> = FigurePipeline().frame(f, 600f, 300f).scene.layers.filter { it.id.startsWith("panel-") }
            .flatMap { it.items }.filterIsInstance<PointBatch>().flatMap { it.fills.toList() }
        val c = colors(figure())
        assertEquals(4, c.size)
        assertEquals(c[1], c[2], "10 has one color in both panels")
        assertNotEquals(c[1], c[3], "10 and 100 differ")
        val labels = FigurePipeline().frame(figure(), 600f, 300f).scene.layers.filter { it.id == "legend" }.flatMap { it.items }.filterIsInstance<TextRun>().map { it.text }
        assertTrue("100" in labels, "$labels")
        // Quantiles come from the values of all panels.
        val q = colors(figure { colorQuantiles(2) })
        assertEquals(q[1], q[2])
    }

    @Test
    fun panelsWithDifferentColorScalesKeepTheirOwn() {
        fun panel(max: Double) = spec(listOf(0.0, 10.0)) { colorRange(max = max) }
        val f = FigurePipeline().frame(figure(1, 2) { panel(panel(10.0), 0, 0); panel(panel(1000.0), 0, 1) }, 600f, 300f)
        val c = f.scene.layers.filter { it.id.startsWith("panel-") }.flatMap { it.items }.filterIsInstance<PointBatch>().flatMap { it.fills.toList() }
        assertNotEquals(c[1], c[3])
    }
}
