/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot

import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import io.github.yuroyami.kiteplot.interact.PlotAxes
import io.github.yuroyami.kiteplot.interact.ViewRange
import io.github.yuroyami.kiteplot.interact.MarkKey
import io.github.yuroyami.kiteplot.interact.PlotAction
import io.github.yuroyami.kiteplot.interact.PlotView
import io.github.yuroyami.kiteplot.interact.ViewRules
import io.github.yuroyami.kiteplot.interact.Viewport
import io.github.yuroyami.kiteplot.interact.ZoomAxes
import io.github.yuroyami.kiteplot.pipeline.Builder
import io.github.yuroyami.kiteplot.pipeline.PlotPipeline
import io.github.yuroyami.kiteplot.pipeline.PositionScale
import io.github.yuroyami.kiteplot.pipeline.ViewStage
import io.github.yuroyami.kiteplot.scene.PolylineBatch
import io.github.yuroyami.kiteplot.scene.TextRun
import io.github.yuroyami.kiteplot.theme.Theme
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalKitePlotApi::class)
class InteractTest {
    private fun assertViewport(expected: Viewport, actual: Viewport) {
        assertEquals(expected.xStart, actual.xStart, 1e-12, "x start of $actual")
        assertEquals(expected.xEnd, actual.xEnd, 1e-12, "x end of $actual")
        assertEquals(expected.yStart, actual.yStart, 1e-12, "y start of $actual")
        assertEquals(expected.yEnd, actual.yEnd, 1e-12, "y end of $actual")
    }

    private fun Viewport.afterAll(vararg actions: PlotAction, rules: ViewRules = ViewRules.Default) = actions.fold(this) { v, a -> v.after(a, rules) }

    @Test
    fun aReplayedActionListGivesTheExpectedViewport() {
        val view = Viewport.Full.afterAll(PlotAction.ZoomAt(2.0), PlotAction.PanBy(0.25, 0.0))
        assertViewport(Viewport(0.125, 0.625, 0.25, 0.75), view)
        // A drag down shows what was above, so y moves up.
        assertViewport(Viewport(0.125, 0.625, 0.3, 0.8), view.afterAll(PlotAction.PanBy(0.0, 0.1)))
    }

    @Test
    fun theViewStaysInsideTheFullRangeAndAboveTheSmallestSpan() {
        assertViewport(Viewport(0.0, 0.5, 0.25, 0.75), Viewport.Full.afterAll(PlotAction.ZoomAt(2.0), PlotAction.PanBy(5.0, 0.0)))
        assertViewport(Viewport.Full, Viewport.Full.afterAll(PlotAction.ZoomAt(0.25)))
        val deep = Viewport.Full.afterAll(*Array(40) { PlotAction.ZoomAt(10.0) }, rules = ViewRules(minSpan = 1e-3))
        assertEquals(1e-3, deep.xSpan, 1e-12)
    }

    @Test
    fun aBoxZoomShowsTheBox() {
        // The box top is 0.1 from the top of the panel, so 0.9 from the bottom.
        assertViewport(Viewport(0.2, 0.6, 0.5, 0.9), Viewport.Full.afterAll(PlotAction.ZoomToBox(0.2, 0.1, 0.6, 0.5)))
    }

    private fun axesOf(spec: PlotSpec): PlotAxes = PlotPipeline().apply { scene(spec, 400f, 300f) }.last!!.axes

    private fun square(max: Double, block: CartesianScope.() -> Unit = {}) = plot {
        xAxis { limits(0.0, max) }
        yAxis { limits(0.0, max) }
        block()
        point(listOf(1.0, max / 2), x = { it }, y = { it })
    }

    private fun assertRange(start: Double, end: Double, range: ViewRange?) {
        assertEquals(start, range!!.start, 1e-9, "start of $range")
        assertEquals(end, range.end, 1e-9, "end of $range")
    }

