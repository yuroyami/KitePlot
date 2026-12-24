/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot

import io.github.yuroyami.kiteplot.interact.DrawingPoint
import io.github.yuroyami.kiteplot.interact.DrawingTool
import io.github.yuroyami.kiteplot.interact.FigureView
import io.github.yuroyami.kiteplot.interact.PlotAction
import io.github.yuroyami.kiteplot.interact.PlotDrawing
import io.github.yuroyami.kiteplot.interact.PlotView
import io.github.yuroyami.kiteplot.interact.ViewRange
import io.github.yuroyami.kiteplot.pipeline.FigurePipeline
import io.github.yuroyami.kiteplot.pipeline.PlotFrame
import io.github.yuroyami.kiteplot.pipeline.PlotPipeline
import io.github.yuroyami.kiteplot.scene.PolylineBatch
import io.github.yuroyami.kiteplot.scene.Scene
import io.github.yuroyami.kiteplot.scene.TextRun
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

@OptIn(ExperimentalKitePlotApi::class)
class DrawingTest {
    private fun line(more: CartesianScope.() -> Unit = {}): PlotSpec =
        plot { line(listOf(0.0, 10.0), x = { it }, y = { it * 10 }); xAxis { limits(0.0, 10.0) }; yAxis { limits(0.0, 100.0) }; more() }

    private fun frame(spec: PlotSpec, view: PlotView = PlotView.Initial): PlotFrame = PlotPipeline().frame(spec, 400f, 300f, view = view)

    private fun PlotFrame.at(x: Double, y: Double): Pair<Float, Float> = (panel.left + (x * panel.width).toFloat()) to (panel.bottom - (y * panel.height).toFloat())

    private fun PlotAction?.drawings(): List<PlotDrawing> = assertIs<PlotAction.SetDrawings>(this).drawings

    private fun Scene.lines(): List<FloatArray> = layers.filter { it.id.endsWith("drawings") }.flatMap { it.items }.filterIsInstance<PolylineBatch>().map { it.points }
    private fun Scene.texts(): List<String> = layers.filter { it.id.endsWith("drawings") }.flatMap { it.items }.filterIsInstance<TextRun>().map { it.text }

    private fun near(want: DrawingPoint, got: DrawingPoint) = assertTrue(abs(want.x - got.x) < 1e-3 && abs(want.y - got.y) < 1e-2, "$got is not $want")

    @Test
    fun aDragDrawsATrendLineAtTheValuesUnderIt() {
        val f = frame(line())
        val (x0, y0) = f.at(0.2, 0.3)
        val (x1, y1) = f.at(0.8, 0.9)
        val drag = assertNotNull(f.drawingDrag(DrawingTool.TrendLine, x0, y0))
        val drawn = assertIs<PlotDrawing.TrendLine>(drag.moveTo(x1, y1).drawings().single())
        near(DrawingPoint(2.0, 30.0), drawn.from)
        near(DrawingPoint(8.0, 90.0), drawn.to)
        // A drag out of the plot ends at its edge, and nothing starts out there.
        near(DrawingPoint(10.0, 100.0), (drag.moveTo(9999f, -9999f).drawings().single() as PlotDrawing.TrendLine).to)
        assertNull(f.drawingDrag(DrawingTool.TrendLine, 1f, 1f))
        assertNull(drag.tap(), "a tap is too short for a line")
        assertEquals(emptyList(), drag.cancel().drawings())
    }

    @Test
    fun aDrawingStaysOnItsValuesWhenThePlotZooms() {
        val view = PlotView(drawings = listOf(PlotDrawing.TrendLine(DrawingPoint(2.0, 20.0), DrawingPoint(8.0, 80.0))))
        val full = frame(line(), view)
        val zoomed = frame(line(), view.zoomedTo(ViewRange(2.0, 8.0), ViewRange(20.0, 80.0)))
        for ((f, ends) in listOf(full to (0.2 to 0.8), zoomed to (0.0 to 1.0))) {
            val (x0, y0) = f.at(ends.first, ends.first)
            val (x1, y1) = f.at(ends.second, ends.second)
            for ((want, got) in listOf(x0, y0, x1, y1).zip(f.scene.lines().single().toList())) assertEquals(want, got, 0.01f)
        }
        assertEquals(4, full.drawingHandles().size)
    }

    @Test
    fun aDrawingMovesByItsEndsAndByItsLine() {
        val view = PlotView(drawings = listOf(PlotDrawing.HorizontalLine(DrawingPoint(1.0, 95.0)), PlotDrawing.TrendLine(DrawingPoint(2.0, 20.0), DrawingPoint(8.0, 80.0))))
        val f = frame(line(), view)
        fun drag(from: Pair<Double, Double>, to: Pair<Double, Double>): List<PlotDrawing> {
            val (x0, y0) = f.at(from.first, from.second)
            val (x1, y1) = f.at(to.first, to.second)
            return f.drawingDrag(DrawingTool.Fibonacci, x0, y0)!!.moveTo(x1, y1).drawings()
        }
        val end = drag(0.8 to 0.8, 0.9 to 0.4)[1] as PlotDrawing.TrendLine
        near(DrawingPoint(2.0, 20.0), end.from)
        near(DrawingPoint(9.0, 40.0), end.to)
        val whole = drag(0.5 to 0.5, 0.6 to 0.4)[1] as PlotDrawing.TrendLine
        near(DrawingPoint(3.0, 10.0), whole.from)
        near(DrawingPoint(9.0, 70.0), whole.to)
        assertEquals(50.0, (drag(0.6 to 0.95, 0.6 to 0.5)[0] as PlotDrawing.HorizontalLine).at.y, 0.01)
        assertEquals(3, drag(0.1 to 0.7, 0.3 to 0.6).size, "far from both, a new drawing starts")
    }

