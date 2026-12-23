/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot

import io.github.yuroyami.kiteplot.color.PlotColor
import io.github.yuroyami.kiteplot.data.EpochUnit
import io.github.yuroyami.kiteplot.interact.PlotView
import io.github.yuroyami.kiteplot.pipeline.Builder
import io.github.yuroyami.kiteplot.pipeline.BuiltLayer
import io.github.yuroyami.kiteplot.pipeline.PlotPipeline
import io.github.yuroyami.kiteplot.pipeline.PositionScale
import io.github.yuroyami.kiteplot.pipeline.Rows
import io.github.yuroyami.kiteplot.pipeline.Values
import io.github.yuroyami.kiteplot.pipeline.millisOf
import io.github.yuroyami.kiteplot.pipeline.timeOf
import io.github.yuroyami.kiteplot.scene.Scene
import io.github.yuroyami.kiteplot.scene.SemanticAnchor
import io.github.yuroyami.kiteplot.stat.Resample
import io.github.yuroyami.kiteplot.stat.TimeStep
import io.github.yuroyami.kiteplot.theme.Theme
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.microseconds
import kotlin.time.ExperimentalTime
import kotlin.time.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZoneContext
import kotlinx.datetime.zoneinfo.Bundled

@OptIn(ExperimentalTime::class, ExperimentalKitePlotApi::class)
class RowsTest {
    private class R(val x: Double, val y: Double, val g: String = "a", val c: String = "x1")

    private fun layer(spec: PlotSpec): BuiltLayer = Builder.build(spec, Theme.KiteLight).layers.first()
    private fun Scene.anchors(role: String) = layers.flatMap { it.items }.filterIsInstance<SemanticAnchor>().filter { it.role == role }

    @Test
    fun membersAreSortedByXWithinEachGroupAndKeepTies() {
        val rnd = Random(3)
        val n = 500
        val x = DoubleArray(n) { if (it % 17 == 0) Double.NaN else rnd.nextInt(40).toDouble() }
        val groups = IntArray(n) { rnd.nextInt(3) }
        val rows = Rows(n, x = Values(x), groups = groups, groupCount = 3)
        for (g in 0 until 3) {
            val expected = (0 until n).filter { groups[it] == g }.sortedBy { if (x[it].isNaN()) Double.MAX_VALUE else x[it] }
            assertContentEquals(expected.toIntArray(), rows.members(g))
        }
    }

    @Test
    fun aGroupHasTheSamePlaceInEveryStack() {
        val rows = listOf(Triple("x1", "A", 1.0), Triple("x1", "B", 2.0), Triple("x2", "B", 2.0), Triple("x2", "A", 1.0))
        val l = layer(plot { bar(rows, x = { it.first }, y = { it.third }) { colorBy { it.second }; stack() } })
        assertContentEquals(doubleArrayOf(0.0, 1.0, 1.0, 0.0), l.yMin)
    }

    @Test
    fun anEnumStacksInTheOrderOfItsLegend() {
        val rows = listOf(BinOutput.Density to 5.0, BinOutput.Count to 1.0)
        val l = layer(plot { bar(rows, x = { "x" }, y = { it.second }) { colorBy { it.first }; stack() } })
        assertContentEquals(doubleArrayOf(1.0, 0.0), l.yMin, "Count is declared first, so it sits at the base")
    }

    @Test
    fun aHistogramWithGroupsStacksToTheSameTotals() {
        val rows = List(60) { R((it * 7 % 23) / 2.0, 0.0, if (it % 3 == 0) "m" else "f") }
        val all = layer(plot { histogram(rows, x = { it.x }, bins = 6) })
        val split = layer(plot { histogram(rows, x = { it.x }, bins = 6) { colorBy { it.g } } })
        assertEquals(12, split.n)
        assertEquals(2, split.colors.distinct().size)
        for (b in 0 until 6) assertEquals(all.y!!.numbers!![b], split.y!!.numbers!![6 + b], "the second group ends at the total of bin $b")
        val beside = PlotPipeline().scene(plot { histogram(rows, x = { it.x }, bins = 6) { colorBy { it.g }; dodge() } }, 400f, 300f)
        val rects = beside.anchors("bar").map { it.bounds }.sortedBy { it.left }
        assertTrue(rects.size == 12 && rects.zipWithNext().all { (a, b) -> b.left >= a.right - 0.01f }, "dodged bars do not overlap")
    }

    @Test
    fun aCountBarKeepsItsGroups() {
        val rows = listOf(R(0.0, 0.0, "m", "x1"), R(0.0, 0.0, "f", "x1"), R(0.0, 0.0, "f", "x1"), R(0.0, 0.0, "f", "x2"))
        val l = layer(plot { countBar(rows, x = { it.c }) { colorBy { it.g } } })
        assertEquals(listOf("x1", "x1", "x2"), l.x!!.categories!!.toList())
        assertContentEquals(doubleArrayOf(1.0, 3.0, 1.0), l.y!!.numbers)
    }

