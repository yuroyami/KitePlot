/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot

import io.github.yuroyami.kiteplot.color.Colormap
import io.github.yuroyami.kiteplot.color.PlotColor
import io.github.yuroyami.kiteplot.data.DataTable
import io.github.yuroyami.kiteplot.data.IntColumn
import io.github.yuroyami.kiteplot.data.ObjectColumn
import io.github.yuroyami.kiteplot.format.Decimal
import io.github.yuroyami.kiteplot.format.NumberFormat
import io.github.yuroyami.kiteplot.pipeline.Builder
import io.github.yuroyami.kiteplot.pipeline.PlotPipeline
import io.github.yuroyami.kiteplot.pipeline.PlotFrame
import io.github.yuroyami.kiteplot.scale.DurationTransform
import io.github.yuroyami.kiteplot.scene.PolylineBatch
import io.github.yuroyami.kiteplot.scene.RasterImage
import io.github.yuroyami.kiteplot.scene.SceneItem
import io.github.yuroyami.kiteplot.scene.TextRun
import io.github.yuroyami.kiteplot.scene.TriangleMesh
import io.github.yuroyami.kiteplot.theme.Theme
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.DurationUnit

class DurationAndCalloutTest {
    private fun frame(spec: PlotSpec): PlotFrame = PlotPipeline().frame(spec, 480f, 320f)
    private fun PlotFrame.items(layer: String): List<SceneItem> = scene.layers.filter { it.id.startsWith(layer) }.flatMap { it.items }
    private fun PlotFrame.words(): List<String> = scene.layers.flatMap { it.items }.filterIsInstance<TextRun>().map { it.text }

    private fun yText(spec: PlotSpec, value: Double) = Builder.build(spec, Theme.KiteLight).y.text(value)

    @Test
    fun aDurationIsWrittenInItsParts() {
        val f = NumberFormat.duration()
        val cases = mapOf(
            0.0 to "0", 45.0 to "45s", 60.0 to "1m", 90.0 to "1m 30s", 5_400.0 to "1h 30m", 3_605.0 to "1h 5s", 90_000.0 to "1d 1h",
            0.25 to "250ms", 0.0015 to "1.5ms", 3e-6 to "3\u00b5s", 5e-9 to "5ns", -90.0 to "\u22121m 30s", 83.33333 to "1m 23.3s",
            12.3456 to "12.35s", 59.99999 to "1m", 0.99999999 to "1s", 3_599.99 to "1h", 86_399.9 to "1d", 1e13 to "115,740,741d",
        )
        for ((value, text) in cases) assertEquals(text, f.format(value), "$value")
        assertEquals("1h 30m", NumberFormat.duration(DurationUnit.MINUTES).format(90.0))
        assertEquals("250ms", NumberFormat.duration(DurationUnit.MILLISECONDS).format(250.0))
        assertEquals("", f.format(Double.NaN))
    }

    @Test
    fun theLabelsOfOneAxisUseTheSameUnits() {
        val f = NumberFormat.duration()
        assertEquals(listOf("0", "0.5s", "1s", "1.5s"), f.formatAll(listOf(0.0, 0.5, 1.0, 1.5).map { Decimal.of(it) }))
        assertEquals(listOf("0", "200ms", "400ms"), f.formatAll(listOf(0.0, 0.2, 0.4).map { Decimal.of(it) }))
    }

    @Test
    fun durationTicksSitOnWholePartsOfAMinuteAnHourAndADay() {
        fun ticks(max: Duration) = NumberFormat.duration().formatAll(DurationTransform.ticks(0.0, max.toDouble(DurationUnit.SECONDS), 5))
        assertEquals(listOf("0", "30s", "1m", "1m 30s", "2m"), ticks(2.minutes))
        assertEquals(listOf("0", "15m", "30m", "45m", "1h"), ticks(1.hours))
        assertEquals(listOf("0", "6h", "12h", "18h", "1d"), ticks(24.hours))
        assertEquals(listOf("0", "100ms", "200ms", "300ms", "400ms"), ticks(400.milliseconds))
        for (seconds in listOf(0.001, 0.7, 3.0, 47.0, 130.0, 1_000.0, 9_999.0, 70_000.0, 1e6, 1e8)) for (count in 2..9) {
            val n = DurationTransform.ticks(-seconds / 3, seconds, count).size
            assertTrue(n in 1..2 * count + 2, "$n ticks for $seconds s and $count wanted")
        }
    }