    @Test
    fun aGestureGivesDataValuesAndAResetTheFullAxes() {
        val axes = axesOf(square(10.0))
        val view = PlotView.Initial.reduce(PlotAction.ZoomToBox(0.2, 0.1, 0.6, 0.5), axes)
        assertRange(2.0, 6.0, view.x)
        assertRange(5.0, 9.0, view.y)
        assertEquals(PlotView.Initial, view.reduce(PlotAction.Reset))
        assertEquals(PlotView.Initial, view.reduce(PlotAction.ZoomAt(1e-3), axes), "a zoom all the way out follows the data again")
        // An axis that a gesture leaves alone keeps its exact range.
        val panned = view.reduce(PlotAction.PanBy(0.1, 0.0), axes)
        assertTrue(panned.y === view.y && panned.x != view.x)
        assertEquals(PlotView.Initial, PlotView.Initial.reduce(PlotAction.ZoomAt(2.0)), "no axes, no zoom")
    }

    @Test
    fun aGestureOnFlippedReversedAndLogAxesGivesTheValuesUnderIt() {
        val left = PlotAction.ZoomToBox(0.0, 0.0, 0.5, 1.0)
        val flipped = PlotView.Initial.reduce(left, axesOf(square(10.0) { flip() }))
        assertRange(0.0, 5.0, flipped.y)
        assertNull(flipped.x)
        assertRange(5.0, 10.0, PlotView.Initial.reduce(left, axesOf(square(10.0) { xAxis { reverse() } })).x)
        val log = plot { xAxis { log(); limits(1.0, 10_000.0) }; point(listOf(1.0, 100.0), x = { it }, y = { it }) }
        assertRange(1.0, 100.0, PlotView.Initial.reduce(left, axesOf(log)).x)
    }

    @Test
    fun aZoomKeepsItsValuesWhenTheDataGrows() {
        fun xDomain(max: Double, view: PlotView) =
            (ViewStage.apply(Builder.build(square(max), Theme.KiteLight), view, ViewRules.Default).x as PositionScale.Continuous).scale.domain
        val view = PlotView(x = ViewRange(2.0, 6.0))
        for (max in listOf(10.0, 20.0, 1000.0)) {
            assertEquals(2.0, xDomain(max, view).start, 1e-9)
            assertEquals(6.0, xDomain(max, view).end, 1e-9)
        }
        // A range with no data on the axis shows the full axis.
        assertEquals(10.0, xDomain(10.0, PlotView(x = ViewRange(50.0, 60.0))).end, 1e-9)
    }

    @Test
    fun aTimeZoomTakesInstants() {
        val t0 = Instant.fromEpochMilliseconds(1_772_323_200_000L)
        val spec = plot { line((0..60).toList(), x = { t0 + it.minutes }, y = { it.toDouble() }) }
        val view = PlotView(x = ViewRange(t0 + 10.minutes, t0 + 20.minutes))
        val x = (ViewStage.apply(Builder.build(spec, Theme.KiteLight), view, ViewRules.Default).x as PositionScale.Time).scale
        assertEquals(t0 + 10.minutes, Instant.fromEpochMilliseconds(x.start))
        assertEquals(t0 + 20.minutes, Instant.fromEpochMilliseconds(x.end))
    }

    @Test
    fun anXOnlyZoomFitsYToTheDataInView() {
        val spec = plot { line((0 until 1000).toList(), x = { it.toDouble() }, y = { it.toDouble() }) }
        val built = Builder.build(spec, Theme.KiteLight)
        val rules = ViewRules(axes = ZoomAxes.X)
        val box = PlotAction.ZoomToBox(0.0, 0.0, 0.1, 1.0)
        val view = PlotView.Initial.reduce(box, PlotAxes(built), rules)
        assertNull(view.y)
        val y = (ViewStage.apply(built, view, rules).y as PositionScale.Continuous).scale.domain
        // Rows 0 to 99 are in view: y fits them with 5% padding.
        assertTrue(y.low in -6.0..0.0 && y.high in 99.0..106.0, "y domain $y")
        // The same with a long line, which uses the min and max pyramid.
        val long = plot { line((0 until 100_000).toList(), x = { it.toDouble() }, y = { it.toDouble() }) }
        val longBuilt = Builder.build(long, Theme.KiteLight)
        val longView = PlotView.Initial.reduce(box, PlotAxes(longBuilt), rules)
        val longY = (ViewStage.apply(longBuilt, longView, rules).y as PositionScale.Continuous).scale.domain
        assertTrue(longY.high in 9_999.0..10_600.0, "y domain $longY")
    }

