/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot

import io.github.yuroyami.kiteplot.pipeline.Builder
import io.github.yuroyami.kiteplot.pipeline.NaturalOrder
import io.github.yuroyami.kiteplot.pipeline.PlotFrame
import io.github.yuroyami.kiteplot.pipeline.PlotPipeline
import io.github.yuroyami.kiteplot.pipeline.PositionScale
import io.github.yuroyami.kiteplot.scale.TradingCalendar
import io.github.yuroyami.kiteplot.scene.PolylineBatch
import io.github.yuroyami.kiteplot.scene.TextRun
import io.github.yuroyami.kiteplot.theme.Theme
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import kotlin.time.ExperimentalTime
import kotlin.time.Instant
import kotlinx.datetime.TimeZone
import kotlinx.datetime.TimeZoneContext
import kotlinx.datetime.zoneinfo.Bundled

@OptIn(ExperimentalTime::class, ExperimentalKitePlotApi::class)
class ReferenceAndOrderTest {
    private val points = (0..10).map { it.toDouble() to it * 2.0 }

    private fun frame(spec: PlotSpec): PlotFrame = PlotPipeline().frame(spec, 400f, 300f)
    private fun PlotFrame.texts() = scene.layers.flatMap { it.items }.filterIsInstance<TextRun>()

    // The reference line is the only dashed one.
    private fun PlotFrame.ruleLines() = scene.layers.flatMap { it.items }.filterIsInstance<PolylineBatch>().filter { it.stroke.dash != null }

    @Test
    fun aSlopedLineGoesThroughItsValuesAndStaysInThePanel() {
        for ((slope, intercept) in listOf(2.0 to 0.0, -1.5 to 12.0, 1000.0 to -5000.0, 0.0 to 7.0)) {
            val spec = plot { point(points, x = { it.first }, y = { it.second }); abline(slope, intercept) }
            val f = frame(spec)
            val built = Builder.build(spec, Theme.KiteLight)
            val line = f.ruleLines().single()
            assertEquals(4, line.points.size, "two points for slope $slope")
            for (k in 0 until 2) {
                val x = line.points[2 * k]
                val y = line.points[2 * k + 1]
                assertTrue(x >= f.panel.left - 0.01f && x <= f.panel.right + 0.01f && y >= f.panel.top - 0.01f && y <= f.panel.bottom + 0.01f, "slope $slope leaves the panel at $x, $y")
                val dataX = built.x.valueAt(((x - f.panel.left) / f.panel.width).toDouble())!!
                val dataY = built.y.valueAt(((f.panel.bottom - y) / f.panel.height).toDouble())!!
                // A steep line turns a rounding of x into a large step of y, so the error is measured along the flatter axis.
                assertTrue(abs(dataY - (slope * dataX + intercept)) / maxOf(1.0, abs(slope)) < 0.01, "($dataX, $dataY) is not on slope $slope")
            }
        }
    }

    @Test
    fun aSlopedLineDoesNotWidenTheAxes() {
        val plain = Builder.build(plot { point(points, x = { it.first }, y = { it.second }) }, Theme.KiteLight)
        val ruled = Builder.build(plot { point(points, x = { it.first }, y = { it.second }); abline(50.0, 900.0) }, Theme.KiteLight)
        for (p in listOf(0.0, 1.0)) {
            assertEquals(plain.x.valueAt(p), ruled.x.valueAt(p))
            assertEquals(plain.y.valueAt(p), ruled.y.valueAt(p))
        }
        assertEquals(plain.layers.first().seriesColor, ruled.layers.first().seriesColor, "a reference line takes no palette color")
        assertEquals(0, frame(plot { point(points, x = { it.first }, y = { it.second }); abline(0.0, 900.0) }).ruleLines().size, "a line outside the panel")
    }

    @Test
    fun aSlopedLineBendsOnALogAxis() {
        val spec = plot { xAxis { log() }; point((1..100).map { it.toDouble() to it.toDouble() }, x = { it.first }, y = { it.second }); abline(1.0) }
        val line = frame(spec).ruleLines().single()
        assertTrue(line.points.size > 100, "a curve needs many points")
        assertEquals(1, line.starts.size, "one line without gaps")
    }