    @Test
    fun aTapPlacesALevelAndTheEraserTakesADrawingAway() {
        val f = frame(line())
        val (x, y) = f.at(0.5, 0.25)
        val level = f.drawingDrag(DrawingTool.HorizontalLine, x, y)!!.tap().drawings()
        assertEquals(25.0, (level.single() as PlotDrawing.HorizontalLine).at.y, 0.01)
        val drawn = frame(line(), PlotView(drawings = level + PlotDrawing.HorizontalLine(DrawingPoint(0.0, 75.0))))
        assertEquals(listOf("25", "75"), drawn.scene.texts())
        val eraser = drawn.drawingDrag(DrawingTool.Eraser, x, y)!!
        assertNull(eraser.moveTo(x + 30, y))
        assertEquals(75.0, (eraser.tap().drawings().single() as PlotDrawing.HorizontalLine).at.y)
        val (fx, fy) = f.at(0.5, 0.5)
        assertNull(drawn.drawingDrag(DrawingTool.Eraser, fx, fy)!!.tap())
    }

    @Test
    fun fibonacciLevelsRunFromTheEndOfTheMoveToItsStart() {
        val d = PlotDrawing.Fibonacci(DrawingPoint(2.0, 0.0), DrawingPoint(6.0, 100.0))
        val f = frame(line(), PlotView(drawings = listOf(d)))
        assertEquals(listOf("0%  100", "23.6%  76.4", "38.2%  61.8", "50%  50", "61.8%  38.2", "78.6%  21.4", "100%  0"), f.scene.texts())
        val lines = f.scene.lines()
        assertEquals(7, lines.size)
        for (l in lines) { assertEquals(f.at(0.2, 0.0).first, l[0], 0.01f); assertEquals(f.panel.right, l[2]) }
        assertEquals(f.at(0.0, 0.618).second, lines[2][1], 0.01f)
    }

    @Test
    fun drawingsWorkOnTimeCategoryAndFlippedAxes() {
        val t0 = Instant.parse("2026-03-01T00:00:00Z")
        val time = frame(plot { line(listOf(0, 10), x = { Instant.fromEpochSeconds(t0.epochSeconds + it * 86_400L) }, y = { it }) })
        val names = frame(plot { bar(listOf("a", "b", "c", "d"), x = { it }, y = { 4 }) })
        val flipped = frame(line { flip() })
        for (f in listOf(time, names, flipped)) {
            val (x0, y0) = f.at(0.25, 0.25)
            val (x1, y1) = f.at(0.75, 0.5)
            val drawn = f.drawingDrag(DrawingTool.TrendLine, x0, y0)!!.moveTo(x1, y1).drawings()
            val again = PlotPipeline().frame(f.spec, 400f, 300f, view = PlotView(drawings = drawn)).scene.lines().single()
            for ((want, got) in listOf(x0, y0, x1, y1).zip(again.toList())) assertEquals(want, got, 0.05f)
        }
        val level = frame(line { flip() }, PlotView(drawings = listOf(PlotDrawing.HorizontalLine(DrawingPoint(0.0, 50.0))))).scene.lines().single()
        assertEquals(level[0], level[2], "a level stands upright on a flipped plot")
    }

    @Test
    fun aPolarPlotShowsNoDrawings() {
        val f = frame(polarPlot { line(listOf(0.0, 1.0), x = { it }, y = { it }) }, PlotView(drawings = listOf(PlotDrawing.HorizontalLine(DrawingPoint(0.0, 1.0)))))
        assertEquals(0, f.scene.lines().size)
        assertNull(f.drawingDrag(DrawingTool.TrendLine, 200f, 150f))
    }

    @Test
    fun aPanelOfAFigureHasDrawingsOfItsOwn() {
        val spec = figure(rows = 1, columns = 2) { panel(line(), 0, 0); panel(line(), 0, 1) }
        val pipeline = FigurePipeline()
        val f = pipeline.frame(spec, 800f, 300f)
        val p = f.panels[1]
        val action = f.drawingDrag(1, DrawingTool.HorizontalLine, p.left + 20, (p.top + p.bottom) / 2)!!.tap()!!
        val view = f.reduce(FigureView.Initial, 1, action)
        assertEquals(0, view[0].drawings.size)
        assertEquals(50.0, (view[1].drawings.single() as PlotDrawing.HorizontalLine).at.y, 0.01)
        assertEquals(listOf("50"), pipeline.frame(spec, 800f, 300f, view = view).scene.texts())
        assertNull(f.drawingDrag(0, DrawingTool.HorizontalLine, p.left + 20, p.top + 20), "the other panel")
    }
}
