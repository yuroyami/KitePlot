/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot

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

    @Test
    fun aReplayedActionListGivesTheExpectedViewport() {
        val view = PlotView.Initial.reduceAll(listOf(PlotAction.ZoomAt(2.0), PlotAction.PanBy(0.25, 0.0)))
        assertViewport(Viewport(0.125, 0.625, 0.25, 0.75), view.viewport)
        // A drag down shows what was above, so y moves up.
        assertViewport(Viewport(0.125, 0.625, 0.3, 0.8), view.reduce(PlotAction.PanBy(0.0, 0.1)).viewport)
        assertEquals(Viewport.Full, view.reduce(PlotAction.Reset).viewport)
    }

    @Test
    fun theViewStaysInsideTheFullRangeAndAboveTheSmallestSpan() {
        val zoomed = PlotView.Initial.reduce(PlotAction.ZoomAt(2.0))
        assertViewport(Viewport(0.0, 0.5, 0.25, 0.75), zoomed.reduce(PlotAction.PanBy(5.0, 0.0)).viewport.let { Viewport(it.xStart, it.xEnd, it.yStart, it.yEnd) })
        assertEquals(Viewport.Full, PlotView.Initial.reduce(PlotAction.ZoomAt(0.25)).viewport)
        val deep = PlotView.Initial.reduceAll(List(40) { PlotAction.ZoomAt(10.0) }, ViewRules(minSpan = 1e-3))
        assertEquals(1e-3, deep.viewport.xSpan, 1e-12)
    }

    @Test
    fun aBoxZoomShowsTheBox() {
        val view = PlotView.Initial.reduce(PlotAction.ZoomToBox(0.2, 0.1, 0.6, 0.5))
        // The box top is 0.1 from the top of the panel, so 0.9 from the bottom.
        assertViewport(Viewport(0.2, 0.6, 0.5, 0.9), view.viewport)
    }

    @Test
    fun anXOnlyZoomFitsYToTheDataInView() {
        val spec = plot { line((0 until 1000).toList(), x = { it.toDouble() }, y = { it.toDouble() }) }
        val built = Builder.build(spec, Theme.KiteLight)
        val rules = ViewRules(axes = ZoomAxes.X)
        val view = PlotView.Initial.reduce(PlotAction.ZoomToBox(0.0, 0.0, 0.1, 1.0), rules)
        assertTrue(view.viewport.isFullY)
        val y = (ViewStage.apply(built, view, rules).y as PositionScale.Continuous).scale.domain
        // Rows 0 to 99 are in view: y fits them with 5% padding.
        assertTrue(y.low in -6.0..0.0 && y.high in 99.0..106.0, "y domain $y")
        // The same with a long line, which uses the min and max pyramid.
        val long = plot { line((0 until 100_000).toList(), x = { it.toDouble() }, y = { it.toDouble() }) }
        val longY = (ViewStage.apply(Builder.build(long, Theme.KiteLight), view, rules).y as PositionScale.Continuous).scale.domain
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
    fun theNearestMarkKeepsItsPlaceUntilAnotherIsClearlyCloser() {
        val spec = plot { point(listOf(1.0, 2.0, 3.0), x = { it }, y = { it }) }
        val pipeline = PlotPipeline()
        pipeline.scene(spec, 400f, 300f)
        // Row 0 sits at the bottom left, row 1 in the middle.
        val first = pipeline.nearest(0f, 300f, radius = 1_000f)!!
        val second = pipeline.nearest(200f, 150f, radius = 1_000f)!!
        assertEquals("point 1#0", first.key)
        assertEquals("point 1#1", second.key)
        assertEquals("point 1#0", pipeline.nearest(first.x + 1f, first.y + 1f, radius = 8f)?.key)
        assertNull(pipeline.nearest(first.x + 60f, first.y - 60f, radius = 8f))
        // Just past halfway, row 1 is closer by less than the hysteresis, so row 0 stays.
        val dx = (second.x - first.x) / 2
        val dy = (second.y - first.y) / 2
        val len = kotlin.math.hypot(dx, dy)
        val px = first.x + dx + dx / len * 0.5f
        val py = first.y + dy + dy / len * 0.5f
        assertEquals("point 1#1", pipeline.nearest(px, py, radius = 1_000f)?.key)
        assertEquals("point 1#0", pipeline.nearest(px, py, radius = 1_000f, previous = first)?.key)
        // Well past halfway, row 1 wins.
        assertEquals("point 1#1", pipeline.nearest(first.x + dx * 1.5f, first.y + dy * 1.5f, radius = 1_000f, previous = first)?.key)
    }

    @Test
    fun aSharedTooltipFindsTheRowUnderTheCursorInALongLine() {
        val n = 100_000
        val spec = plot { line((0 until n).toList(), x = { it.toDouble() }, y = { (it % 7).toDouble() }) { name = "load" } }
        val pipeline = PlotPipeline()
        pipeline.scene(spec, 1000f, 300f)
        val left = pipeline.atX(0f).single()
        val right = pipeline.atX(10_000f).single()
        assertEquals(0, left.row)
        assertEquals(n - 1, right.row)
        val middle = pipeline.atX((left.x + right.x) / 2).single()
        assertTrue(kotlin.math.abs(middle.row - n / 2) < n / 500, "row ${middle.row}")
        assertTrue(middle.text.startsWith("load: "), middle.text)
    }

    @Test
    fun aCategoryZoomKeepsOnlyTheCategoriesInView() {
        val names = listOf("a", "b", "c", "d", "e", "f", "g", "h")
        val spec = plot { bar(names, x = { it }, y = { names.indexOf(it) + 1.0 }) }
        val view = PlotView.Initial.reduce(PlotAction.ZoomToBox(0.0, 0.0, 0.5, 1.0), ViewRules(axes = ZoomAxes.X))
        val texts = PlotPipeline().scene(spec, 600f, 300f, view = view, rules = ViewRules(axes = ZoomAxes.X))
            .layers.first { it.id == "text" }.items.filterIsInstance<TextRun>().map { it.text }
        assertEquals(listOf("a", "b", "c", "d"), texts.filter { it in names })
    }

    @Test
    fun aPanRunsTheViewAndLayoutButNotTheBuild() {
        val pipeline = PlotPipeline()
        val spec = plot { line((0 until 500).toList(), x = { it.toDouble() }, y = { it.toDouble() }) }
        var view = PlotView.Initial.reduce(PlotAction.ZoomAt(4.0))
        pipeline.scene(spec, 400f, 300f, view = view)
        repeat(5) {
            view = view.reduce(PlotAction.PanBy(0.05, 0.0))
            pipeline.scene(spec, 400f, 300f, view = view)
        }
        assertEquals(1, pipeline.buildRuns)
        assertEquals(6, pipeline.layoutRuns)
    }

    private fun twoNamed() = plot {
        line(listOf(1.0, 2.0, 3.0), x = { it }, y = { it }) { name = "A" }
        line(listOf(1.0, 2.0, 3.0), x = { it }, y = { 4 - it }) { name = "B" }
    }

    @Test
    fun legendEntriesHaveAnchorsWithTheSeriesAsKey() {
        val pipeline = PlotPipeline()
        val legend = pipeline.scene(twoNamed(), 400f, 300f).anchors().filter { it.role == "legend" }
        assertEquals(listOf("A", "B"), legend.map { it.key })
        val hidden = pipeline.scene(twoNamed(), 400f, 300f, view = PlotView.Initial.reduce(PlotAction.ToggleSeries("A")))
        assertEquals("A, hidden", hidden.anchors().first { it.role == "legend" }.label)
        // A legend anchor is not a hit target for marks.
        val a = legend.first().bounds
        assertTrue(pipeline.nearest((a.left + a.right) / 2, (a.top + a.bottom) / 2, radius = 1f)?.series != "A")
    }

    @Test
    fun theFallbackThemeAppliesToSpecsWithoutATheme() {
        val dark = PlotPipeline().scene(twoNamed(), 400f, 300f, dark = true).dump()
        val pipeline = PlotPipeline().apply { fallbackTheme = Theme.default(true) }
        assertEquals(dark, pipeline.scene(twoNamed(), 400f, 300f, dark = false).dump())
    }

    @Test
    fun aHoverChangeReusesTheLastScene() {
        val pipeline = PlotPipeline()
        val first = pipeline.scene(twoNamed(), 400f, 300f)
        val runs = pipeline.layoutRuns to pipeline.sceneRuns
        val hovered = pipeline.scene(twoNamed(), 400f, 300f, view = PlotView.Initial.reduce(PlotAction.Hover("A#1")))
        assertTrue(first === hovered)
        assertEquals(runs, pipeline.layoutRuns to pipeline.sceneRuns)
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
        assertEquals(listOf("A" to false, "B" to true), pipeline.legend.map { it.label to it.hidden })
    }
}
