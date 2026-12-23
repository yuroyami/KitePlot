/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot

import io.github.yuroyami.kiteplot.data.DataTable
import io.github.yuroyami.kiteplot.data.DoubleColumn
import io.github.yuroyami.kiteplot.format.NumberFormat
import io.github.yuroyami.kiteplot.pipeline.PlotPipeline
import io.github.yuroyami.kiteplot.scene.TextRun
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class UnitTest {
    private val run = listOf(0.0 to 0.0, 1.0 to 12_345.0, 2.0 to 40_000.0)
    private fun texts(spec: PlotSpec, width: Float = 400f, height: Float = 300f): List<String> =
        PlotPipeline().scene(spec, width, height).layers.flatMap { it.items }.filterIsInstance<TextRun>().map { it.text }

    private fun distance(rows: List<Pair<Double, Double>> = run, axis: AxisScope.() -> Unit) =
        plot { line(rows, x = { it.first }, y = { it.second }); yAxis { title = "Distance"; axis() } }

    @Test
    fun anAxisWithAPrefixCountsInTheMultipleThatFits() {
        val large = texts(distance { unit("m", prefix = true) })
        assertTrue("Distance (km)" in large && "40" in large && "10" in large, "$large")
        val small = texts(distance(run.map { it.first to it.second * 1e-9 }) { unit("m", prefix = true) })
        assertTrue("Distance (\u00b5m)" in small && "40" in small, "$small")
        val plain = texts(distance { unit("m") })
        assertTrue("Distance (m)" in plain && "40,000" in plain, "$plain")
    }

    @Test
    fun tooltipsAndSummariesNameTheUnit() {
        val frame = PlotPipeline().frame(distance { unit("m", prefix = true) }, 400f, 300f)
        assertTrue("12.35\u00a0km" in frame.marks[1].text, frame.marks[1].text)
        assertTrue("from 0\u00a0m to 40\u00a0km" in frame.summary, frame.summary)
    }

    @Test
    fun withoutATitleTheUnitStandsAloneOrAtEachLabel() {
        val spec = plot { line(run, x = { it.first }, y = { it.second }); yAxis { unit("m", prefix = true) } }
        assertTrue("km" in texts(spec), "${texts(spec)}")
        val tiny = texts(spec, 130f, 90f)
        assertTrue("km" !in tiny && tiny.any { it.endsWith("\u00a0km") }, "$tiny")
    }

    @Test
    fun eachLabelOfALogAxisHasItsOwnPrefix() {
        val spec = plot { line(listOf(1.0, 1e3, 1e6), x = { it }, y = { it }); xAxis { log(); title = "Frequency"; unit("Hz", prefix = true) } }
        val shown = texts(spec)
        assertTrue("Frequency (Hz)" in shown && "10\u00a0k" in shown && "1\u00a0M" in shown, "$shown")
    }

    @Test
    fun aFormatGetsTheSmallerNumberAndLabelsOfTheCallerKeepTheBareUnit() {
        assertTrue("40.0" in texts(distance { unit("m", prefix = true); format(NumberFormat.fixed(1)) }))
        val own = texts(distance { unit("m", prefix = true); ticks(listOf(0, 40_000), listOf("start", "end")) })
        assertTrue("Distance (m)" in own && "end" in own, "$own")
    }

    @Test
    fun anAnimationNeverMixesTwoPrefixes() {
        val near = distance(run.map { it.first to it.second / 100 }) { unit("m", prefix = true) }
        val far = distance { unit("m", prefix = true) }
        val scene = PlotPipeline().tween(near, far, 0.3, 400f, 300f).scene
        val shown = scene.layers.flatMap { it.items }.filterIsInstance<TextRun>().map { it.text }
        assertTrue("Distance (km)" in shown && "40" in shown && "400" !in shown, "$shown")
    }

    @Test
    fun aColumnBringsItsUnit() {
        val table = DataTable.of("time" to DoubleColumn(doubleArrayOf(0.0, 1.0)), "distance" to DoubleColumn(doubleArrayOf(0.0, 5e3)), "depth" to DoubleColumn(doubleArrayOf(0.0, 4e3)))
            .withUnit("time", "h").withUnit("distance", "m", prefix = true).withUnit("depth", "ft")
        val shown = texts(plot { line(table, x = "time", y = "distance") })
        assertTrue("time (h)" in shown && "distance (km)" in shown, "$shown")
        val clash = plot { line(table, x = "time", y = "distance"); line(table, x = "time", y = "depth") }
        assertFailsWith<PlotSpecException> { PlotPipeline().scene(clash, 400f, 300f) }
        assertFailsWith<NoSuchElementException> { table.withUnit("speed", "m/s") }
    }

    @Test
    fun aUnitWithAnExponentTakesNoPrefix() {
        for (symbol in listOf("kg", "m\u00b2", "km/h", "")) assertFailsWith<PlotSpecException>(symbol) { distance { unit(symbol, prefix = true) } }
        assertEquals("20\u00b0", texts(plot { line(listOf(0.0, 20.0), x = { it }, y = { it }); yAxis { unit("\u00b0") } }, 130f, 90f).last { it.endsWith("\u00b0") })
    }

    private val peaks = DataTable.of(
        "x" to DoubleColumn(doubleArrayOf(0.0, 1.0, 2.0)), "height" to DoubleColumn(doubleArrayOf(0.0, 2_500.0, 5_000.0)), "area" to DoubleColumn(doubleArrayOf(10.0, 20.0, 30.0)),
    ).withUnit("height", "m", prefix = true).withUnit("area", "ha")

    @Test
    fun aColorBarAndASizeLegendNameTheUnitOfTheirColumn() {
        val shown = texts(plot { point(peaks, x = "x", y = "x") { colorBy("height") } })
        assertTrue("4\u00a0km" in shown && "4,000" !in shown, "$shown")
        val sizes = texts(plot { point(peaks, x = "x", y = "x") { sizeBy("area") } })
        assertTrue("20\u00a0ha" in sizes, "$sizes")
    }

    @Test
    fun aPlotSetsTheUnitsOfItsColorsAndSizes() {
        val spec = plot {
            tile(run, x = { it.first }, y = { 0.0 }, value = { it.second })
            colorUnit("m", prefix = true)
        }
        assertTrue("20\u00a0km" in texts(spec), "${texts(spec)}")
        val frame = PlotPipeline().frame(spec, 400f, 300f)
        assertTrue(frame.marks.any { "12.35\u00a0km" in it.text }, frame.marks.joinToString { it.text })
        val sizes = texts(plot { point(run, x = { it.first }, y = { it.first }) { sizeBy { it.second } }; sizeUnit("m", prefix = true) })
        assertTrue("20\u00a0km" in sizes, "$sizes")
        // The call wins over the unit of the column.
        val own = texts(plot { point(peaks, x = "x", y = "x") { colorBy("height") }; colorUnit("m") })
        assertTrue("4,000\u00a0m" in own, "$own")
        // Equal specs stay equal, and the unit is a part of that.
        fun bare(symbol: String?) = plot { symbol?.let { colorUnit(it) } }
        assertTrue(bare("m") == bare("m") && bare("m") != bare(null))
    }

    @Test
    fun twoUnitsOnOneColorScaleAreAnError() {
        val both = plot { point(peaks, x = "x", y = "x") { colorBy("height") }; point(peaks, x = "x", y = "x") { colorBy("area") } }
        assertTrue("color scale" in assertFailsWith<PlotSpecException> { PlotPipeline().scene(both, 400f, 300f) }.message!!)
    }

    @Test
    fun aFigureKeepsTheUnitOfItsSharedLegend() {
        val panel = plot { point(peaks, x = "x", y = "x") { sizeBy("area") } }
        val fig = figure(1, 2) { legend = FigureLegend.Shared; panel(panel, 0, 0); panel(panel, 0, 1) }
        val shown = io.github.yuroyami.kiteplot.pipeline.FigurePipeline().frame(fig, 700f, 300f).scene.layers.flatMap { it.items }.filterIsInstance<TextRun>().map { it.text }
        assertTrue("20\u00a0ha" in shown, "$shown")
    }

    @Test
    fun aColorBarAndASizeLegendShowTogether() {
        for (position in listOf(LegendPosition.Right, LegendPosition.Left, LegendPosition.Bottom, LegendPosition.Inside)) for (tag in listOf("en", "ar")) for (width in listOf(300f, 600f)) {
            val spec = plot { point(peaks, x = "x", y = "x") { colorBy("height"); sizeBy("area") }; legend = position; locale = io.github.yuroyami.kiteplot.format.PlotLocale(tag) }
            val legend = PlotPipeline().scene(spec, width, 400f).layers.flatMap { it.items }.filterIsInstance<TextRun>().filter { "\u00a0ha" in it.text || "\u00a0km" in it.text }
            val name = "$position $tag $width: ${legend.map { it.text }}"
            assertTrue(legend.any { it.text == "4\u00a0km" } && legend.any { it.text == "20\u00a0ha" }, name)
            assertTrue(legend.all { it.x in 0f..width && it.y in 0f..400f }, name)
            assertEquals(legend.size, legend.map { it.x to it.y }.distinct().size, name)
        }
    }
}
