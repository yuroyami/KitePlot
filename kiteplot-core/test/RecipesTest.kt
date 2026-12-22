/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot

import io.github.yuroyami.kiteplot.pipeline.Builder
import io.github.yuroyami.kiteplot.pipeline.PlotPipeline
import io.github.yuroyami.kiteplot.scene.PointBatch
import io.github.yuroyami.kiteplot.scene.PolylineBatch
import io.github.yuroyami.kiteplot.scene.RectBatch
import io.github.yuroyami.kiteplot.theme.Theme
import kotlin.test.Test
import kotlinx.datetime.plus
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class RecipesTest {
    private fun marks(spec: PlotSpec) = PlotPipeline().scene(spec, 400f, 300f).layers.first { it.id == "marks" }.items

    @Test
    fun aLollipopHasAStemFromZeroAndNoCaps() {
        val items = marks(plot { lollipop(listOf("a" to 3.0, "b" to 5.0), x = { it.first }, y = { it.second }) })
        assertEquals(2, items.filterIsInstance<PolylineBatch>().single().starts.size, "one stem per category and no caps")
        assertEquals(2, items.filterIsInstance<PointBatch>().single().points.size / 2)
        val built = Builder.build(plot { lollipop(listOf("a" to 3.0), x = { it.first }, y = { it.second }) }, Theme.KiteLight)
        assertTrue(built.y.positionOf(0.0) in 0.0..0.1, "the stems start at zero, near the bottom of the scale")
    }

    @Test
    fun aDumbbellHasTwoNamedDotsAndAStemWithoutADot() {
        val rows = listOf(Triple("x", 1.0, 4.0), Triple("y", 2.0, 3.0))
        val spec = plot { dumbbell(rows, x = { it.first }, from = { it.second }, to = { it.third }, fromLabel = "2020", toLabel = "2025") }
        assertEquals(listOf("2020", "2025"), spec.layers.drop(1).map { it.name })
        val items = marks(spec)
        assertEquals(2, items.filterIsInstance<PointBatch>().size, "the stem layer draws no dots")
    }

    @Test
    fun aBumpChartReversesYOnTopOfTheUserAxisAndAFunnelHidesItsValues() {
        val ranks = listOf(Triple(1, 1, "a"), Triple(2, 2, "a"), Triple(1, 2, "b"), Triple(2, 1, "b"))
        val bump = plot {
            yAxis { title = "Rank" }
            bump(ranks, x = { it.first }, rank = { it.second }, series = { it.third })
        }
        assertTrue(bump.y.reversed && bump.y.title.toString() == "Rank")
        val funnel = plot { funnel(listOf("Visit" to 100.0, "Cart" to 40.0, "Buy" to 10.0), stage = { it.first }, value = { it.second }) }
        assertTrue(funnel.x.reversed && !funnel.y.visible)
    }

    @Test
    fun aWaterfallStartsEachBarWhereTheLastOneEndedAndAddsATotal() {
        val built = Builder.build(plot { waterfall(listOf("Start" to 10.0, "Loss" to -4.0, "Gain" to 7.0), x = { it.first }, delta = { it.second }) }, Theme.KiteLight)
        val layer = built.layers.single()
        assertEquals(listOf(0.0, 10.0, 6.0, 0.0), layer.yMin!!.toList())
        assertEquals(listOf(10.0, 6.0, 13.0, 13.0), layer.y!!.numbers!!.toList())
        val bars = marks(plot { waterfall(listOf("Start" to 10.0, "Loss" to -4.0, "Gain" to 7.0), x = { it.first }, delta = { it.second }) })
            .filterIsInstance<RectBatch>().single()
        assertEquals(listOf(0x26A69A, 0xEF5350, 0x26A69A, 0x5C6BC0), bars.fills.map { it and 0xFFFFFF })
    }

    @Test
    fun aGanttBarRunsFromItsStartDateToItsEndDate() {
        val tasks = listOf(Triple("Design", kotlinx.datetime.LocalDate(2026, 1, 5), kotlinx.datetime.LocalDate(2026, 1, 16)),
            Triple("Build", kotlinx.datetime.LocalDate(2026, 1, 12), kotlinx.datetime.LocalDate(2026, 2, 6)))
        val built = Builder.build(plot { gantt(tasks, task = { it.first }, start = { it.second }, end = { it.third }) }, Theme.KiteLight)
        val layer = built.layers.single()
        val day = 86_400_000.0
        assertEquals(kotlinx.datetime.LocalDate(2026, 1, 5).toEpochDays() * day, layer.yMin!![0], 1.0)
        assertTrue(built.y.positionOf(layer.yMin!![0]) in -1e-9..0.05, "the earliest start is at the low end of the time domain")
        val bars = marks(plot { gantt(tasks, task = { it.first }, start = { it.second }, end = { it.third }) }).filterIsInstance<RectBatch>().single()
        val r = bars.rects
        assertTrue(r[2] - r[0] < r[6] - r[4], "the longer task draws the longer bar")
        assertTrue(r[1] < r[5], "the first task is at the top")
    }

    @Test
    fun aSlopeFieldFollowsTheSlopeAndAParametricCurveKeepsItsOrder() {
        val field = Builder.build(plot { slopeField(x = -1.0..1.0, y = -1.0..1.0, count = 4) { _, _ -> 1.0 } }, Theme.KiteLight).layers.single()
        assertEquals(16, field.n)
        for (i in 0 until field.n) {
            val dx = field.toX!![i] - field.x!!.numbers!![i]; val dy = field.toY!![i] - field.y!!.numbers!![i]
            assertEquals(dx, dy, 1e-12, "a slope of 1 on square cells draws at 45 degrees")
        }
        val circle = plot { parametric(0.0, 2 * kotlin.math.PI, points = 64, x = { kotlin.math.cos(it) }, y = { kotlin.math.sin(it) }) }
        val lines = marks(circle)
        assertTrue(lines.isNotEmpty(), "the curve draws")
        val built = Builder.build(circle, Theme.KiteLight).layers.single()
        assertEquals(1.0, built.x!!.numbers!![0], 1e-12); assertEquals(1.0, built.x!!.numbers!![63], 1e-12)
        assertTrue(built.path, "the rows stay in t order, not x order")
    }

    @Test
    fun anImplicitCircleAndAnErrorEllipseHaveTheRightSize() {
        val ring = Builder.build(plot { implicit(x = -2.0..2.0, y = -2.0..2.0) { x, y -> x * x + y * y - 1 } }, Theme.KiteLight).layers.single()
        var seen = 0
        for (i in 0 until ring.n) {
            // A NaN row breaks the contour into separate lines.
            if (ring.x!!.numbers!![i].isNaN()) continue
            seen++
            val r = kotlin.math.hypot(ring.x!!.numbers!![i], ring.y!!.numbers!![i])
            assertEquals(1.0, r, 0.02, "every point of the contour lies on the unit circle")
        }
        assertTrue(seen > 100)
        val scene = PlotPipeline().scene(plot { implicit(x = -2.0..2.0, y = -2.0..2.0) { x, y -> x * x + y * y - 1 } }, 400f, 300f)
        assertTrue(scene.layers.none { it.id == "legend" }, "one level draws no colorbar")
        // Points on a circle of radius 1 have a variance of 1/2 on each axis.
        val pts = List(400) { val t = 2 * kotlin.math.PI * it / 400; kotlin.math.cos(t) to kotlin.math.sin(t) }
        val ell = Builder.build(plot { errorEllipse(pts, x = { it.first }, y = { it.second }, level = 0.95) }, Theme.KiteLight).layers.single()
        val want = kotlin.math.sqrt(-2 * kotlin.math.ln(0.05)) * kotlin.math.sqrt(400.0 / 399 * 0.5)
        for (i in 0 until ell.n) assertEquals(want, kotlin.math.hypot(ell.x!!.numbers!![i], ell.y!!.numbers!![i]), 1e-6)
    }

    @Test
    fun aCalendarHeatmapPutsEachDayInItsWeekAndWeekday() {
        val days = List(21) { kotlinx.datetime.LocalDate(2026, 3, 4).plus(it, kotlinx.datetime.DateTimeUnit.DAY) to it.toDouble() }
        val spec = plot { calendarHeatmap(days, date = { it.first }, value = { it.second }) }
        val built = Builder.build(spec, Theme.KiteLight)
        val layer = built.layers.single()
        // 4 March 2026 is a Wednesday, so its column is the week of Monday 2 March.
        assertEquals(kotlinx.datetime.LocalDate(2026, 3, 2).toEpochDays() * 86_400_000L, layer.x!!.times!![0])
        assertEquals("Wed", layer.y!!.categories!![0])
        assertEquals(listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun"), (built.y as io.github.yuroyami.kiteplot.pipeline.PositionScale.Category).band.levels)
        assertTrue(spec.y.reversed)
        assertEquals(21, marks(spec).filterIsInstance<RectBatch>().single().fills.size, "one tile per day")
    }

    @Test
    fun ridgesStackFromTheTopAndTheTallestPeakHasTheOverlapHeight() {
        val rows = List(60) { (if (it % 2 == 0) "a" else "b") to (it % 7).toDouble() + if (it % 2 == 0) 0.0 else 3.0 }
        val spec = plot { ridgeline(rows, group = { it.first }, value = { it.second }, overlap = 1.5) }
        val layer = Builder.build(spec, Theme.KiteLight).layers.single()
        val first = (0 until layer.n).filter { layer.colorKeys!!.categories!![it] == "a" }
        assertTrue(first.all { layer.yMin!![it] == 1.0 }, "the first group sits on the top row")
        val tallest = (0 until layer.n).maxOf { layer.y!!.numbers!![it] - layer.yMin!![it] }
        assertEquals(1.5, tallest, 1e-9)
        assertTrue(!spec.y.visible)
    }

    @Test
    fun aRaincloudHasACloudABoxAndRainPerGroup() {
        val rows = List(40) { (if (it < 20) "a" else "b") to it.toDouble() }
        val built = Builder.build(plot { raincloud(rows, group = { it.first }, value = { it.second }) }, Theme.KiteLight)
        assertEquals(5, built.layers.size, "cloud, whiskers, box, median and rain")
        val rain = built.layers.last()
        assertEquals(40, rain.n)
        assertTrue((0 until rain.n).all { val y = rain.y!!.numbers!![it]; val row = if (it < 20) 1.0 else 0.0; y < row - 0.11 && y > row - 0.27 }, "the rain falls under its box")
        val box = built.layers[2]
        assertEquals(io.github.yuroyami.kiteplot.stat.Distribution.quantile(DoubleArray(20) { it.toDouble() }, 0.25), box.x!!.numbers!![0], 1e-12)
    }

    @Test
    fun aBulletDrawsBandsWidestFirstAndAGaugeFillsItsShare() {
        val spec = plot { bullet(listOf("Revenue" to 270.0), measure = { it.first }, value = { it.second }, target = { 250.0 }, ranges = { listOf(150, 225, 300) }) }
        val bands = Builder.build(spec, Theme.KiteLight).layers.first()
        assertEquals(listOf(300.0, 225.0, 150.0), bands.y!!.numbers!!.toList())
        assertTrue(spec.x.reversed, "bullets run sideways with the first measure at the top")
        val fills = marks(spec).filterIsInstance<RectBatch>().first().fills.map { it and 0xFFFFFF }
        assertEquals(listOf(0xE8E8E8, 0xD6D6D6, 0xBDBDBD), fills, "each narrower band is darker")
        val paths = marks(plot { gauge(25.0) }).filterIsInstance<io.github.yuroyami.kiteplot.scene.PathItem>()
        assertTrue(paths.isNotEmpty() && paths.all { (it.fill as io.github.yuroyami.kiteplot.scene.Fill.Solid).color.alpha == 255 }, "a polygon with an alpha of 1 fills solid")
        val gauge = Builder.build(plot { gauge(25.0) }, Theme.KiteLight)
        val arc = gauge.layers[1]
        // A quarter of 240 degrees: the filled arc ends at 150 degrees, on the outer radius.
        val last = (0 until arc.n).first { kotlin.math.abs(kotlin.math.hypot(arc.x!!.numbers!![it], arc.y!!.numbers!![it]) - 1.0) < 1e-9 &&
            it + 1 < arc.n && kotlin.math.abs(kotlin.math.hypot(arc.x!!.numbers!![it + 1], arc.y!!.numbers!![it + 1]) - 0.72) < 1e-9 }
        assertEquals(150.0, kotlin.math.atan2(arc.y!!.numbers!![last], arc.x!!.numbers!![last]) * 180 / kotlin.math.PI, 1e-9)
    }

    @Test
    fun aRoseScalesTheRadiusBySquareRootSoTheAreaFollowsTheValue() {
        val spec = polarPlot { rose(listOf("N" to 4.0, "E" to 1.0), direction = { it.first }, value = { it.second }) }
        val built = Builder.build(spec, Theme.KiteLight)
        assertEquals(2.0 * built.y.positionOf(1.0), built.y.positionOf(4.0), 1e-9, "four times the value is twice the radius")
    }
}
