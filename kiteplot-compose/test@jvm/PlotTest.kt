/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.compose

import androidx.compose.ui.test.pinch
import io.github.yuroyami.kiteplot.interact.PlotDrawing
import io.github.yuroyami.kiteplot.interact.DrawingTool
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.getValue
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.dp
import io.github.yuroyami.kiteplot.ExperimentalKitePlotApi
import io.github.yuroyami.kiteplot.PlotSpec
import io.github.yuroyami.kiteplot.bar
import io.github.yuroyami.kiteplot.color.PlotColor
import io.github.yuroyami.kiteplot.interact.MarkKey
import io.github.yuroyami.kiteplot.interact.PlotAction
import io.github.yuroyami.kiteplot.interact.PlotView
import io.github.yuroyami.kiteplot.interact.ViewRange
import io.github.yuroyami.kiteplot.line
import io.github.yuroyami.kiteplot.plot
import io.github.yuroyami.kiteplot.point
import io.github.yuroyami.kiteplot.stream
import kotlin.math.sin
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

    @Test
    fun neighborMeshTrianglesOfOneColorLeaveNoSeam() = runComposeUiTest {
        val blue = io.github.yuroyami.kiteplot.color.PlotColor.rgb(0x2C29E2)
        // Two triangles that turn opposite ways share the diagonal of a square.
        val mesh = io.github.yuroyami.kiteplot.scene.TriangleMesh(
            floatArrayOf(10f, 10f, 40f, 10f, 40f, 40f, 10f, 10f, 10f, 40f, 40f, 40f), IntArray(6) { blue.argb },
        )
        val scene = io.github.yuroyami.kiteplot.scene.Scene(50f, 50f, listOf(io.github.yuroyami.kiteplot.scene.Layer("mesh", listOf(mesh))))
        setContent {
            val measurer = androidx.compose.ui.text.rememberTextMeasurer()
            androidx.compose.foundation.Canvas(Modifier.size(50.dp).testTag("mesh")) { drawScene(scene, measurer) }
        }
        val image = onNodeWithTag("mesh").captureToImage().toPixelMap()
        val inside = image[image.width / 2 - 3, image.height / 2 + 3]
        // Along the shared diagonal, every pixel has the same color as the inside.
        for (k in image.width * 12 / 50 until image.width * 38 / 50) assertEquals(inside, image[k, k], "pixel $k, $k")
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
        waitForIdle()
        // The full view can not pan past the data, so zoom in first.
        state.dispatch(io.github.yuroyami.kiteplot.interact.PlotAction.ZoomAt(2.0))
        val start = state.view.x!!.start
        onNodeWithTag("plot").performTouchInput { swipe(center, center + Offset(80f, 0f), 200) }
        waitForIdle()
        // Content follows the finger: a drag to the right shows lower x.
        assertTrue(state.view.x!!.start < start, "${state.view}, started at $start")
        onNodeWithTag("plot").performTouchInput { doubleClick(center) }
        waitForIdle()
        assertTrue(!state.view.isZoomed, "${state.view}")
    }

    @Test
    fun theMouseWheelZoomsIn() = runComposeUiTest {
        val state = PlotState()
        setContent { Plot(lines(), Modifier.size(300.dp, 200.dp).testTag("plot"), state = state, animate = false) }
        onNodeWithTag("plot").performMouseInput { scroll(-3f) }
        waitForIdle()
        assertTrue(state.view.x != null, "${state.view}")
    }

    @Test
    fun aTapShowsTheNearestMark() = runComposeUiTest {
        val state = PlotState()
        val readout = PlotReadout()
        val one = plot { point(listOf(5.0), x = { it }, y = { it }) { color(PlotColor.rgb(0x2C29E2)) } }
        setContent { Plot(one, Modifier.size(300.dp, 200.dp).testTag("plot"), state = state, readout = readout, animate = false) }
        onNodeWithTag("plot").performTouchInput { click(center) }
        waitForIdle()
        assertEquals(1, readout.hits.size, "hits ${readout.hits}")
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

    @Test
    fun staggeredBarsMoveOneAfterAnotherForUpTo600Millis() = runComposeUiTest {
        fun bars(up: Boolean) = plot {
            bar((0..9).toList(), x = { "b$it" }, y = { if (up) 9.0 else 2.0 })
            yAxis { limits(0.0, 10.0) }
        }
        var spec by mutableStateOf(bars(false))
        val state = PlotState()
        mainClock.autoAdvance = false
        setContent { Plot(spec, Modifier.size(300.dp, 200.dp).testTag("plot"), state = state, stagger = true) }
        mainClock.advanceTimeBy(500)
        spec = bars(true)
        mainClock.advanceTimeByFrame()
        mainClock.advanceTimeBy(300)
        fun heights(): List<Float> {
            onNodeWithTag("plot").captureToImage()
            return state.frame!!.markBounds.map { it.height }
        }
        val middle = heights()
        assertTrue(middle.first() > middle.last() * 2, "$middle")
        mainClock.advanceTimeBy(350)
        assertEquals(1, heights().distinct().size)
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
        assertTrue(!state.view.isZoomed, "${state.view}")
    }

    @Test
    fun eachVisibleMarkIsAScreenReaderItem() = runComposeUiTest {
        val three = plot { point(listOf(1.0, 2.0, 3.0), x = { it }, y = { it }) { name = "dots" } }
        setContent { Plot(three, Modifier.size(300.dp, 200.dp).testTag("plot"), animate = false) }
        waitForIdle()
        val items = onAllDescriptions().filter { it.startsWith("dots") || "dots" in it }
        assertTrue(items.size >= 3, "items: ${onAllDescriptions()}")
    }

    @Test
    fun anEmptySpecShowsTheEmptyState() = runComposeUiTest {
        val none = plot { point(emptyList<Double>(), x = { it }, y = { it }) }
        setContent { Plot(none, Modifier.size(300.dp, 200.dp).testTag("plot"), animate = false) }
        onNodeWithText("No data").assertExists()
    }

    @Test
    fun theDslFormBuildsAgainWhenAStateItReadsChanges() = runComposeUiTest {
        var top by mutableStateOf(10.0)
        val state = PlotState()
        setContent {
            Plot(Modifier.size(300.dp, 200.dp).testTag("plot"), state = state, animate = false) {
                val t = top
                line(xs, x = { it }, y = { it / 20 * t }) { name = "Up" }
            }
        }
        waitForIdle()
        val before = onNodeWithTag("plot").captureToImage().toPixelMap()
        top = 1000.0
        waitForIdle()
        val after = onNodeWithTag("plot").captureToImage().toPixelMap()
        assertTrue(diff(before, after) > 0, "the plot did not change")
    }

    @Test
    fun aSavedStateComesBackWithItsZoom() {
        val state = PlotState()
        state.zoomTo(x = ViewRange(2.0, 6.0))
        state.hide("Down")
        state.select(setOf(MarkKey("Up", 3)))
        val saver = PlotState.saver()
        val saved = with(saver) { androidx.compose.runtime.saveable.SaverScope { true }.save(state) }!!
        val back = saver.restore(saved)!!
        assertEquals(PlotView(ViewRange(2.0, 6.0), null, setOf(MarkKey("Up", 3)), setOf("Down")), back.view)
    }

    @Test
    fun animateToEndsAtTheTarget() = runComposeUiTest {
        val state = PlotState()
        val target = ViewRange(5.0, 15.0)
        setContent {
            Plot(lines(), Modifier.size(300.dp, 200.dp), state = state, animate = false)
            androidx.compose.runtime.LaunchedEffect(Unit) { state.animateTo(x = target) }
        }
        mainClock.advanceTimeBy(1000)
        waitForIdle()
        assertEquals(PlotView(x = target), state.view)
    }

    @Test
    fun theArrowKeysMoveBetweenMarksAndAnnounceThem() = runComposeUiTest {
        val state = PlotState()
        val readout = PlotReadout()
        setContent { Plot(lines(), Modifier.size(300.dp, 200.dp).testTag("plot"), state = state, readout = readout, animate = false) }
        val node = onNodeWithTag("plot")
        node.performClick()
        waitForIdle()
        onNode(androidx.compose.ui.test.isFocusable()).requestFocus()
        onNode(androidx.compose.ui.test.isFocusable()).performKeyInput { pressKey(Key.DirectionRight) }
        waitForIdle()
        val first = readout.focusedMark
        assertTrue(first != null && first.id == "0", "focused $first")
        onNode(androidx.compose.ui.test.isFocusable()).performKeyInput { pressKey(Key.DirectionRight) }
        waitForIdle()
        assertTrue(readout.focusedMark!!.id == "1", "focused ${readout.focusedMark}")
        assertTrue(onAllDescriptions().any { "2 of 21" in it }, "descriptions ${onAllDescriptions()}")
        onNode(androidx.compose.ui.test.isFocusable()).performKeyInput { pressKey(Key.MoveEnd) }
        waitForIdle()
        assertTrue(readout.focusedMark!!.id == "20", "focused ${readout.focusedMark}")
        val series = readout.focusedMark!!.series
        onNode(androidx.compose.ui.test.isFocusable()).performKeyInput { pressKey(Key.DirectionDown) }
        waitForIdle()
        assertNotEquals(series, readout.focusedMark!!.series)
        onNode(androidx.compose.ui.test.isFocusable()).performKeyInput { pressKey(Key.Enter) }
        waitForIdle()
        assertEquals(setOf(readout.focusedMark!!), state.view.selection)
        onNode(androidx.compose.ui.test.isFocusable()).performKeyInput { pressKey(Key.Escape) }
        waitForIdle()
        assertEquals(null, readout.focusedMark)
        assertTrue(state.view.selection.isEmpty())
    }

    @Test
    fun sharedXShowsOneMarkPerSeries() = runComposeUiTest {
        val state = PlotState()
        val readout = PlotReadout()
        setContent { Plot(lines(), Modifier.size(300.dp, 200.dp).testTag("plot"), state = state, readout = readout, animate = false, hover = HoverMode.SharedX) }
        onNodeWithTag("plot").performTouchInput { click(center) }
        mainClock.advanceTimeBy(500)
        waitForIdle()
        assertEquals(setOf("Up", "Down"), readout.hits.map { it.series }.toSet())
    }

    @Test
    fun aHoverDoesNotRecomposeTheCaller() = runComposeUiTest {
        var compositions = 0
        val state = PlotState()
        setContent {
            compositions++
            Plot(lines(), Modifier.size(300.dp, 200.dp).testTag("plot"), state = state, animate = false, tooltip = null)
        }
        waitForIdle()
        val before = compositions
        onNodeWithTag("plot").performMouseInput { moveTo(center); moveTo(center + Offset(20f, 0f)); moveTo(center + Offset(40f, 5f)) }
        waitForIdle()
        assertEquals(before, compositions)
    }

    private fun longPressDrag(to: Offset): androidx.compose.ui.test.TouchInjectionScope.() -> Unit = {
        down(center)
        advanceEventTime(1000)
        moveTo(center + to)
        advanceEventTime(100)
        up()
    }

    @Test
    fun aBrushAfterALongPressZoomsToTheBox() = runComposeUiTest {
        val state = PlotState()
        setContent { Plot(lines(), Modifier.size(300.dp, 200.dp).testTag("plot"), state = state, animate = false) }
        onNodeWithTag("plot").performTouchInput(longPressDrag(Offset(80f, 60f)))
        waitForIdle()
        assertTrue(state.view.x != null && state.view.y != null, "${state.view}")
    }

    @Test
    fun aSelectBrushSelectsTheMarksInTheBox() = runComposeUiTest {
        val state = PlotState()
        setContent { Plot(lines(), Modifier.size(300.dp, 200.dp).testTag("plot"), state = state, animate = false, brush = BrushMode.Select) }
        onNodeWithTag("plot").performTouchInput(longPressDrag(Offset(-140f, 90f)))
        waitForIdle()
        assertTrue(state.view.selection.isNotEmpty(), "selection ${state.view.selection}")
        assertTrue(!state.view.isZoomed, "a select brush does not zoom")
    }

    @Test
    fun plotLegendTogglesASeriesAndTheDataTableListsMarks() = runComposeUiTest {
        val state = PlotState()
        val readout = PlotReadout()
        setContent {
            androidx.compose.foundation.layout.Column {
                Plot(lines(), Modifier.size(300.dp, 200.dp), state = state, readout = readout, animate = false)
                PlotLegend(state, readout)
                PlotDataTable(readout, Modifier.size(300.dp, 200.dp))
            }
        }
        waitForIdle()
        onNodeWithText("Down").performClick()
        waitForIdle()
        assertEquals(setOf("Down"), state.view.hidden)
        assertTrue(readout.visibleMarks.isNotEmpty())
        onNodeWithText(readout.visibleMarks.first().text).assertExists()
    }

    @Test
    fun plotsThatShareAStateZoomTogetherAndKeepTheirOwnTooltip() = runComposeUiTest {
        val state = PlotState()
        val first = PlotReadout()
        val second = PlotReadout()
        fun one(name: String, at: Double) = plot { point(listOf(at), x = { it }, y = { it }) { this.name = name } }
        setContent {
            androidx.compose.foundation.layout.Column {
                Plot(one("a", 5.0), Modifier.size(300.dp, 200.dp).testTag("plot"), state = state, readout = first, animate = false)
                Plot(one("b", 9.0), Modifier.size(300.dp, 200.dp), state = state, readout = second, animate = false)
            }
        }
        onNodeWithTag("plot").performTouchInput { click(center) }
        mainClock.advanceTimeBy(500)
        waitForIdle()
        assertEquals(listOf("a"), first.hits.map { it.series })
        assertTrue(second.hits.isEmpty(), "the second plot shows ${second.hits}")
        onNodeWithTag("plot").performMouseInput { scroll(-3f) }
        waitForIdle()
        assertTrue(state.view.isZoomed)
        assertTrue(first.hits.isEmpty(), "a zoom hides the tooltip")
    }

    @Test
    fun withModifierTheWheelDoesNotZoomAlone() = runComposeUiTest {
        val state = PlotState()
        setContent { Plot(lines(), Modifier.size(300.dp, 200.dp).testTag("plot"), state = state, animate = false, wheelZoom = WheelZoom.WithModifier) }
        onNodeWithTag("plot").performMouseInput { scroll(-3f) }
        waitForIdle()
        assertTrue(!state.view.isZoomed, "${state.view}")
    }

    @Test
    fun screenReadersGetResetAndSeriesActions() = runComposeUiTest {
        val state = PlotState()
        setContent { Plot(lines(), Modifier.size(300.dp, 200.dp).testTag("plot"), state = state, animate = false) }
        waitForIdle()
        val labels = onNodeWithTag("plot", useUnmergedTree = true).fetchSemanticsNode().let { root ->
            buildList {
                fun walk(n: androidx.compose.ui.semantics.SemanticsNode) {
                    n.config.getOrNull(androidx.compose.ui.semantics.SemanticsActions.CustomActions)?.let { a -> addAll(a.map { it.label }) }
                    n.children.forEach(::walk)
                }
                walk(root)
            }
        }
        assertTrue("Reset view" in labels && "Hide Up" in labels, "actions $labels")
    }

    @Test
    fun aTapShowsTheTooltipInAPopupAndLoadingHidesTheEmptyState() = runComposeUiTest {
        val state = PlotState()
        val readout = PlotReadout()
        val one = plot { point(listOf(5.0), x = { it }, y = { it }) { name = "one" } }
        setContent {
            androidx.compose.foundation.layout.Column {
                Plot(one, Modifier.size(300.dp, 200.dp).testTag("plot"), state = state, readout = readout, animate = false)
                Plot(plot { point(emptyList<Double>(), x = { it }, y = { it }) }, Modifier.size(300.dp, 200.dp), animate = false, loading = { PlotLoading() })
            }
        }
        onNodeWithTag("plot").performTouchInput { click(center) }
        mainClock.advanceTimeBy(500)
        waitForIdle()
        onNodeWithText(readout.hits.single().text).assertExists()
        onNodeWithText("Loading").assertExists()
        onNodeWithText("No data").assertDoesNotExist()
    }

    // A live plot draws on each frame, so the test moves the clock by hand: it never goes idle.
    @Test
    fun aLivePlotDrawsNewSamplesOnTheNextFrame() = runComposeUiTest {
        val ring = io.github.yuroyami.kiteplot.data.stream.TimeSeriesRing(10_000)
        for (t in 0L until 3_000L) ring.append(t, 0f)
        mainClock.autoAdvance = false
        setContent {
            Plot(plot { stream(ring, window = 1_000) }, Modifier.size(300.dp, 200.dp).testTag("plot"), animate = false)
        }
        mainClock.advanceTimeByFrame()
        mainClock.advanceTimeByFrame()
        val before = onNodeWithTag("plot").captureToImage().toPixelMap()
        for (t in 3_000L until 3_600L) ring.append(t, if (t % 200 < 100) 5f else -5f)
        mainClock.advanceTimeByFrame()
        mainClock.advanceTimeByFrame()
        val after = onNodeWithTag("plot").captureToImage().toPixelMap()
        var changed = 0
        for (x in 0 until before.width step 3) for (y in 0 until before.height step 3) if (before[x, y] != after[x, y]) changed++
        assertTrue(changed > 50, "changed pixels: $changed")
        mainClock.advanceTimeByFrame()
        onNode(hasContentDescription("Live line plot", substring = true)).assertExists()
    }

    @Test
    fun aDragWhilePressedScrubsTheStreamHistoryAndReleaseGoesLive() = runComposeUiTest {
        val ring = io.github.yuroyami.kiteplot.data.stream.TimeSeriesRing(10_000)
        // Low before 2,000 and high after it, with one small dip so the y range has two values.
        for (t in 0L until 3_000L) ring.append(t, if (t < 2_000) -5f else if (t == 2_500L) 4f else 5f)
        mainClock.autoAdvance = false
        setContent {
            Plot(plot { stream(ring, window = 1_000) }, Modifier.size(300.dp, 200.dp).testTag("plot"), animate = false)
        }
        fun frames() = repeat(3) { mainClock.advanceTimeByFrame() }
        fun shot() = onNodeWithTag("plot").captureToImage().toPixelMap()
        fun differ(a: androidx.compose.ui.graphics.PixelMap, b: androidx.compose.ui.graphics.PixelMap): Int {
            var n = 0
            for (x in 0 until a.width step 3) for (y in 0 until a.height step 3) if (a[x, y] != b[x, y]) n++
            return n
        }
        frames()
        val live = shot()
        onNodeWithTag("plot").performTouchInput { down(center) }
        frames()
        assertEquals(0, differ(live, shot()), "a press alone pauses at the newest sample")
        onNodeWithTag("plot").performTouchInput { moveBy(androidx.compose.ui.geometry.Offset(width * 0.9f, 0f)) }
        frames()
        assertTrue(differ(live, shot()) > 50, "the drag shows older samples")
        onNodeWithTag("plot").performTouchInput { up() }
        frames()
        assertEquals(0, differ(live, shot()), "release goes back to live")
    }

    @Test
    fun theTooltipShowsTheNewValueAfterTheDataChanges() = runComposeUiTest {
        fun one(y: Double) = plot { point(listOf(y), x = { 5.0 }, y = { it }) { name = "one" } }
        var spec by mutableStateOf(one(3.0))
        val readout = PlotReadout()
        setContent { Plot(spec, Modifier.size(300.dp, 200.dp).testTag("plot"), readout = readout, animate = false) }
        onNodeWithTag("plot").performTouchInput { click(center) }
        waitForIdle()
        assertTrue("3" in readout.hits.single().text, "${readout.hits}")
        spec = one(8.0)
        waitForIdle()
        assertTrue("8" in readout.hits.single().text, "${readout.hits}")
        spec = plot { point(emptyList<Double>(), x = { it }, y = { it }) }
        waitForIdle()
        assertTrue(readout.hits.isEmpty(), "${readout.hits}")
    }

    @Test
    fun aPlotInAScrollingColumnHasAHeight() = runComposeUiTest {
        setContent {
            androidx.compose.foundation.layout.Column(Modifier.size(300.dp, 300.dp).verticalScroll(androidx.compose.foundation.ScrollState(0))) {
                Plot(lines(), Modifier.testTag("plot"), animate = false)
            }
        }
        waitForIdle()
        val size = onNodeWithTag("plot").fetchSemanticsNode().size
        assertTrue(size.height > 200 && size.width > 200, "the plot is $size")
    }

    @Test
    fun aLargePlotAppearsFromTheBackground() = runComposeUiTest {
        val many = List(30_000) { it.toDouble() }
        val readout = PlotReadout()
        setContent { Plot(plot { title = "Large"; line(many, x = { it }, y = { sin(it / 1000) }) }, Modifier.size(300.dp, 200.dp).testTag("plot"), readout = readout, animate = false) }
        waitUntil(timeoutMillis = 10_000) { readout.host?.frame != null }
        waitForIdle()
        onNode(hasContentDescription("Large", substring = true)).assertExists()
        // The layout ran with the fonts of the screen, not with the guess of the first round.
        val measured = readout.host!!.frame!!.scene.layers.first { it.id == "text" }.items.filterIsInstance<io.github.yuroyami.kiteplot.scene.TextRun>().single { it.text == "Large" }
        assertNotEquals(io.github.yuroyami.kiteplot.text.TextShaper.Monospace.measure("Large", measured.style), measured.metrics)
    }

    /** On the web there is one thread. A large plot then reads its data in slices, and the plot before it stays until it is ready. */
    @Test
    fun aLargePlotWithNoOtherThreadReadsItsDataBetweenFrames() = runComposeUiTest {
        fun large(name: String, n: Int) = List(n) { it.toDouble() }.let { rows -> plot { title = name; line(rows, x = { it }, y = { sin(it / 1000) }) } }
        val readout = PlotReadout()
        var spec by mutableStateOf(plot { title = "Small"; line(listOf(1.0, 2.0), x = { it }, y = { it }) })
        setContent { CompositionLocalProvider(LocalHasBackgroundThreads provides false) { Plot(spec, Modifier.size(300.dp, 200.dp), readout = readout, animate = false) } }
        waitForIdle()
        fun shown() = readout.host!!.frame!!.spec.title.toString()
        assertEquals("Small", shown())
        mainClock.autoAdvance = false
        spec = large("First", 2_000_000)
        mainClock.advanceTimeByFrame()
        mainClock.advanceTimeByFrame()
        assertEquals("Small", shown(), "the old plot stays while the new one is read")
        // The newest spec wins, and the one before it never shows.
        spec = large("Second", 60_000)
        mainClock.autoAdvance = true
        waitUntil(timeoutMillis = 10_000) { shown() != "Small" }
        assertEquals("Second", shown())
        waitForIdle()
        assertEquals("Second", shown())
    }

    @Test
    fun withNoBrushAHeldFingerMovesTheTooltip() = runComposeUiTest {
        val readout = PlotReadout()
        setContent { Plot(lines(), Modifier.size(300.dp, 200.dp).testTag("plot"), readout = readout, animate = false, brush = BrushMode.None, hover = HoverMode.SharedX) }
        onNodeWithTag("plot").performTouchInput { down(center); advanceEventTime(1000); moveBy(Offset(1f, 0f)) }
        waitForIdle()
        val first = readout.hits.map { it.key }
        assertEquals(2, first.size)
        onNodeWithTag("plot").performTouchInput { moveBy(Offset(-80f, 0f)); up() }
        waitForIdle()
        assertNotEquals(first, readout.hits.map { it.key })
    }

    @Test
    fun aDashWithOneLengthDraws() = runComposeUiTest {
        val rows = listOf(1.0 to 1.0, 2.0 to 2.0)
        setContent { Plot(plot { line(rows, x = { it.first }, y = { it.second }) { dash(6f) } }, Modifier.size(300.dp, 200.dp).testTag("plot"), animate = false) }
        waitForIdle()
        onNodeWithTag("plot").captureToImage()
    }

    @Test
    fun aWrongSpecShowsItsMessageWhenTheAppAsksForIt() = runComposeUiTest {
        val rows = listOf(1.0, 2.0)
        val wrong = plot { line(rows, x = { it }, y = { it }); line(rows, x = { "a$it" }, y = { it }) }
        val right = plot { line(rows, x = { it }, y = { it }) }
        var spec by androidx.compose.runtime.mutableStateOf(wrong)
        setContent {
            androidx.compose.runtime.CompositionLocalProvider(LocalPlotErrors provides PlotErrors.Show) {
                Plot(spec, Modifier.size(300.dp, 200.dp).testTag("plot"), animate = false)
            }
        }
        waitForIdle()
        val message = kotlin.test.assertFailsWith<io.github.yuroyami.kiteplot.PlotSpecException> { io.github.yuroyami.kiteplot.pipeline.PlotPipeline().frame(wrong, 300f, 200f) }.message!!
        onNodeWithText(message).assertExists()
        spec = right
        waitForIdle()
        onNodeWithText(message).assertDoesNotExist()
    }

    @Test
    fun onActionSeesAGestureAndCanChangeIt() = runComposeUiTest {
        val state = PlotState()
        val seen = ArrayList<PlotAction>()
        setContent { Plot(lines(), Modifier.size(300.dp, 200.dp).testTag("plot"), state = state, animate = false) }
        waitForIdle()
        state.onAction = { seen += it; null }
        onNodeWithTag("plot").performMouseInput { moveTo(center); scroll(-1f) }
        waitForIdle()
        assertTrue(seen.any { it is PlotAction.ZoomAt }, "$seen")
        assertTrue(!state.view.isZoomed, "null drops the action")
        state.onAction = { if (it is PlotAction.ZoomAt) PlotAction.ZoomToBox(0.0, 0.0, 0.5, 1.0) else it }
        onNodeWithTag("plot").performMouseInput { scroll(-1f) }
        waitForIdle()
        assertEquals(10.0, state.view.x!!.end, 0.7, "the action in its place runs")
    }

    @Test
    fun thePlotAreaMovesOnlyAfterTheGesture() = runComposeUiTest {
        val state = PlotState()
        val spec = plot { line(List(200) { it }, x = { it }, y = { it * 1_000.0 }) }
        setContent { Plot(spec, Modifier.size(300.dp, 200.dp).testTag("plot"), state = state, animate = false) }
        waitForIdle()
        onNodeWithTag("plot").captureToImage()
        val whole = state.frame!!.panel
        // A deep zoom needs longer labels, so the margin grows.
        onNodeWithTag("plot").performMouseInput { moveTo(center); repeat(30) { scroll(-3f) } }
        mainClock.advanceTimeBy(1_000)
        waitForIdle()
        onNodeWithTag("plot").captureToImage()
        val before = state.frame!!.panel
        assertTrue(before.left > whole.left, "the zoom needs longer labels: $whole and $before")
        mainClock.autoAdvance = false
        onNodeWithTag("plot").performMouseInput { repeat(60) { scroll(3f) } }
        mainClock.advanceTimeByFrame()
        onNodeWithTag("plot").captureToImage()
        assertTrue(state.frame!!.panel.left >= before.left - 0.01f, "the area does not grow during the gesture")
        mainClock.advanceTimeBy(1_000)
        mainClock.autoAdvance = true
        waitForIdle()
        onNodeWithTag("plot").captureToImage()
        assertTrue(state.frame!!.panel.left < before.left, "short labels give the room back after it: ${state.frame!!.panel} and $before")
        assertEquals(whole, state.frame!!.panel)
    }

    @Test
    fun aDragWithAToolDrawsAndTwoFingersStillZoom() = runComposeUiTest {
        val state = PlotState()
        state.tool = DrawingTool.TrendLine
        setContent { Plot(lines(), Modifier.size(300.dp, 200.dp).testTag("plot"), state = state, animate = false) }
        val node = onNodeWithTag("plot")
        node.performTouchInput { swipe(center - Offset(60f, 30f), center + Offset(60f, 30f), 200) }
        waitForIdle()
        val drawn = state.view.drawings.single() as PlotDrawing.TrendLine
        assertTrue(drawn.from.x < drawn.to.x && drawn.from.y > drawn.to.y, "$drawn")
        assertTrue(!state.view.isZoomed)
        // A drag from its end moves the end. The other one stays.
        node.performTouchInput { swipe(center + Offset(60f, 30f), center + Offset(60f, -30f), 200) }
        waitForIdle()
        val moved = state.view.drawings.single() as PlotDrawing.TrendLine
        assertEquals(drawn.from, moved.from)
        assertTrue(moved.to.y > drawn.to.y, "$moved")
        node.performTouchInput { pinch(center - Offset(10f, 0f), center - Offset(80f, 0f), center + Offset(10f, 0f), center + Offset(80f, 0f)) }
        waitForIdle()
        assertTrue(state.view.isZoomed)
        assertEquals(1, state.view.drawings.size, "a pinch draws nothing")
        // A saved state has the drawings.
        val saver = PlotState.saver()
        val saved = with(saver) { androidx.compose.runtime.saveable.SaverScope { true }.save(state) }!!
        assertEquals(state.view.drawings, saver.restore(saved)!!.view.drawings)
        state.tool = null
        node.performTouchInput { swipe(center, center + Offset(40f, 0f), 200) }
        waitForIdle()
        assertEquals(1, state.view.drawings.size, "without a tool a drag pans")
    }

    @Test
    fun aTapPlacesALevelAndDeleteTakesItAway() = runComposeUiTest {
        val state = PlotState()
        state.tool = DrawingTool.HorizontalLine
        setContent { Plot(lines(), Modifier.size(300.dp, 200.dp).testTag("plot"), state = state, animate = false) }
        val node = onNodeWithTag("plot")
        node.performTouchInput { click(center) }
        waitForIdle()
        assertTrue(state.view.drawings.single() is PlotDrawing.HorizontalLine)
        onNode(androidx.compose.ui.test.isFocusable()).requestFocus()
        onNode(androidx.compose.ui.test.isFocusable()).performKeyInput { pressKey(Key.Delete) }
        waitForIdle()
        assertEquals(0, state.view.drawings.size)
    }
}
