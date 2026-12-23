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
}