    @Test
    fun aStackClosesUpWhenASeriesHides() {
        val rows = listOf(Triple("x1", "A", 5.0), Triple("x1", "B", 2.0))
        val spec = plot { bar(rows, x = { it.first }, y = { it.third }) { colorBy { it.second }; stack() } }
        val p = PlotPipeline()
        val b = p.scene(spec, 400f, 300f, view = PlotView(hidden = setOf("A"))).anchors("bar").single()
        assertEquals(p.last!!.panel.bottom, b.bounds.bottom, 0.5f)
        val whole = p.scene(spec, 400f, 300f).anchors("bar")
        assertEquals(b.bounds.height, whole.single { "B" in it.label }.bounds.height, 0.5f, "the bar keeps its own height")
    }

    @Test
    fun boxesOfTwoGroupsSitSideBySideAndTakeTheirColors() {
        val rows = List(80) { R(0.0, (it * 13 % 31).toDouble(), if (it % 2 == 0) "m" else "f", if (it % 4 < 2) "x1" else "x2") }
        for (spec in listOf(
            plot { boxplot(rows, x = { it.c }, y = { it.y }) { colorBy { it.g } } },
            plot { violin(rows, x = { it.c }, y = { it.y }) { colorBy { it.g } } },
        )) {
            assertEquals(2, layer(spec).colors.distinct().size)
            val boxes = PlotPipeline().scene(spec, 400f, 300f).anchors("bar").map { it.bounds }.sortedBy { it.left }
            assertEquals(4, boxes.size)
            assertTrue(boxes.zipWithNext().all { (a, b) -> b.left >= a.right - 0.01f }, "$boxes")
        }
    }

    @Test
    fun aColorThatRepeatsTheCategoryKeepsBoxesCentered() {
        val rows = List(40) { R(0.0, (it * 13 % 31).toDouble(), c = if (it % 2 == 0) "x1" else "x2") }
        fun boxes(style: BandScope<R>.() -> Unit) = PlotPipeline().scene(plot { legend = LegendPosition.None; boxplot(rows, x = { it.c }, y = { it.y }, style = style) }, 400f, 300f).anchors("bar").map { it.bounds.left }
        assertEquals(boxes {}, boxes { colorBy { it.c } })
    }

    @Test
    fun dodgedPointsMoveAndHoverFindsThemThere() {
        val rows = listOf(R(0.0, 1.0, "m"), R(0.0, 1.0, "f"))
        val p = PlotPipeline()
        val points = p.scene(plot { point(rows, x = { it.c }, y = { it.y }) { colorBy { it.g }; dodge() } }, 400f, 300f).anchors("point")
        assertTrue(points[1].bounds.left - points[0].bounds.left > 20f)
        for (a in points) assertEquals(a.row, p.last!!.nearest((a.bounds.left + a.bounds.right) / 2, (a.bounds.top + a.bounds.bottom) / 2)!!.row)
    }

    @Test
    fun aStatThatNamesItsSourcesKeepsKeysColorsAndSizes() {
        val rows = List(4) { R(3.0 - it, it.toDouble()) }
        val half = Stat("every second row") { x, y ->
            StatResult(doubleArrayOf(x[0], x[2]), doubleArrayOf(y[0], y[2]), yMin = doubleArrayOf(0.0, 0.0), yMax = doubleArrayOf(9.0, 9.0), source = intArrayOf(0, 2))
        }
        val red = PlotColor.rgb(0xFF0000)
        val l = layer(plot { point(rows, x = { it.x }, y = { it.y }) { key { "k${it.y.toInt()}" }; sizeBy { it.y }; color { if (it.y == 3.0) red else PlotColor.Black }; stat(half) } })
        assertEquals(listOf("k3", "k1"), l.ids!!.toList())
        // Without key { }, a kept row is known by the number of its data row.
        assertEquals("3", layer(plot { line(rows, x = { it.x }, y = { it.y }) { stat(half) } }).markKey(0).id)
        assertTrue(l.sizes!![0] > l.sizes!![1])
        assertEquals(listOf(red.argb, PlotColor.Black.argb), l.colors.toList())
        assertContentEquals(doubleArrayOf(9.0, 9.0), l.yMax)
    }

    @Test
    fun aStatWithArraysOfDifferentLengthsIsAClearError() {
        val e = assertFailsWith<IllegalArgumentException> { StatResult(DoubleArray(2), DoubleArray(3)) }
        assertTrue("2 x values and 3 y values" in e.message!!)
        val far = Stat("far") { x, y -> StatResult(x, y, source = IntArray(x.size) { 99 }) }
        val named = assertFailsWith<PlotSpecException> { layer(plot { line(listOf(R(0.0, 1.0)), x = { it.x }, y = { it.y }) { stat(far) } }) }
        assertTrue("'far'" in named.message!!)
    }

