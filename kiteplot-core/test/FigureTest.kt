/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot

import io.github.yuroyami.kiteplot.interact.FigureView
import io.github.yuroyami.kiteplot.interact.PlotAction
import io.github.yuroyami.kiteplot.interact.ViewRules
import io.github.yuroyami.kiteplot.interact.ZoomAxes
import io.github.yuroyami.kiteplot.pipeline.FigurePipeline
import io.github.yuroyami.kiteplot.scene.Scene
import io.github.yuroyami.kiteplot.scene.TextAnchor
import io.github.yuroyami.kiteplot.scene.TextRun
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class FigureTest {
    // Four panels with different x and y ranges, so their tick labels differ in width.
    private fun quad(shareX: Share, shareY: Share = Share.None) = figure(2, 2) {
        this.shareX = shareX
        this.shareY = shareY
        panel(0, 0) { point(listOf(0.0 to 1.0, 3.0 to 2.0), x = { it.first }, y = { it.second }) }
        panel(0, 1) { point(listOf(1.0 to 100.0, 9.0 to 4500.0), x = { it.first }, y = { it.second }) }
        panel(1, 0) { point(listOf(2.0 to 0.001, 5.0 to 0.004), x = { it.first }, y = { it.second }) }
        panel(1, 1) { point(listOf(-4.0 to 10.0, 2.0 to 20.0), x = { it.first }, y = { it.second }) }
    }

    // The bottom tick labels of panel [i]: top-centered text runs under its plot area.
    private fun xLabels(scene: Scene, i: Int): List<String> = scene.layers.filter { it.id == "panel-$i/axes" || it.id == "panel-$i/text" }
        .flatMap { it.items }.filterIsInstance<TextRun>().filter { it.align == TextAnchor.Horizontal.Center }.map { it.text }

    @Test
    fun aSharedXGivesBothColumnsTheSameTicks() {
        val pipeline = FigurePipeline()
        val frame = pipeline.frame(quad(Share.All), 800f, 600f)
        val scene = frame.scene
        val left = xLabels(scene, 2)
        assertTrue(left.size >= 3, "the bottom row has x labels: $left")
        assertEquals(left, xLabels(scene, 3), "both columns show the same x ticks")
        assertTrue(xLabels(scene, 0).isEmpty() && xLabels(scene, 1).isEmpty(), "the top row hides the shared x labels")
        // With y shared too, the right column hides its y labels and gets wider. The x ticks must still match.
        val rnd = kotlin.random.Random(71)
        val obs = List(240) { Triple(listOf("Coast", "Valley", "Ridge", "Plain")[it % 4], rnd.nextDouble(0.0, 10.0), 2.0 + (it % 4) * 1.5 + rnd.nextDouble(-1.5, 1.5)) }
        // The legend narrows the panels, so a tick count that follows the width differs between the columns.
        val facets = facetWrap(obs, by = { it.first }) { part ->
            point(part, x = { it.second }, y = { it.third }) { colorBy { listOf("oak", "pine", "birch")[(it.second * 7).toInt() % 3] } }
        }
        val both = FigurePipeline().scene(facets, 640f, 440f)
        assertEquals(xLabels(both, 2), xLabels(both, 3), "a wider panel keeps the ticks of its group")
        val own = FigurePipeline().scene(quad(Share.None), 800f, 600f)
        assertNotEquals(xLabels(own, 2), xLabels(own, 3), "without sharing, the columns differ")
    }

    // Two panels side by side, and an inset that the spec names first.
    private fun withInset() = figure(1, 2) {
        inset(plot { point(listOf(7.0), x = { it }, y = { it }) { name = "small" } }, 0.05f, 0.05f, 0.45f, 0.95f)
        panel(0, 0) { point(listOf(1.0, 2.0, 3.0), x = { it }, y = { it }) { name = "left" } }
        panel(0, 1) { point(listOf(4.0, 5.0, 6.0), x = { it }, y = { it }) { name = "right" } }
    }

    @Test
    fun thePanelsKeepTheOrderOfTheSpec() {
        val frame = FigurePipeline().frame(withInset(), 800f, 400f)
        assertTrue(frame.panels[0].width < frame.panels[1].width, "the inset is first and smaller")
        assertTrue(frame.panels[1].right <= frame.panels[2].left)
        assertEquals(frame.scene.layers.size, frame.scene.layers.map { it.id }.toSet().size, "every layer has its own id")
        assertTrue("4 to 6" in frame.summary && "3 panels" in frame.summary, frame.summary)
    }

    @Test
    fun aHitNamesThePanelUnderThePointer() {
        val frame = FigurePipeline().frame(withInset(), 800f, 400f)
        fun middle(i: Int) = frame.panels[i].let { (it.left + it.right) / 2 to (it.top + it.bottom) / 2 }
        val (x, y) = middle(2)
        val right = frame.nearest(x, y)!!
        assertEquals(2, right.panel)
        assertEquals("right: 5, 5", right.mark.text)
        assertEquals(x, right.mark.x, 1f); assertEquals(y, right.mark.y, 1f)
        // The inset covers the left panel.
        val (ix, iy) = middle(0)
        assertEquals("small: 7, 7", frame.nearest(ix, iy)!!.mark.text)
        assertEquals(null, frame.nearest(x + 40f, y, radius = 5f))
        assertEquals(null, frame.nearest(-5f, y))
        assertEquals("right: 5, 5", frame.nearest(x + 3f, y, previous = right)!!.mark.text)
    }

    @Test
    fun thePlotAreasOfARowAndAColumnLineUp() {
        val pipeline = FigurePipeline()
        val frame = pipeline.frame(quad(Share.None), 800f, 600f)
        val a = frame.panels
        assertEquals(a[0].top, a[1].top); assertEquals(a[0].bottom, a[1].bottom)
        assertEquals(a[2].top, a[3].top); assertEquals(a[2].bottom, a[3].bottom)
        assertEquals(a[0].left, a[2].left); assertEquals(a[0].right, a[2].right)
        assertEquals(a[1].left, a[3].left); assertEquals(a[1].right, a[3].right)
    }

    @Test
    fun facetsShareColorsAndDrawOneLegend() {
        data class Row(val site: String, val kind: String, val x: Double, val y: Double)
        val rows = listOf(Row("A", "cat", 1.0, 2.0), Row("A", "dog", 2.0, 3.0), Row("B", "dog", 1.0, 1.0), Row("B", "fox", 3.0, 2.0))
        val fig = facetWrap(rows, by = { it.site }) { part -> point(part, x = { it.x }, y = { it.y }) { colorBy { it.kind } } }
        assertEquals(2, fig.panels.size)
        val scene = FigurePipeline().scene(fig, 800f, 400f)
        assertEquals(1, scene.layers.count { it.id == "legend" }, "one legend for the figure")
        assertTrue(scene.layers.none { it.id.endsWith("/legend") }, "the panels draw no legend of their own")
        // "dog" is the second level in both panels, so it has the same color.
        val dots = (0..1).map { i -> scene.layers.first { it.id == "panel-$i/marks" }.items.filterIsInstance<io.github.yuroyami.kiteplot.scene.PointBatch>().single() }
        assertEquals(dots[0].fills[1], dots[1].fills[0], "a level keeps its color across panels")
        assertEquals(listOf("A", "B"), fig.panels.map { it.spec.subtitle.toString() })
    }

    @Test
    fun aPanelCanSpanCellsAndAnInsetSitsOverTheGrid() {
        val fig = figure(2, 2) {
            panel(0, 0, columnSpan = 2) { line(listOf(0.0 to 0.0, 1.0 to 1.0), x = { it.first }, y = { it.second }) }
            panel(1, 0) { point(listOf(0.0 to 0.0), x = { it.first }, y = { it.second }) }
            panel(1, 1) { point(listOf(0.0 to 0.0), x = { it.first }, y = { it.second }) }
            inset(plot { point(listOf(0.0 to 0.0), x = { it.first }, y = { it.second }) }, 0.6f, 0.05f, 0.95f, 0.3f)
        }
        val pipeline = FigurePipeline()
        val frame = pipeline.frame(fig, 800f, 600f)
        val a = frame.panels
        assertEquals(4, a.size)
        assertEquals(a[1].left, a[0].left); assertEquals(a[2].right, a[0].right)
        assertTrue(a[3].left > 0.6f * 800f - 1 && a[3].top < a[0].bottom, "the inset sits inside the top panel")
    }

    @Test
    fun scalesOfDifferentKindsAreNotSharedAndKeepTheirLabels() {
        val fig = figure(2, 1) {
            shareX = Share.Column
            panel(0, 0) { bar(listOf("a" to 1.0, "b" to 2.0), x = { it.first }, y = { it.second }) }
            panel(1, 0) { point(listOf(1.0 to 1.0, 5.0 to 2.0), x = { it.first }, y = { it.second }) }
        }
        val scene = FigurePipeline().scene(fig, 400f, 400f)
        assertEquals(listOf("a", "b"), xLabels(scene, 0), "a category x over a number x keeps its own labels")
    }

    @Test
    fun aFigureMixesPolarAndCartesianPanels() {
        val fig = figure(1, 2) {
            shareY = Share.Row
            panel(polarPlot { pie(listOf(3.0 to "a", 5.0 to "b"), value = { it.first }, category = { it.second }) }, 0, 0)
            panel(0, 1) { bar(listOf("a" to 3.0, "b" to 5.0), x = { it.first }, y = { it.second }) }
        }
        val pipeline = FigurePipeline()
        val frame = pipeline.frame(fig, 600f, 300f)
        val scene = frame.scene
        assertTrue(scene.layers.any { it.id == "panel-0/marks" && it.items.isNotEmpty() }, "the pie draws")
        assertTrue(scene.layers.any { it.id == "panel-1/marks" && it.items.isNotEmpty() }, "the bars draw")
        assertTrue(frame.summary.startsWith("Figure, 2 panels."))
    }

    private fun legendTexts(scene: Scene): List<String> = scene.layers.filter { it.id == "legend" || it.id.endsWith("/legend") }
        .flatMap { it.items }.filterIsInstance<TextRun>().map { it.text }

    @Test
    fun everySeriesOfEveryPanelIsInTheLegend() {
        val pts = listOf(1.0 to 1.0, 2.0 to 2.0)
        val fig = figure(1, 2) {
            panel(0, 0) { line(pts, x = { it.first }, y = { it.second }) { name = "Revenue" }; line(pts, x = { it.first }, y = { it.second * 2 }) { name = "Cost" } }
            panel(0, 1) { line(pts, x = { it.first }, y = { it.second }) { name = "Profit" }; line(pts, x = { it.first }, y = { it.second * 3 }) { name = "Loss" } }
        }
        val texts = legendTexts(FigurePipeline().scene(fig, 800f, 400f))
        assertEquals(setOf("Revenue", "Cost", "Profit", "Loss"), texts.toSet(), "$texts")
        assertEquals(texts.size, texts.toSet().size, "each series once")
    }

    private fun lineColors(scene: Scene, i: Int) = scene.layers.filter { it.id == "panel-$i/marks" }.flatMap { it.items }
        .filterIsInstance<io.github.yuroyami.kiteplot.scene.PolylineBatch>().map { it.stroke.color }

    @Test
    fun aSeriesNameHasOneColorInTheWholeFigure() {
        val pts = listOf(1.0 to 1.0, 2.0 to 2.0)
        val fig = figure(1, 2) {
            panel(0, 0) { line(pts, x = { it.first }, y = { it.second }) { name = "Revenue" }; line(pts, x = { it.first }, y = { it.second * 2 }) { name = "Cost" } }
            panel(0, 1) { line(pts, x = { it.first }, y = { it.second }) { name = "Profit" }; line(pts, x = { it.first }, y = { it.second * 3 }) { name = "Revenue" } }
        }
        val scene = FigurePipeline().scene(fig, 800f, 400f)
        val left = lineColors(scene, 0)
        val right = lineColors(scene, 1)
        assertEquals(3, (left + right).distinct().size, "three names, three colors")
        assertEquals(left[0], right[1], "Revenue keeps its color in both panels")
    }

    @Test
    fun aZoomMovesThePanelsThatShareTheAxis() {
        val pipeline = FigurePipeline()
        val fig = quad(Share.Column)
        val full = pipeline.frame(fig, 800f, 600f)
        val zoomed = full.reduce(FigureView.Initial, 0, PlotAction.ZoomAt(4.0))
        assertEquals(setOf(0, 2), zoomed.panels, "only the panels of the first column zoom")
        assertEquals(zoomed[0].x, zoomed[2].x)
        assertEquals(null, zoomed[2].y, "y is not shared")
        val near = pipeline.frame(fig, 800f, 600f, view = zoomed)
        assertEquals(1, pipeline.buildRuns, "a zoom does not read the data again")
        assertNotEquals(xLabels(full.scene, 2), xLabels(near.scene, 2))
        assertEquals(xLabels(full.scene, 3), xLabels(near.scene, 3), "the other column stays")
        assertEquals(zoomed, near.view)
        val reset = near.reduce(zoomed, 2, PlotAction.Reset)
        assertEquals(null, reset[0].x, "a reset ends the zoom of the shared axis")
        assertEquals(zoomed[0].y, reset[0].y, "the other panel keeps the zoom of its own axis")
        assertEquals(FigureView.Initial, zoomed.unzoomed())
        assertEquals(zoomed, full.reduce(zoomed, 9, PlotAction.Reset), "an unknown panel changes nothing")
    }

    @Test
    fun sharedYAxesStayTheSameInAZoomOfX() {
        val pipeline = FigurePipeline()
        val fig = facetWrap(listOf(1.0 to 1.0, 2.0 to 9.0, 3.0 to 2.0, 4.0 to 40.0), by = { it.second > 5 }) { part -> point(part, x = { it.first }, y = { it.second }) }
        fun yLabels(scene: Scene) = scene.layers.filter { it.id == "panel-0/axes" || it.id == "panel-0/text" }.flatMap { it.items }
            .filterIsInstance<TextRun>().filter { it.align == TextAnchor.Horizontal.End }.map { it.text }
        val full = pipeline.frame(fig, 800f, 300f)
        val near = pipeline.frame(fig, 800f, 300f, view = full.reduce(FigureView.Initial, 0, PlotAction.ZoomAt(3.0, 0.0), ViewRules(axes = ZoomAxes.X)))
        assertTrue(yLabels(full.scene).size > 1)
        assertEquals(yLabels(full.scene), yLabels(near.scene), "the first panel keeps the y axis of the second one")
    }

    @Test
    fun panelsWithDifferentKindsOfXZoomAlone() {
        val fig = figure(2, 1) {
            shareX = Share.Column
            panel(0, 0) { bar(listOf("a" to 1.0, "b" to 2.0), x = { it.first }, y = { it.second }) }
            panel(1, 0) { point(listOf(1.0, 2.0), x = { it }, y = { it }) }
        }
        assertEquals(setOf(0), FigurePipeline().frame(fig, 400f, 400f).reduce(FigureView.Initial, 0, PlotAction.ZoomAt(2.0)).panels)
    }

    @Test
    fun aBrushFindsTheMarksOfItsPanelOnly() {
        val frame = FigurePipeline().frame(withInset(), 800f, 400f)
        val right = frame.panels[2]
        assertEquals(2, frame.panelAt(right.left + 5, right.top + 5))
        assertEquals(null, frame.panelAt(-1f, 5f))
        assertEquals(setOf("right"), frame.marksIn(2, right).map { it.series }.toSet())
        assertEquals(3, frame.marksIn(2, right).size)
        val outline = floatArrayOf(right.left, right.top, right.right, right.top, right.right, right.bottom, right.left, right.bottom)
        assertEquals(frame.marksIn(2, right), frame.marksInside(2, outline))
        assertEquals(emptySet(), frame.marksIn(1, right))
    }

    @Test
    fun aPairPlotNamesItsVariables() {
        val rows = List(30) { doubleArrayOf(it.toDouble(), (it * 7 % 30).toDouble(), 100.0 * it) }
        val fig = pairPlot(rows, listOf("Bill", "Wing", "Mass").mapIndexed { i, name -> Variable(name) { it[i] } })
        val texts = FigurePipeline().scene(fig, 640f, 400f).layers.flatMap { it.items }.filterIsInstance<TextRun>().map { it.text }
        for (name in listOf("Bill", "Wing", "Mass")) assertEquals(2, texts.count { it == name }, "$name stands under its column and beside its row")
    }
}