    @Test
    fun minorTicksOfADurationAxisDivideItsSteps() {
        val majors = listOf(0L, 3_600L, 7_200L).map { Decimal.of(it) }
        assertEquals(listOf(600.0, 1_200.0, 1_800.0), DurationTransform.minorTicks(majors, 0.0, 7_200.0).take(3).map { it.toDouble() })
    }

    private class Run(val km: Double, val time: Duration?)

    private val runs = listOf(Run(1.0, 5.minutes), Run(2.0, null), Run(3.0, 16.minutes), Run(4.0, 22.minutes + 30.seconds))

    @Test
    fun anAxisOfDurationsNeedsNoFormat() {
        val spec = plot { line(runs, x = { it.km }, y = { it.time }); hline(20.minutes) }
        val f = frame(spec)
        assertEquals("16m", yText(spec, 960.0))
        assertTrue(f.words().containsAll(listOf("10m", "20m")), "${f.words()}")
        assertTrue(f.words().none { it.contains("00") })
        // A stat keeps the durations, and shares of them are plain numbers.
        val shares = plot { bar(runs, x = { "run" }, y = { it.time }) { stack(normalize = true) } }
        assertEquals("0.5", yText(shares, 0.5))
        val own = plot { line(runs, x = { it.km }, y = { it.time }); yAxis { format(NumberFormat.fixed()) } }
        assertEquals("960", yText(own, 960.0))
    }

    @Test
    fun aTableColumnOfDurationsIsANumberAxis() {
        val table = DataTable.of("km" to IntColumn(intArrayOf(1, 2, 3)), "time" to ObjectColumn(listOf(5.minutes, 9.minutes, 14.minutes)))
        assertEquals("9m", yText(plot { line(table, x = "km", y = "time") }, 540.0))
    }

    @Test
    fun aColorScaleOfDurationsHasDurationLabels() {
        val f = frame(plot { point(runs, x = { it.km }, y = { it.km }) { colorBy { it.time } } })
        assertTrue("10m" in f.words() && "20m" in f.words(), "${f.words()}")
    }

    @Test
    fun aCalloutLeadsToItsPlace() {
        val rows = listOf(0.0, 5.0, 10.0)
        val f = frame(plot { point(rows, x = { it }, y = { it }); callout(5.0, 5.0, "Here", right = 60f, up = 50f) })
        val text = f.scene.layers.flatMap { it.items }.filterIsInstance<TextRun>().single { it.text == "Here" }.bounds()
        val line = f.scene.layers.flatMap { it.items }.filterIsInstance<PolylineBatch>().single { it.stroke.width == 1f && it.pointCount == 2 && it.points[0] > f.panel.centerX() && it.points[2] > f.panel.centerX() }.points
        assertEquals(f.panel.centerX() + 60f, (text.left + text.right) / 2, 0.5f)
        // It starts outside of the text and stops short of the point.
        assertTrue(line[0] < text.left || line[1] > text.bottom)
        assertEquals(5f, kotlin.math.hypot(line[2] - f.panel.centerX(), line[3] - (f.panel.top + f.panel.bottom) / 2), 0.1f)
    }

    private fun io.github.yuroyami.kiteplot.scene.SceneRect.centerX() = (left + right) / 2

    @Test
    fun aColorbarHasATipOnlyWhereValuesLieBeyondIt() {
        val map = Colormap.Viridis.withExtremes(under = PlotColor(0xFF112233.toInt()), over = PlotColor(0xFFAABBCC.toInt()))
        fun tips(min: Double?, max: Double?, at: LegendPosition = LegendPosition.Right) = frame(plot {
            point(listOf(0.0, 5.0, 10.0), x = { it }, y = { it }) { colorBy { it } }
            colorRange(min = min, max = max)
            colormap = map
            legend = at
        }).items("legend").filterIsInstance<TriangleMesh>().map { it.colors[0] }
        assertEquals(emptyList(), tips(null, null))
        assertEquals(listOf(map.over.argb), tips(null, 8.0))
        assertEquals(listOf(map.under.argb), tips(2.0, null))
        for (at in listOf(LegendPosition.Right, LegendPosition.Bottom)) assertEquals(listOf(map.under.argb, map.over.argb), tips(2.0, 8.0, at))
    }