    @Test
    fun aSlopedLineNeedsNumbers() {
        val error = assertFailsWith<PlotSpecException> { frame(plot { bar(listOf("a" to 1.0), x = { it.first }, y = { it.second }); abline(1.0) }) }
        assertTrue("x axis" in error.message!!, error.message)
        assertFailsWith<IllegalArgumentException> { plot { abline(Double.NaN) } }
    }

    @Test
    fun aNudgeMovesATextOnTheScreen() {
        fun at(right: Float, up: Float) = frame(plot { text(listOf(1.0 to 1.0, 2.0 to 2.0), x = { it.first }, y = { it.second }) { label { "L${it.first}" }; nudge(right, up) } })
            .texts().first { it.text.toString().startsWith("L1") }
        val still = at(0f, 0f)
        val moved = at(12f, 8f)
        assertEquals(still.x + 12f, moved.x, 1e-3f)
        assertEquals(still.y - 8f, moved.y, 1e-3f)
    }

    @Test
    fun aTextAtTheEdgeStaysInsideThePanel() {
        val rows = listOf(0.0 to 0.0, 10.0 to 10.0)
        val f = frame(plot { point(rows, x = { it.first }, y = { it.second }); text(rows, x = { it.first }, y = { it.second }) { label { "A long label ${it.first}" }; nudge(up = 40f) } })
        val texts = f.texts().filter { it.text.startsWith("A long") }
        assertEquals(2, texts.size)
        for (t in texts) t.bounds().let { b ->
            assertTrue(b.left >= f.panel.left - 0.01f && b.right <= f.panel.right + 0.01f && b.top >= f.panel.top - 0.01f && b.bottom <= f.panel.bottom + 0.01f, "$b leaves ${f.panel}")
        }
    }

    @Test
    fun aCenteredStackHasItsMiddleAtZero() {
        val rows = listOf(Triple("x1", "A", 1.0), Triple("x1", "B", 3.0), Triple("x2", "A", 5.0), Triple("x2", "B", 1.0))
        val spec = plot { bar(rows, x = { it.first }, y = { it.third }) { colorBy { it.second }; stack(centered = true) } }
        val l = Builder.build(spec, Theme.KiteLight).layers.single()
        assertEquals(listOf(-2.0, -1.0, -3.0, 2.0), l.yMin!!.toList())
        assertEquals(listOf(-1.0, 2.0, 2.0, 3.0), l.y!!.numbers!!.toList())
        val shares = Builder.build(plot { bar(rows, x = { it.first }, y = { it.third }) { colorBy { it.second }; stack(normalize = true, centered = true) } }, Theme.KiteLight).layers.single()
        assertEquals(-0.5, shares.yMin!!.min(), 1e-12)
        assertEquals(0.5, shares.y!!.numbers!!.max(), 1e-12)
        assertTrue(frame(spec).marks.any { "3" in it.text }, "a mark tells its own value")
    }

    private fun levels(spec: PlotSpec) = (Builder.build(spec, Theme.KiteLight).x as PositionScale.Category).band.levels

    @Test
    fun categoriesTakeANaturalOrAGivenOrder() {
        val names = listOf("item 10", "item 9", "Item 1", "item 2")
        fun bars(axis: AxisScope.() -> Unit) = levels(plot { xAxis(axis); bar(names, x = { it }, y = { 1.0 }) })
        assertEquals(names, bars { })
        assertEquals(listOf("Item 1", "item 2", "item 9", "item 10"), bars { naturalOrder() })
        assertEquals(listOf("item 9", "none", "item 10", "Item 1", "item 2"), bars { order(listOf("item 9", "none")) })
        assertEquals(listOf("item 9", "Item 1", "item 2", "item 10"), bars { order(listOf("item 9")); naturalOrder() })
    }

    @Test
    fun naturalOrderIsAnOrder() {
        val sorted = listOf("", "1", "01", "2", "10", "a", "a1b2", "a1b10", "a2", "a99999999999999999999", "a100000000000000000000", "b")
        for (i in sorted.indices) for (j in sorted.indices) {
            val sign = NaturalOrder.compare(sorted[i], sorted[j])
            if (i == j) assertEquals(0, sign) else if (setOf(sorted[i], sorted[j]) != setOf("1", "01")) assertEquals(i < j, sign < 0, "${sorted[i]} and ${sorted[j]}")
            assertEquals(sign > 0, NaturalOrder.compare(sorted[j], sorted[i]) < 0)
        }
    }