    @Test
    fun aHiddenSeriesIsNotDrawnButKeepsItsLegendEntry() {
        val spec = plot {
            line((0..9).toList(), x = { it.toDouble() }, y = { it.toDouble() }) { name = "rising" }
            line((0..9).toList(), x = { it.toDouble() }, y = { 9.0 - it }) { name = "falling" }
        }
        val scene = PlotPipeline().scene(spec, 500f, 300f, view = PlotView.Initial.reduce(PlotAction.ToggleSeries("falling")))
        assertEquals(1, scene.layers.first { it.id == "marks" }.items.filterIsInstance<PolylineBatch>().size)
        val legend = scene.layers.first { it.id == "legend" }.items.filterIsInstance<TextRun>().map { it.text }
        assertEquals(listOf("rising", "falling"), legend)
    }

    @Test
    fun aTooltipLeavesOutANameThatNobodyGave() {
        fun text(name: String?): String {
            val pipeline = PlotPipeline()
            pipeline.scene(plot { point(listOf(2.0), x = { it }, y = { it }) { if (name != null) this.name = name } }, 400f, 300f)
            return pipeline.last!!.nearest(200f, 150f, radius = 1_000f)!!.text
        }
        assertEquals("2, 2", text(null))
        assertEquals("Rain: 2, 2", text("Rain"))
    }

    @Test
    fun theNearestMarkKeepsItsPlaceUntilAnotherIsClearlyCloser() {
        val spec = plot { point(listOf(1.0, 2.0, 3.0), x = { it }, y = { it }) }
        val pipeline = PlotPipeline()
        pipeline.scene(spec, 400f, 300f)
        // Row 0 sits at the bottom left, row 1 in the middle.
        val first = pipeline.last!!.nearest(0f, 300f, radius = 1_000f)!!
        val second = pipeline.last!!.nearest(200f, 150f, radius = 1_000f)!!
        assertEquals(MarkKey("point 1", 0), first.key)
        assertEquals(MarkKey("point 1", 1), second.key)
        assertEquals(MarkKey("point 1", 0), pipeline.last!!.nearest(first.x + 1f, first.y + 1f, radius = 8f)?.key)
        assertNull(pipeline.last!!.nearest(first.x + 60f, first.y - 60f, radius = 8f))
        // Just past halfway, row 1 is closer by less than the hysteresis, so row 0 stays.
        val dx = (second.x - first.x) / 2
        val dy = (second.y - first.y) / 2
        val len = kotlin.math.hypot(dx, dy)
        val px = first.x + dx + dx / len * 0.5f
        val py = first.y + dy + dy / len * 0.5f
        assertEquals(MarkKey("point 1", 1), pipeline.last!!.nearest(px, py, radius = 1_000f)?.key)
        assertEquals(MarkKey("point 1", 0), pipeline.last!!.nearest(px, py, radius = 1_000f, previous = first)?.key)
        // Well past halfway, row 1 wins.
        assertEquals(MarkKey("point 1", 1), pipeline.last!!.nearest(first.x + dx * 1.5f, first.y + dy * 1.5f, radius = 1_000f, previous = first)?.key)
    }

    @Test
    fun aSharedTooltipFindsTheRowUnderTheCursorInALongLine() {
        val n = 100_000
        val spec = plot { line((0 until n).toList(), x = { it.toDouble() }, y = { (it % 7).toDouble() }) { name = "load" } }
        val pipeline = PlotPipeline()
        pipeline.scene(spec, 1000f, 300f)
        val left = pipeline.last!!.atX(0f).single()
        val right = pipeline.last!!.atX(10_000f).single()
        assertEquals(0, left.row)
        assertEquals(n - 1, right.row)
        val middle = pipeline.last!!.atX((left.x + right.x) / 2).single()
        assertTrue(kotlin.math.abs(middle.row - n / 2) < n / 500, "row ${middle.row}")
        assertTrue(middle.text.startsWith("load: "), middle.text)
    }

