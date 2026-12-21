/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.compose

import androidx.compose.foundation.layout.size
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.dp
import io.github.yuroyami.kiteplot.ExperimentalKitePlotApi
import io.github.yuroyami.kiteplot.PlotSpec
import io.github.yuroyami.kiteplot.color.PlotColor
import io.github.yuroyami.kiteplot.line
import io.github.yuroyami.kiteplot.plot
import io.github.yuroyami.kiteplot.point
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class, ExperimentalKitePlotApi::class)
class PlotTest {
    private val xs = (0..20).map { it.toDouble() }

    private fun lines(): PlotSpec = plot {
        line(xs, x = { it }, y = { it * 2 }) { name = "Up" }
        line(xs, x = { it }, y = { 40 - it }) { name = "Down" }
    }

    @Test
    fun aPlotDrawsAndReadsItsSummary() = runComposeUiTest {
        setContent { Plot(lines(), Modifier.size(300.dp, 200.dp).testTag("plot"), dark = false, animate = false) }
        val node = onNodeWithTag("plot", useUnmergedTree = true)
        val image = node.captureToImage().toPixelMap()
        // Some pixel is neither white nor the background: the lines are drawn.
        var colored = 0
        for (y in 0 until image.height step 2) for (x in 0 until image.width step 2) {
            val c = image[x, y]
            if (c.red < 0.9f || c.green < 0.9f || c.blue < 0.9f) colored++
        }
        assertTrue(colored > 50, "only $colored colored pixels")
        val described = onAllDescriptions()
        assertTrue(described.any { "Up" in it && "Down" in it }, "descriptions: $described")
    }

    private fun androidx.compose.ui.test.ComposeUiTest.onAllDescriptions(): List<String> =
        onNodeWithTag("plot", useUnmergedTree = true).fetchSemanticsNode().let { root ->
            buildList {
                fun walk(n: androidx.compose.ui.semantics.SemanticsNode) {
                    n.config.getOrNull(SemanticsProperties.ContentDescription)?.let { addAll(it) }
                    n.children.forEach(::walk)
                }
                walk(root)
            }
        }

    @Test
    fun aDragPansAndADoubleTapResets() = runComposeUiTest {
        val state = PlotState()
        setContent { Plot(lines(), Modifier.size(300.dp, 200.dp).testTag("plot"), state = state, animate = false) }
        // The full view can not pan past the data, so zoom in first.
        state.dispatch(io.github.yuroyami.kiteplot.interact.PlotAction.ZoomAt(2.0))
        val start = state.view.viewport.xStart
        onNodeWithTag("plot").performTouchInput { swipe(center, center + Offset(80f, 0f), 200) }
        waitForIdle()
        // Content follows the finger: a drag to the right shows lower x.
        assertTrue(state.view.viewport.xStart < start, "viewport ${state.view.viewport}, started at $start")
        onNodeWithTag("plot").performTouchInput { doubleClick(center) }
        waitForIdle()
        assertTrue(state.view.viewport.isFullX && state.view.viewport.isFullY, "viewport ${state.view.viewport}")
    }

    @Test
    fun theMouseWheelZoomsIn() = runComposeUiTest {
        val state = PlotState()
        setContent { Plot(lines(), Modifier.size(300.dp, 200.dp).testTag("plot"), state = state, animate = false) }
        onNodeWithTag("plot").performMouseInput { scroll(-3f) }
        waitForIdle()
        assertTrue(state.view.viewport.xSpan < 1.0, "viewport ${state.view.viewport}")
    }

    @Test
    fun aTapShowsTheNearestMark() = runComposeUiTest {
        val state = PlotState()
        val one = plot { point(listOf(5.0), x = { it }, y = { it }) { color(PlotColor.rgb(0x2C29E2)) } }
        setContent { Plot(one, Modifier.size(300.dp, 200.dp).testTag("plot"), state = state, animate = false) }
        onNodeWithTag("plot").performTouchInput { click(center) }
        // A single tap waits for the double tap timeout before it counts.
        mainClock.advanceTimeBy(500)
        waitForIdle()
        assertEquals(1, state.hits.size, "hits ${state.hits}")
        assertEquals(state.hits.first().key, state.view.hover)
    }

    @Test
    fun aTapOnALegendEntryHidesItsSeries() = runComposeUiTest {
        val state = PlotState()
        setContent { Plot(lines(), Modifier.size(400.dp, 240.dp).testTag("plot"), state = state, animate = false) }
        waitForIdle()
        // The legend sits right of the panel. Its first entry is "Up".
        val tag = onNodeWithTag("plot")
        val bounds = tag.fetchSemanticsNode().size
        var hidden = false
        // Scan down the right edge for the legend entry: the plot knows where it is, the test does not.
        for (yDp in 4..120 step 4) {
            tag.performTouchInput { click(Offset(width - 60.dp.toPx(), yDp.dp.toPx())) }
            waitForIdle()
            if (state.view.hidden.isNotEmpty()) { hidden = true; break }
            mainClock.advanceTimeBy(400)
        }
        assertTrue(hidden, "no legend entry found, size $bounds, view ${state.view}")
        assertTrue(state.view.hidden.single() in setOf("Up", "Down"))
    }

    @Test
    fun aNewSpecAnimates() = runComposeUiTest {
        var spec by mutableStateOf(lines())
        mainClock.autoAdvance = false
        setContent { Plot(spec, Modifier.size(300.dp, 200.dp).testTag("plot")) }
        mainClock.advanceTimeBy(500)
        val before = onNodeWithTag("plot").captureToImage().toPixelMap()
        spec = plot { line(xs, x = { it }, y = { 40 - it * 2 }) { name = "Up" } }
        mainClock.advanceTimeByFrame()
        mainClock.advanceTimeBy(100)
        val middle = onNodeWithTag("plot").captureToImage().toPixelMap()
        mainClock.advanceTimeBy(600)
        val after = onNodeWithTag("plot").captureToImage().toPixelMap()
        assertNotEquals(diff(before, after), 0, "the new spec draws")
        assertTrue(diff(middle, after) > 0 && diff(middle, before) > 0, "the middle frame differs from both ends")
    }

    private fun diff(a: androidx.compose.ui.graphics.PixelMap, b: androidx.compose.ui.graphics.PixelMap): Int {
        var n = 0
        for (y in 0 until a.height) for (x in 0 until a.width) if (a[x, y] != b[x, y]) n++
        return n
    }

    @Test
    fun aVerticalDragInTheFullViewScrollsTheParent() = runComposeUiTest {
        val state = PlotState()
        val scroll = androidx.compose.foundation.ScrollState(0)
        setContent {
            androidx.compose.foundation.layout.Column(Modifier.size(300.dp, 300.dp).verticalScroll(scroll)) {
                Plot(lines(), Modifier.size(300.dp, 200.dp).testTag("plot"), state = state, animate = false)
                androidx.compose.foundation.layout.Spacer(Modifier.size(300.dp, 600.dp))
            }
        }
        onNodeWithTag("plot").performTouchInput { swipe(center, center - Offset(0f, 150f), 200) }
        waitForIdle()
        assertTrue(scroll.value > 0, "the column did not scroll")
        assertTrue(state.view.viewport.isFullY, "viewport ${state.view.viewport}")
    }
}
