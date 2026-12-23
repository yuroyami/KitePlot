/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.compose

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.dp
import io.github.yuroyami.kiteplot.bar
import io.github.yuroyami.kiteplot.histogram
import io.github.yuroyami.kiteplot.interact.MarkKey
import io.github.yuroyami.kiteplot.interact.PlotAction
import io.github.yuroyami.kiteplot.interact.ViewRange
import io.github.yuroyami.kiteplot.line
import io.github.yuroyami.kiteplot.plot
import io.github.yuroyami.kiteplot.point
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

@OptIn(ExperimentalTestApi::class)
class PlotLinkTest {
    private class Row(val id: String, val v: Double)

    private val rows = List(10) { Row("r$it", it.toDouble()) }
    private val lines = plot { line(rows, x = { it.v }, y = { it.v }) { name = "Line"; key { it.id } } }
    private val dots = plot { point(rows, x = { it.v }, y = { 9 - it.v }) { name = "Dots"; key { it.id } } }
    private val bars = plot { bar(rows, x = { it.id }, y = { it.v }) { name = "Bars"; key { it.id } } }

    private class Shown(val link: PlotLink, val first: PlotState, val second: PlotState)

    private fun show(block: androidx.compose.ui.test.ComposeUiTest.(Shown) -> Unit) = runComposeUiTest {
        var shown: Shown? = null
        setContent {
            val link = rememberPlotLink()
            val first = rememberLinkedPlotState(link)
            val second = rememberLinkedPlotState(link)
            shown = Shown(link, first, second)
            Column {
                Plot(lines, Modifier.size(300.dp, 150.dp).testTag("first"), first, animate = false)
                Plot(dots, Modifier.size(300.dp, 150.dp).testTag("second"), second, animate = false)
                Plot(bars, Modifier.size(300.dp, 150.dp).testTag("third"), rememberLinkedPlotState(link, x = false), animate = false)
            }
        }
        waitForIdle()
        block(shown!!)
    }

    @Test
    fun aZoomInOnePlotZoomsTheOther() = show { s ->
        s.first.zoomTo(x = ViewRange(2.0, 6.0))
        waitForIdle()
        assertEquals(ViewRange(2.0, 6.0), s.second.view.x)
        s.second.dispatch(PlotAction.PanBy(-0.25, 0.0))
        waitForIdle()
        val x = assertNotNull(s.first.view.x)
        assertEquals(3.0, x.start, 1e-6)
        assertEquals(7.0, x.end, 1e-6)
        assertNull(s.first.view.y)
        s.first.dispatch(PlotAction.Reset)
        assertNull(s.second.view.x)
    }

    @Test
    fun aSelectionCoversTheSameRowsInEachPlot() = show { s ->
        s.second.select(setOf(MarkKey("Dots", "r3"), MarkKey("Dots", "r4")))
        waitForIdle()
        assertEquals(setOf("r3", "r4"), s.link.selection)
        assertEquals(setOf("r3", "r4"), s.first.view.selection.map { it.id }.toSet())
        s.first.dispatch(PlotAction.ClearSelection)
        assertEquals(emptySet(), s.second.view.selection)
    }

    @Test
    fun aBarOfAHistogramSelectsTheRowsInItInEachPlot() = runComposeUiTest {
        val values = listOf(9.0, 1.0, 5.0, 1.5)
        val bars = plot { histogram(values, x = { it }) { name = "Bars"; edges(listOf(0.0, 2.0, 6.0, 10.0)) } }
        val dots = plot { point(values, x = { it }, y = { it }) { name = "Dots" } }
        val link = PlotLink()
        fun state() = PlotState(io.github.yuroyami.kiteplot.interact.PlotView.Initial, io.github.yuroyami.kiteplot.interact.ViewRules.Default, LinkedParts(link, x = false, y = false, hover = false, selection = true))
        val first = state()
        val second = state()
        setContent {
            Column {
                Plot(bars, Modifier.size(300.dp, 150.dp), first, animate = false)
                Plot(dots, Modifier.size(300.dp, 150.dp), second, animate = false)
            }
        }
        waitForIdle()
        // The first bar holds 1.0 and 1.5, which are the rows 1 and 3.
        first.select(setOf(MarkKey("Bars", 0)))
        assertEquals(setOf("1", "3"), link.selection)
        assertEquals(setOf("1", "3"), second.view.selection.map { it.id }.toSet())
    }

    @Test
    fun thePointerOfOnePlotIsKnownToAll() = show { s ->
        onNodeWithTag("first").performMouseInput { moveTo(Offset(width * 0.6f, height * 0.4f)) }
        waitForIdle()
        assertNotNull(s.link.hoveredX)
        onNodeWithTag("first").performMouseInput { exit(Offset(-5f, -5f)) }
        waitForIdle()
        assertNull(s.link.hoveredX)
    }