    @Test
    fun aCategoryZoomKeepsOnlyTheCategoriesInView() {
        val names = listOf("a", "b", "c", "d", "e", "f", "g", "h")
        val spec = plot { bar(names, x = { it }, y = { names.indexOf(it) + 1.0 }) }
        val view = PlotView.Initial.reduce(PlotAction.ZoomToBox(0.0, 0.0, 0.5, 1.0), axesOf(spec), ViewRules(axes = ZoomAxes.X))
        assertEquals(PlotView(x = ViewRange(0.0, 4.0)), view)
        val texts = PlotPipeline().scene(spec, 600f, 300f, view = view, rules = ViewRules(axes = ZoomAxes.X))
            .layers.first { it.id == "text" }.items.filterIsInstance<TextRun>().map { it.text }
        assertEquals(listOf("a", "b", "c", "d"), texts.filter { it in names })
    }

    @Test
    fun aPanRunsTheViewAndLayoutButNotTheBuild() {
        val pipeline = PlotPipeline()
        val spec = plot { line((0 until 500).toList(), x = { it.toDouble() }, y = { it.toDouble() }) }
        pipeline.scene(spec, 400f, 300f)
        var view = PlotView.Initial.reduce(PlotAction.ZoomAt(4.0), pipeline.last!!.axes)
        pipeline.scene(spec, 400f, 300f, view = view)
        repeat(5) {
            view = view.reduce(PlotAction.PanBy(0.05, 0.0), pipeline.last!!.axes)
            pipeline.scene(spec, 400f, 300f, view = view)
        }
        assertEquals(1, pipeline.buildRuns)
        assertEquals(7, pipeline.layoutRuns)
    }

    private fun twoNamed() = plot {
        line(listOf(1.0, 2.0, 3.0), x = { it }, y = { it }) { name = "A" }
        line(listOf(1.0, 2.0, 3.0), x = { it }, y = { 4 - it }) { name = "B" }
    }

    @Test
    fun legendEntriesHaveAnchorsWithTheSeriesAsKey() {
        val pipeline = PlotPipeline()
        val legend = pipeline.scene(twoNamed(), 400f, 300f).anchors().filter { it.role == "legend" }
        assertEquals(listOf("A", "B"), legend.map { it.series })
        val hidden = pipeline.scene(twoNamed(), 400f, 300f, view = PlotView.Initial.reduce(PlotAction.ToggleSeries("A")))
        assertEquals("A, hidden", hidden.anchors().first { it.role == "legend" }.label)
        // A legend anchor is not a hit target for marks.
        val a = legend.first().bounds
        assertTrue(pipeline.last!!.nearest((a.left + a.right) / 2, (a.top + a.bottom) / 2, radius = 1f)?.series != "A")
    }

    @Test
    fun theFallbackThemeAppliesToSpecsWithoutATheme() {
        val dark = PlotPipeline().scene(twoNamed(), 400f, 300f, dark = true).dump()
        val pipeline = PlotPipeline().apply { fallbackTheme = Theme.default(true) }
        assertEquals(dark, pipeline.scene(twoNamed(), 400f, 300f, dark = false).dump())
    }

    @Test
    fun eachLineRowIsAPointAnchor() {
        val anchors = PlotPipeline().scene(twoNamed(), 400f, 300f).anchors().filter { it.role == "point" }
        assertEquals(setOf("A#0", "A#1", "A#2", "B#0", "B#1", "B#2"), anchors.map { it.key.toString() }.toSet())
    }

    @Test
    fun thePipelineGivesItsLegendEntries() {
        val pipeline = PlotPipeline()
        pipeline.scene(twoNamed(), 400f, 300f, view = PlotView.Initial.reduce(PlotAction.ToggleSeries("B")))
        assertEquals(listOf("A" to false, "B" to true), pipeline.last!!.legend.map { it.series to it.hidden })
    }
}