    @Test
    fun timesKeepTheirUnit() {
        val start = Instant.fromEpochMilliseconds(1_772_323_200_000L)
        val rows = List(10) { start + (it * 100).microseconds to it.toDouble() }
        val built = Builder.build(plot { point(rows, x = { it.first }, y = { it.second }) }, Theme.KiteLight)
        assertEquals(EpochUnit.Microseconds, (built.x as PositionScale.Time).scale.unit)
        val anchors = PlotPipeline().scene(plot { point(rows, x = { it.first }, y = { it.second }) }, 400f, 300f).anchors("point")
        assertEquals(10, anchors.map { it.bounds.left }.distinct().size)
        assertEquals(EpochUnit.Milliseconds, layer(plot { point(rows.take(1), x = { it.first }, y = { it.second }) }).x!!.unit)
        // Layers with different units share one scale, and a whole millisecond stays at its place.
        val mixed = Builder.build(plot { line(rows, x = { it.first }, y = { it.second }); line(rows.take(1), x = { it.first }, y = { it.second }) }, Theme.KiteLight)
        assertEquals(mixed.x.position(mixed.layers[0].x!!, 0), mixed.x.position(mixed.layers[1].x!!, 0))
    }

    @Test
    fun timesConvertToMillisecondsAndBack() {
        for (unit in listOf(EpochUnit.Milliseconds, EpochUnit.Microseconds)) for (t in longArrayOf(0, 1, -1, 1_772_323_200_123_457L)) {
            assertEquals(t, timeOf(millisOf(t, unit), unit), "$t $unit")
        }
        assertEquals(-0.001, millisOf(-1, EpochUnit.Microseconds), 1e-12)
        assertTrue(millisOf(Long.MIN_VALUE, EpochUnit.Nanoseconds).isNaN())
    }

    @Test
    fun theTextOfARowIsWrittenOnlyForAReader() {
        var written = 0
        val spec = plot { point(listOf(1.0, 2.0, 3.0), x = { it }, y = { it }) { describe { written++; "row $it" } } }
        val frame = PlotPipeline().frame(spec, 400f, 300f)
        assertEquals(listOf(0, 1, 2), frame.marks.map { it.row })
        assertEquals(0, written)
        assertEquals("row 2.0", frame.marks[1].text)
        assertEquals("row 3.0", frame.scene.anchors("point").last().label)
        assertEquals(2, written)
    }

    @Test
    fun aTimeZoneMovesInstantsButNotDates() {
        val zone = TimeZoneContext.Bundled.get("America/New_York")
        val noon = Instant.parse("2026-01-15T12:00:00Z")
        fun text(spec: PlotSpec) = PlotPipeline().scene(spec, 400f, 300f).anchors("point").first().label
        val instants = listOf(noon to 1.0, noon + 1.hours to 2.0)
        assertTrue("Jan 15, 2026 07:00" in text(plot { xAxis { timeZone(zone) }; point(instants, x = { it.first }, y = { it.second }) }))
        assertTrue("Jan 15, 2026 12:00" in text(plot { point(instants, x = { it.first }, y = { it.second }) }))
        val dates = listOf(LocalDate(2026, 1, 15) to 1.0, LocalDate(2026, 1, 16) to 2.0)
        val shown = text(plot { xAxis { timeZone(zone) }; point(dates, x = { it.first }, y = { it.second }) })
        assertTrue("Jan 15, 2026," in shown, shown)
        assertNotEquals(plot { xAxis { timeZone(zone) } }, plot { })
    }

    @Test
    fun bucketsStartAtLocalMidnightAlsoOnTheDayTheClockChanges() {
        val zone = TimeZoneContext.Bundled.get("America/New_York")
        // The clock moves forward on 2026-03-08, so that day has 23 hours.
        val late = Instant.parse("2026-03-09T03:30:00Z").toEpochMilliseconds()
        assertEquals(Instant.parse("2026-03-08T05:00:00Z").toEpochMilliseconds(), Resample.bucketStart(late, TimeStep.of(1.days), zone))
        assertEquals(Instant.parse("2026-03-01T05:00:00Z").toEpochMilliseconds(), Resample.bucketStart(late, TimeStep.months(), zone))
        assertEquals(Instant.parse("2026-03-09T03:00:00Z").toEpochMilliseconds(), Resample.bucketStart(late, TimeStep.of(1.hours), zone))
        assertEquals(Instant.parse("1969-12-01T00:00:00Z").toEpochMilliseconds(), Resample.bucketStart(-1L, TimeStep.months()))
    }

    @Test
    fun aSeeThroughLayerHasTheSameColorInItsMarksAndItsLegend() {
        val half = PlotColor.Black.withAlpha(0.5f)
        val l = layer(plot { point(listOf(1.0, 2.0), x = { it }, y = { it }) { color(half); alpha(0.5f) } })
        assertEquals(64, l.colorOf(1).alpha, "0.5 of 128")
        assertEquals(l.colorOf(1), l.seriesColor)
    }
}