    @Test
    fun isolateShowsOneSeriesAndThenAllAgain() = runComposeUiTest {
        val state = PlotState()
        val readout = PlotReadout()
        val spec = plot { for (k in 1..3) line(rows, x = { it.v }, y = { it.v * k }) { name = "S$k" } }
        setContent {
            Column {
                Plot(spec, Modifier.size(300.dp, 150.dp).testTag("plot"), state, readout, animate = false)
                PlotLegend(state, readout)
            }
        }
        waitForIdle()
        onNodeWithText("S2").performTouchInput { longClick() }
        waitForIdle()
        assertEquals(setOf("S1", "S3"), state.view.hidden)
        onNodeWithText("S2").performTouchInput { longClick() }
        waitForIdle()
        assertEquals(emptySet(), state.view.hidden)
        // The legend that the plot draws itself does the same.
        val entry = assertNotNull(legendPoint(readout, "S3"))
        onNodeWithTag("plot").performTouchInput { longClick(entry * density) }
        waitForIdle()
        assertEquals(setOf("S1", "S2"), state.view.hidden)
        onNodeWithTag("plot").performMouseInput { moveTo(entry * density) }
        waitForIdle()
        assertEquals("S3", state.view.highlighted)
        onNodeWithTag("plot").performMouseInput { moveTo(Offset(40f, 40f)) }
        waitForIdle()
        assertNull(state.view.highlighted)
    }

    // A point on the legend entry of [series], in dp.
    private fun legendPoint(readout: PlotReadout, series: String): Offset? {
        val frame = readout.host?.frame ?: return null
        for (y in 0 until 150 step 3) for (x in 0 until 300 step 3) if (frame.legendAt(x.toFloat(), y.toFloat()) == series) return Offset(x + 2f, y + 2f)
        return null
    }

    @Test
    fun theSelectionBoxCanGrowMoveAndGoAway() = runComposeUiTest {
        val state = PlotState()
        val readout = PlotReadout()
        setContent { Plot(dots, Modifier.size(300.dp, 150.dp).testTag("plot"), state, readout, animate = false, brush = BrushMode.Select) }
        waitForIdle()
        val marks = readout.host!!.frame!!.marks
        fun at(k: Int) = Offset(marks[k].x, marks[k].y) * readout.host!!.density
        val pad = Offset(12f, 12f)
        val first = Rect(at(0), at(0)).inflate(8f)
        onNodeWithTag("plot").performTouchInput {
            down(first.topLeft)
            advanceEventTime(viewConfiguration.longPressTimeoutMillis + 100)
            moveTo(first.center)
            moveTo(first.bottomRight)
            up()
        }
        waitForIdle()
        assertEquals(setOf(marks[0].key), state.view.selection)
        val box = assertNotNull(readout.host!!.selectionBox)
        // The corner towards the second mark, without a long press.
        val up = at(1).y < at(0).y
        val corner = if (up) box.topRight else box.bottomRight
        onNodeWithTag("plot").performTouchInput { swipe(corner, Offset(at(1).x + pad.x, at(1).y + if (up) -pad.y else pad.y), 200) }
        waitForIdle()
        assertEquals(setOf(marks[0].key, marks[1].key), state.view.selection)
        assertNotNull(readout.host!!.selectionBox)
        state.select(setOf(marks[1].key))
        waitForIdle()
        assertNull(readout.host!!.selectionBox)
    }

    @Test
    fun aGripMovesTheRightSides() {
        val box = Rect(100f, 100f, 200f, 180f)
        val area = Rect(0f, 0f, 300f, 300f)
        assertNull(box.gripAt(Offset(80f, 140f), 10f))
        assertEquals(Grip.Whole, box.gripAt(Offset(150f, 140f), 10f))
        assertEquals(Grip(left = true, top = true, right = false, bottom = false), box.gripAt(Offset(95f, 105f), 10f))
        assertEquals(Rect(100f, 100f, 230f, 180f), box.dragged(box.gripAt(Offset(204f, 140f), 10f)!!, Offset(30f, 50f), area))
        // Past the other side, and past the end of the plot.
        assertEquals(Rect(200f, 100f, 300f, 180f), box.dragged(box.gripAt(Offset(100f, 140f), 10f)!!, Offset(900f, 0f), area))
        assertEquals(Rect(200f, 0f, 300f, 80f), box.dragged(Grip.Whole, Offset(900f, -900f), area))
    }

    @Test
    fun aLassoSelectsTheMarksInside() = runComposeUiTest {
        val state = PlotState()
        setContent { Plot(dots, Modifier.size(300.dp, 150.dp).testTag("plot"), state, animate = false, brush = BrushMode.Lasso) }
        waitForIdle()
        onNodeWithTag("plot").performTouchInput {
            down(Offset(1f, 1f))
            advanceEventTime(viewConfiguration.longPressTimeoutMillis + 100)
            for (p in listOf(Offset(width - 1f, 1f), Offset(width - 1f, height - 1f), Offset(1f, height - 1f))) moveTo(p)
            up()
        }
        waitForIdle()
        assertEquals(rows.map { it.id }.toSet(), state.view.selection.map { it.id }.toSet())
    }

    @Test
    fun aPlotKeepsWhatItDoesNotShare() {
        val link = PlotLink()
        val state = PlotState(io.github.yuroyami.kiteplot.interact.PlotView.Initial, io.github.yuroyami.kiteplot.interact.ViewRules.Default, LinkedParts(link, x = false, y = true, hover = false, selection = false))
        state.zoomTo(ViewRange(1.0, 2.0), ViewRange(3.0, 4.0))
        state.select(setOf(MarkKey("a", "b")))
        assertNull(link.x)
        assertEquals(ViewRange(3.0, 4.0), link.y)
        assertEquals(emptySet(), link.selection)
        assertEquals(setOf(MarkKey("a", "b")), state.view.selection)
        link.y = null
        assertEquals(ViewRange(1.0, 2.0), state.view.x)
        assertNull(state.view.y)
    }
}