    @Test
    fun theLabelsOfAColorbarStayOnTheirColorsWithTips() {
        val f = frame(plot { point(listOf(0.0, 5.0, 10.0), x = { it }, y = { it }) { colorBy { it } }; colorRange(min = 2.0, max = 8.0) })
        val bar = f.items("legend").filterIsInstance<RasterImage>().single().destination
        val label = f.items("legend").filterIsInstance<TextRun>().single { it.text == "8" }.bounds()
        assertEquals(bar.top, (label.top + label.bottom) / 2, 2f)
    }

    @Test
    fun panelTagsCountThePanelsAndSkipInsets() {
        val small = plot { line(listOf(0.0, 1.0), x = { it }, y = { it }) }
        val f = figure(1, 3) {
            panelTags()
            panel(plot { title = "One"; subtitle = "Sub"; line(listOf(0.0, 1.0), x = { it }, y = { it }) }, 0, 0)
            inset(small, 0.1f, 0.1f, 0.2f, 0.2f)
            panel(plot { subtitle = "Two"; line(listOf(0.0, 1.0), x = { it }, y = { it }) }, 0, 1)
            panel(small, 0, 2)
        }
        assertEquals(listOf("(a) One", null, null, null), f.panels.map { it.spec.title?.toString() })
        assertEquals(listOf("Sub", null, "(b) Two", "(c)"), f.panels.map { it.spec.subtitle?.toString() })
        val own = figure(1, 1) { panel(small, 0, 0); panelTags { "${it + 1}." } }
        assertEquals("1.", own.panels[0].spec.subtitle?.toString())
        assertNull(figure(1, 1) { panel(small, 0, 0) }.panels[0].spec.subtitle)
        val many = figure(1, 28) { panelTags(); repeat(28) { panel(small, 0, it) } }
        assertEquals(listOf("(z)", "(aa)", "(ab)"), many.panels.drop(25).map { it.spec.subtitle.toString() })
    }

    @Test
    fun onlyTickLabelsAskForDigitsOfOneWidth() {
        val f = frame(plot { title = "T"; line(listOf(0.0, 1.0), x = { it }, y = { it }) })
        val texts = f.scene.layers.flatMap { it.items }.filterIsInstance<TextRun>()
        assertTrue(texts.filter { it.text != "T" }.all { it.style.tabularFigures } && texts.none { it.text == "T" && it.style.tabularFigures })
    }

    @Test
    fun aHistogramTakesDurations() {
        class Run(val length: Duration)
        val runs = List(60) { Run((it * 97 % 180).minutes) }
        val f = PlotPipeline().frame(plot { durationHistogram(runs, x = { it.length }, bins = 6) }, 480f, 320f)
        val words = f.scene.layers.flatMap { it.items }.filterIsInstance<TextRun>().map { it.text }
        assertTrue(words.any { "h" in it }, "$words")
    }

    @Test
    fun minorTicksSitBetweenTheTicks() {
        fun small(count: Int?): Int {
            val spec = plot { line(listOf(0.0, 10.0), x = { it }, y = { it }); xAxis { tickCount(3); count?.let { minorTicks(it) } }; yAxis { hide() } }
            val lines = PlotPipeline().scene(spec, 480f, 320f).layers.flatMap { it.items }.filterIsInstance<io.github.yuroyami.kiteplot.scene.PolylineBatch>()
            // The panel sits above the ticks, so a tick is a short upright line. A small one is half as long.
            val lengths = lines.flatMap { l -> (0 until l.lineCount).filter { l.lineLength(it) == 2 }.map { val k = l.starts[it] * 2; if (l.points[k] == l.points[k + 2]) l.points[k + 3] - l.points[k + 1] else 0f } }
            val tick = io.github.yuroyami.kiteplot.theme.Theme.KiteLight.tickLength
            return lengths.count { it == tick / 2 }
        }
        assertEquals(0, small(null))
        assertEquals(0, small(0))
        // Ticks at 0, 5 and 10 leave two gaps.
        assertEquals(8, small(4))
    }
}
