/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot

import io.github.yuroyami.kiteplot.color.PlotColor
import io.github.yuroyami.kiteplot.format.NumberFormat
import io.github.yuroyami.kiteplot.guide.AxisTicks
import io.github.yuroyami.kiteplot.pipeline.Builder
import io.github.yuroyami.kiteplot.pipeline.BuiltLayer
import io.github.yuroyami.kiteplot.pipeline.toScene
import io.github.yuroyami.kiteplot.scene.PolylineBatch
import io.github.yuroyami.kiteplot.scene.RectBatch
import io.github.yuroyami.kiteplot.scene.Scene
import io.github.yuroyami.kiteplot.scene.SceneItem
import io.github.yuroyami.kiteplot.scene.TextRun
import io.github.yuroyami.kiteplot.stat.BinRule
import io.github.yuroyami.kiteplot.stat.Bins
import io.github.yuroyami.kiteplot.theme.Theme
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlinx.datetime.LocalDate

@OptIn(ExperimentalKitePlotApi::class)
class TicksAndBandsTest {
    private val rows = (0..100).map { it.toDouble() }

    private fun layer(spec: PlotSpec): BuiltLayer = Builder.build(spec, Theme.KiteLight).layers.first()

    private fun xTicks(length: Float = 600f, axis: AxisScope.() -> Unit): AxisTicks {
        val spec = plot { line(rows, x = { it }, y = { it }); xAxis(axis) }
        return Builder.build(spec, Theme.KiteLight).x.ticks(spec.x.ticks, length, true)
    }

    private fun Scene.items(): List<SceneItem> = layers.flatMap { it.items }
    private fun Scene.texts(): List<String> = items().filterIsInstance<TextRun>().map { it.text }

    @Test
    fun ticksSitAtTheGivenValues() {
        val t = xTicks { ticks(listOf(0, 12.5, 100, 400), listOf("start", "eighth", "end", "far")) }
        assertEquals(listOf("start", "eighth", "end"), t.labels, "a value outside the axis has no tick")
        assertContentEquals(doubleArrayOf(0.0, 0.125, 1.0), t.positions)
    }

    @Test
    fun givenTicksUseTheFormatOfTheAxis() {
        assertEquals(listOf("0%", "50%"), xTicks { ticks(listOf(0, 0.5)); format(NumberFormat.percent()) }.labels)
    }

    @Test
    fun aTickCountSetsAboutThatManyTicks() {
        assertTrue(xTicks { tickCount(3) }.labels.size in 2..4)
        assertTrue(xTicks { tickCount(20) }.labels.size in 15..26)
    }

    @Test
    fun givenLabelsShowInTheScene() {
        val texts = plot { line(rows, x = { it }, y = { it }); yAxis { ticks(listOf(0, 100), listOf("low", "high")) } }.toScene(400f, 300f).texts()
        assertTrue("low" in texts && "high" in texts, "$texts")
    }

    @Test
    fun givenLabelsStayWhenEachHasRoomNextToItsNeighbors() {
        val names = listOf("midnight", "6 am", "noon", "6 pm", "midnight")
        fun texts(width: Float) = plot {
            line(rows, x = { it * 0.24 }, y = { it })
            xAxis { ticks(listOf(0, 6, 12, 18, 24), names) }
        }.toScene(width, 300f).texts().filter { it in names }
        assertEquals(names, texts(400f), "the widest label does not set the room of the others")
        assertTrue(texts(170f).size < names.size, "a narrow plot leaves some out")
    }

    @Test
    fun theLegendOfAReferenceLineIsDashedLikeTheLine() {
        val scene = plot { line(rows, x = { it }, y = { it }) { name = "Data" }; hline(50.0) { name = "Limit" } }.toScene(400f, 300f)
        val keys = scene.layers.first { it.id == "legend" }.items.filterIsInstance<PolylineBatch>().map { it.stroke.dash?.toList() }
        assertEquals(listOf(null, listOf(4f, 3f)), keys)
    }

    @Test
    fun datesAndCategoriesTakeTicks() {
        val days = (1..28).map { LocalDate(2026, 2, it) }
        val dates = plot { line(days, x = { it }, y = { it.day }); xAxis { ticks(listOf(LocalDate(2026, 2, 1), LocalDate(2026, 2, 14))) } }
        assertEquals(listOf("Feb 1, 2026", "Feb 14, 2026"), Builder.build(dates, Theme.KiteLight).x.ticks(dates.x.ticks, 600f, true).labels)
        val names = plot { bar(listOf("a", "b", "c"), x = { it }, y = { 1.0 }); xAxis { ticks(listOf("c", "a", "z")) } }
        assertEquals(listOf("c", "a"), Builder.build(names, Theme.KiteLight).x.ticks(names.x.ticks, 600f, true).labels)
    }

    @Test
    fun wrongTicksFail() {
        assertFailsWith<IllegalArgumentException> { plot { xAxis { ticks(listOf(1, 2), listOf("one")) } } }
        val spec = plot { line(rows, x = { it }, y = { it }); xAxis { ticks(listOf("noon")) } }
        assertFailsWith<PlotSpecException> { Builder.build(spec, Theme.KiteLight) }
    }