    @Test
    fun aHostGivesItsZoneOnlyToAxesWithoutOne() {
        val tokyo = TimeZoneContext.Bundled.get("Asia/Tokyo")
        val paris = TimeZoneContext.Bundled.get("Europe/Paris")
        val rows = listOf(Instant.parse("2026-01-01T00:00:00Z") to 1.0, Instant.parse("2026-01-01T06:00:00Z") to 2.0)
        fun zone(axis: AxisScope.() -> Unit) = (Builder.build(plot { xAxis(axis); line(rows, x = { it.first }, y = { it.second }) }.inTimeZone(tokyo), Theme.KiteLight).x as PositionScale.Time).scale.zone
        assertEquals(tokyo, zone { })
        assertEquals(paris, zone { timeZone(paris) })
        assertEquals(TimeZone.UTC, zone { timeZone(TimeZone.UTC) })
        assertEquals(TimeZone.UTC, zone { calendar(TradingCalendar()) })
        val spec = plot { line(rows, x = { it.first }, y = { it.second }) }
        assertNotEquals(spec, spec.inTimeZone(tokyo))
        assertEquals(spec.inTimeZone(tokyo), spec.inTimeZone(tokyo))
        assertEquals(figure(1, 1) { panel(spec.inTimeZone(tokyo), 0, 0) }, figure(1, 1) { panel(spec, 0, 0) }.inTimeZone(tokyo))
    }

    private enum class Size { Small, Medium, Large }

    @Test
    fun layersAndPanelsThatHoldPartOfTheLevelsKeepTheirOrder() {
        val first = listOf(Size.Small, Size.Large)
        val second = listOf(Size.Medium)
        assertEquals(listOf("Small", "Medium", "Large"), levels(plot { bar(first, x = { it }, y = { 1.0 }); bar(second, x = { it }, y = { 1.0 }) }))
        fun joined(vararg specs: PlotSpec) = PlotPipeline().let { _ ->
            io.github.yuroyami.kiteplot.pipeline.FigurePipeline().frame(figure(1, specs.size) { shareX = Share.All; specs.forEachIndexed { i, p -> panel(p, 0, i) } }, 900f, 300f)
        }.scene.layers.flatMap { it.items }.filterIsInstance<TextRun>().map { it.text.toString() }
        val enums = joined(plot { bar(first, x = { it }, y = { 1.0 }) }, plot { bar(second, x = { it }, y = { 1.0 }) }).filter { t -> Size.entries.any { it.name == t } }
        assertEquals(listOf("Small", "Medium", "Large"), enums.take(3))
        fun natural(names: List<String>) = plot { xAxis { naturalOrder() }; bar(names, x = { it }, y = { 1.0 }) }
        val texts = joined(natural(listOf("n1", "n10")), natural(listOf("n2"))).filter { it.startsWith("n") }
        assertEquals(listOf("n1", "n2", "n10"), texts.take(3))
    }

    @Test
    fun aLegendOverSeveralLayersKeepsTheOrderOfTheLevels() {
        fun color(spec: PlotSpec) = Builder.build(spec, Theme.KiteLight).color.keyed!!.levels
        val rows = listOf(Size.Small to 1.0, Size.Large to 2.0)
        val more = listOf(Size.Medium to 3.0)
        assertEquals(listOf("Small", "Medium", "Large"), color(plot {
            point(rows, x = { it.second }, y = { 1.0 }) { colorBy { it.first } }
            point(more, x = { it.second }, y = { 1.0 }) { colorBy { it.first } }
        }))
    }

    @Test
    fun aCategoryColumnKeepsTheOrderOfItsLevels() {
        val column = io.github.yuroyami.kiteplot.data.CategoryColumn(intArrayOf(2, 0, -1, 2), listOf("low", "mid", "high"))
        val table = io.github.yuroyami.kiteplot.data.DataTable.of("level" to column, "n" to io.github.yuroyami.kiteplot.data.DoubleColumn(doubleArrayOf(1.0, 2.0, 3.0, 4.0)))
        val spec = plot { bar(table, x = "level", y = "n") }
        assertEquals(listOf("low", "high"), levels(spec), "a level without a row takes no place")
        assertEquals(1, Builder.build(spec, Theme.KiteLight).diagnostics.droppedCount, "the missing value is reported")
    }
}
