/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.compose

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.dp
import io.github.yuroyami.kiteplot.bar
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
    fun thePointerOfOnePlotIsKnownToAll() = show { s ->
        onNodeWithTag("first").performMouseInput { moveTo(Offset(width * 0.6f, height * 0.4f)) }
        waitForIdle()
        assertNotNull(s.link.hoveredX)
        onNodeWithTag("first").performMouseInput { exit(Offset(-5f, -5f)) }
        waitForIdle()
        assertNull(s.link.hoveredX)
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