    @Test
    fun aBandCoversItsRangeAndReachesTheEdgeWhenItIsInfinite() {
        val spec = plot {
            hband(20.0, 40.0)
            vband(75.0, Double.POSITIVE_INFINITY)
            line(rows, x = { it }, y = { it })
            yAxis { limits(0.0, 100.0) }
        }
        val scene = spec.toScene(400f, 300f)
        val (across, up) = scene.items().filterIsInstance<RectBatch>().filter { it.fills.size == 1 }.map { it.rects }.takeLast(2)
        val panelHeight = up[3] - up[1]
        val panelWidth = across[2] - across[0]
        assertEquals(0.2f, (across[3] - across[1]) / panelHeight, 1e-3f)
        assertEquals(0.4f, (up[3] - across[1]) / panelHeight, 1e-3f)
        assertEquals(0.25f, (up[2] - up[0]) / panelWidth, 1e-3f)
        assertEquals(across[2], up[2], 1e-3f)
    }

    @Test
    fun aBandWidensTheAxis() {
        val y = Builder.build(plot { hband(200.0, 300.0); line(rows, x = { it }, y = { it }) }, Theme.KiteLight).y
        assertTrue(y.positionOf(300.0) <= 1.0)
    }

    @Test
    fun aTimeAxisTakesLinesAndBandsAtDates() {
        val days = (1..28).map { LocalDate(2026, 2, it) }
        val spec = plot {
            vband(LocalDate(2026, 2, 7), LocalDate(2026, 2, 9))
            vline(LocalDate(2026, 3, 4))
            line(days, x = { it }, y = { it.day })
        }
        val x = Builder.build(spec, Theme.KiteLight).x
        assertEquals(1.0, x.positionOfAny(LocalDate(2026, 3, 4))!!, 1e-9, "the line widens the axis")
        val band = spec.toScene(400f, 300f).items().filterIsInstance<RectBatch>().single { PlotColor(it.fills[0]).alpha in 1..254 }.rects
        assertEquals(2.0 / 31, (band[2] - band[0]).toDouble() / (400.0), 0.02, "two of the 31 days")
        val wrong = plot { vline(LocalDate(2026, 3, 4)); line(rows, x = { it }, y = { it }) }
        assertFailsWith<PlotSpecException> { Builder.build(wrong, Theme.KiteLight) }
    }

    @Test
    fun aReferenceLineTakesNoSeriesColor() {
        fun line(rule: Boolean) = Builder.build(plot { if (rule) hline(5.0); line(rows, x = { it }, y = { it }) }, Theme.KiteLight).layers.last().seriesColor
        assertEquals(line(false), line(true))
        val rule = layer(plot { hline(5.0) { name = "Goal" }; line(rows, x = { it }, y = { it }) })
        assertEquals(Theme.KiteLight.typography.axisTitle.color, rule.seriesColor, "the legend shows the color that the line has")
    }

    // Counts checked against NumPy histogram([1, 2, 2, 3, 5, 8, 13], [0, 2, 3, 10]).
    @Test
    fun aHistogramTakesUnevenEdges() {
        val values = listOf(1.0, 2.0, 2.0, 3.0, 5.0, 8.0, 13.0)
        val counts = layer(plot { histogram(values, x = { it }) { edges(listOf(0.0, 2.0, 3.0, 10.0)) } })
        assertContentEquals(doubleArrayOf(1.0, 2.0, 3.0), counts.y!!.numbers)
        val density = layer(plot { histogram(values, x = { it }, output = BinOutput.Density) { edges(listOf(0.0, 2.0, 3.0, 10.0)) } })
        val area = density.y!!.numbers!!.zip(listOf(2.0, 1.0, 7.0)).sumOf { (h, w) -> h * w }
        assertEquals(1.0, area, 1e-12)
        assertContentEquals(intArrayOf(1, 2, 3), Bins.compute(values.toDoubleArray(), doubleArrayOf(0.0, 2.0, 3.0, 10.0)).counts)
    }

    @Test
    fun aBinWidthGivesRoundEdges() {
        val r = Bins.ofWidth(doubleArrayOf(0.1, 0.2, 0.3, 0.3, 0.69, 0.7), 0.1)
        assertContentEquals(doubleArrayOf(0.1, 0.2, 0.3, 0.4, 0.5, 0.6, 0.7, 0.8), r.edges)
        assertContentEquals(intArrayOf(1, 1, 2, 0, 0, 1, 1), r.counts)
        val five = Bins.ofWidth(doubleArrayOf(-7.0, 0.0, 12.0), 5.0)
        assertContentEquals(doubleArrayOf(-10.0, -5.0, 0.0, 5.0, 10.0, 15.0), five.edges)
        assertContentEquals(intArrayOf(1, 0, 1, 0, 1), five.counts)
    }

    @Test
    fun aCumulativeHistogramEndsAtTheTotal() {
        fun last(output: BinOutput) = layer(plot { histogram(rows, x = { it + 0.5 }, output = output) { cumulative() } }).y!!.numbers!!
        assertEquals(101.0, last(BinOutput.Count).last())
        assertEquals(1.0, last(BinOutput.Probability).last(), 1e-12)
        assertEquals(1.0, last(BinOutput.Density).last(), 1e-12)
        assertTrue(last(BinOutput.Count).toList().zipWithNext().all { (a, b) -> b >= a })
    }

    @Test
    fun aHistogramTakesOneWayToCut() {
        assertFailsWith<PlotSpecException> { plot { histogram(rows, x = { it }, bins = 5) { binWidth(2.0) } } }
        assertFailsWith<IllegalArgumentException> { plot { histogram(rows, x = { it }) { edges(listOf(1.0, 1.0)) } } }
        val sturges = layer(plot { histogram(rows, x = { it }) { rule(BinRule.Sturges) } })
        assertEquals(Bins.compute(rows.toDoubleArray(), BinRule.Sturges).binCount, sturges.n)
    }
}
