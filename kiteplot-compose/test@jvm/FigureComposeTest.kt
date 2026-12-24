/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.compose

import io.github.yuroyami.kiteplot.line
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.saveable.SaverScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.isFocusable
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.dp
import io.github.yuroyami.kiteplot.CartesianScope
import io.github.yuroyami.kiteplot.ExperimentalKitePlotApi
import io.github.yuroyami.kiteplot.FigureLegend
import io.github.yuroyami.kiteplot.color.PlotColor
import io.github.yuroyami.kiteplot.facetWrap
import io.github.yuroyami.kiteplot.figure
import io.github.yuroyami.kiteplot.interact.FigureView
import io.github.yuroyami.kiteplot.interact.MarkKey
import io.github.yuroyami.kiteplot.interact.PlotView
import io.github.yuroyami.kiteplot.interact.ViewRange
import io.github.yuroyami.kiteplot.interact.ViewRules
import io.github.yuroyami.kiteplot.interact.ZoomAxes
import io.github.yuroyami.kiteplot.math
import io.github.yuroyami.kiteplot.pipeline.FigurePipeline
import io.github.yuroyami.kiteplot.plot
import io.github.yuroyami.kiteplot.point
import io.github.yuroyami.kiteplot.theme.Theme
import io.github.yuroyami.kiteplot.tile
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class, ExperimentalKitePlotApi::class)
class FigureComposeTest {
    @Test
    fun aLargeFigureReadsItsDataInSlicesAndAppears() = runComposeUiTest {
        val rows = List(30_000) { it.toDouble() }
        setContent { Figure(figure(1, 2) { for (c in 0..1) panel(0, c) { title = "Many"; line(rows, x = { it }, y = { it % 100 }) } }, Modifier.size(300.dp, 200.dp)) }
        waitUntil(timeoutMillis = 10_000) { onAllNodes(hasContentDescription("Many", substring = true)).fetchSemanticsNodes().isNotEmpty() }
    }

    @Test
    fun aFigureShowsTheMessageOfAWrongSpec() = runComposeUiTest {
        val wrong = figure(1, 1) {
            panel(0, 0) {
                point(listOf(1.0), x = { it }, y = { it })
                point(listOf("a"), x = { it }, y = { 1.0 })
            }
        }
        setContent { CompositionLocalProvider(LocalPlotErrors provides PlotErrors.Show) { Figure(wrong, Modifier.size(300.dp, 200.dp)) } }
        waitForIdle()
        val message = kotlin.test.assertFailsWith<io.github.yuroyami.kiteplot.PlotSpecException> { FigurePipeline().frame(wrong, 300f, 200f) }.message!!
        onNodeWithText(message).assertExists()
    }

    @Test
    fun onActionOfAFigureNamesThePanel() {
        val state = FigureState()
        val seen = ArrayList<Int>()
        state.onAction = { panel, _ -> seen += panel; null }
        state.dispatch(1, io.github.yuroyami.kiteplot.interact.PlotAction.Reset)
        assertEquals(listOf(1), seen)
    }

    @Test
    fun aFigureDrawsItsPanelsAndReadsTheirSummaries() = runComposeUiTest {
        val rows = listOf("North" to 1.0, "North" to 3.0, "South" to 2.0, "South" to 5.0)
        val fig = facetWrap(rows, by = { it.first }, title = "Rain") { part -> point(part, x = { it.second }, y = { it.second }) { size(8f) } }
        setContent { Figure(fig, Modifier.size(400.dp, 200.dp).testTag("figure"), dark = false) }
        val node = onNodeWithTag("figure", useUnmergedTree = true)
        val image = node.captureToImage().toPixelMap()
        var colored = 0
        for (y in 0 until image.height step 2) for (x in 0 until image.width step 2) {
            val c = image[x, y]
            if (c.red < 0.9f || c.green < 0.9f || c.blue < 0.9f) colored++
        }
        assertTrue(colored > 50, "only $colored colored pixels")
        val text = node.fetchSemanticsNode().config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().joinToString()
        assertTrue("Rain" in text && "North" in text && "South" in text, "description: $text")
    }

    @Test
    fun aFigureTakesTheThemeOfTheApp() = runComposeUiTest {
        val paper = Theme.KiteLight.copy(background = PlotColor.rgb(0x204060))
        val fig = facetWrap(listOf(1.0, 2.0), by = { it > 1 }) { part -> point(part, x = { it }, y = { it }) }
        setContent { CompositionLocalProvider(LocalPlotTheme provides paper) { Figure(fig, Modifier.size(300.dp, 200.dp).testTag("figure"), dark = false) } }
        assertEquals(Color(0xFF204060), onNodeWithTag("figure", useUnmergedTree = true).captureToImage().toPixelMap()[1, 1])
    }

    @Test
    fun theMouseAndATapShowTheMarkOfTheirPanel() = runComposeUiTest {
        val fig = facetWrap(listOf(1.0, 2.0), by = { it > 1 }) { part -> point(part, x = { it }, y = { it }) { name = "level" } }
        setContent {
            Figure(fig, Modifier.size(400.dp, 200.dp).testTag("figure"), dark = false, tooltip = { hits ->
                BasicText(hits.joinToString { it.text }, Modifier.testTag("tip"))
            })
        }
        val frame = FigurePipeline().frame(fig, 400f, 200f)
        val node = onNodeWithTag("figure")
        onNodeWithTag("tip").assertDoesNotExist()
        // Both panels hold one mark. The mouse goes to a corner of the right one, where no mark is near.
        val area = frame.panels[1]
        node.performMouseInput { moveTo(Offset(area.right - 2, area.bottom - 2)) }
        onNodeWithTag("tip").assertDoesNotExist()
        val spot = generateSequence(area.left) { it + 5 }.takeWhile { it < area.right }.flatMap { x ->
            generateSequence(area.top) { it + 5 }.takeWhile { it < area.bottom }.map { Offset(x, it) }
        }.first { frame.nearest(it.x, it.y, 4f) != null }
        node.performMouseInput { moveTo(spot) }
        onNodeWithTag("tip").assertTextEquals("level: 2, 2")
        node.performMouseInput { exit() }
        onNodeWithTag("tip").assertDoesNotExist()
        node.performTouchInput { click(spot) }
        onNodeWithTag("tip").assertTextEquals("level: 2, 2")
    }

    @Test
    fun theWheelZoomsThePanelsOfOneAxisAndADoubleClickEndsIt() = runComposeUiTest {
        val rows = listOf(1.0 to "a", 5.0 to "a", 2.0 to "b", 6.0 to "b")
        val fig = facetWrap(rows, by = { it.second }) { part -> point(part, x = { it.first }, y = { it.first }) }
        val state = FigureState(rules = ViewRules(axes = ZoomAxes.X))
        setContent { Figure(fig, Modifier.size(400.dp, 200.dp).testTag("figure"), state, dark = false) }
        val area = FigurePipeline().frame(fig, 400f, 200f).panels[1]
        val middle = Offset((area.left + area.right) / 2, (area.top + area.bottom) / 2)
        val node = onNodeWithTag("figure")
        node.performMouseInput { moveTo(middle); scroll(-3f) }
        waitForIdle()
        assertTrue(state.view[1].isZoomed)
        assertEquals(state.view[1].x, state.view[0].x, "both panels share x")
        node.performMouseInput { doubleClick(middle) }
        waitForIdle()
        assertEquals(FigureView.Initial, state.view)
    }

    @Test
    fun aBrushSelectsInThePanelWhereItStarts() = runComposeUiTest {
        val fig = facetWrap(listOf(1.0, 2.0), by = { it > 1 }) { part -> point(part, x = { it }, y = { it }) { name = "level" } }
        val state = FigureState()
        setContent { Figure(fig, Modifier.size(400.dp, 200.dp).testTag("figure"), state, dark = false, brush = BrushMode.Select) }
        val area = FigurePipeline().frame(fig, 400f, 200f).panels[1]
        onNodeWithTag("figure").performTouchInput {
            down(Offset(area.left + 3, area.top + 3))
            advanceEventTime(1000)
            moveTo(Offset(area.right - 20, area.bottom - 20))
            moveTo(Offset(area.right - 3, area.bottom - 3))
            up()
        }
        waitForIdle()
        assertEquals(1, state.view[1].selection.size)
        assertEquals(setOf(1), state.view.panels)
    }

    @Test
    fun theTooltipOfALargeMarkStaysAtThePointer() = runComposeUiTest {
        class Cell(val x: Int, val y: Int)
        val cells = List(4) { Cell(it % 2, it / 2) }
        // Each view shows a corner of the first cell, so its middle is far out of view.
        val view = PlotView(ViewRange(0.40, 0.45), ViewRange(0.40, 0.45))
        fun CartesianScope.cells() = tile(cells, x = { it.x }, y = { it.y }, value = { it.x + it.y })
        setContent {
            Column {
                Plot(plot { cells() }, Modifier.size(400.dp, 200.dp).testTag("plot"), PlotState(view), dark = false, animate = false, tooltip = {
                    BasicText("tip", Modifier.testTag("tip"))
                })
                Figure(figure(1, 1) { panel(0, 0) { cells() } }, Modifier.size(400.dp, 200.dp).testTag("figure"), FigureState(FigureView.Initial.with(0, view)), dark = false, tooltip = {
                    BasicText("tip", Modifier.testTag("tip"))
                })
            }
        }
        for ((name, top) in listOf("plot" to 0f, "figure" to 200f)) {
            onNodeWithTag(name).performMouseInput { moveTo(Offset(200f, 100f)) }
            val tip = onNodeWithTag("tip").fetchSemanticsNode().positionInWindow
            assertTrue((tip - Offset(200f, top + 100f)).getDistance() < 40f, "$name: the tooltip is at $tip")
            onNodeWithTag(name).performMouseInput { exit() }
        }
    }

    @Test
    fun theKeysMoveThroughThePanels() = runComposeUiTest {
        val fig = facetWrap(listOf(1.0 to "a", 2.0 to "a", 3.0 to "b", 4.0 to "b"), by = { it.second }) { part ->
            point(part, x = { it.first }, y = { it.first }) { name = "level" }
        }
        val state = FigureState(rules = ViewRules(axes = ZoomAxes.Y))
        setContent {
            Figure(fig, Modifier.size(400.dp, 200.dp).testTag("figure"), state, dark = false, tooltip = { hits ->
                BasicText(hits.joinToString { it.text }, Modifier.testTag("tip"))
            })
        }
        onNode(isFocusable()).requestFocus()
        fun press(key: Key) {
            onNode(isFocusable()).performKeyInput { pressKey(key) }
            waitForIdle()
        }
        fun tip(text: String) = onNodeWithTag("tip").assertTextEquals(text)
        press(Key.DirectionRight)
        tip("level: 1, 1")
        onNodeWithContentDescription("a: level: 1, 1, 1 of 2").assertExists("the first mark names its panel")
        press(Key.DirectionRight)
        tip("level: 2, 2")
        press(Key.DirectionDown)
        tip("level: 3, 3")
        onNodeWithContentDescription("b: level: 3, 3, 1 of 2").assertExists("a new panel is named")
        press(Key.Enter)
        assertEquals(setOf(1), state.view.panels, "the selection belongs to the second panel")
        tip("level: 3, 3")
        press(Key.DirectionUp)
        tip("level: 1, 1")
        // The first Escape ends the focus and the selection, also when that is in another panel. The next one ends the zoom.
        press(Key.Plus)
        assertTrue(state.view[0].isZoomed)
        press(Key.DirectionRight)
        press(Key.Escape)
        onNodeWithTag("tip").assertDoesNotExist()
        assertEquals(0, state.view[1].selection.size)
        assertTrue(state.view[0].isZoomed)
        press(Key.Escape)
        assertEquals(FigureView.Initial, state.view)
    }

    @Test
    fun aClickOnTheLegendHidesTheSeriesInEachPanel() = runComposeUiTest {
        class Row(val x: Double, val kind: String, val side: String)
        val rows = List(12) { Row(it.toDouble(), if (it % 2 == 0) "even" else "odd", if (it < 6) "l" else "r") }
        val fig = facetWrap(rows, by = { it.side }) { part -> point(part, x = { it.x }, y = { it.x }) { colorBy { it.kind } } }
        val state = FigureState()
        setContent { Figure(fig, Modifier.size(400.dp, 200.dp).testTag("figure"), state, dark = false) }
        waitForIdle()
        val frame = state.frame!!
        val entry = (0..400 step 3).firstNotNullOf { x -> (0..200 step 3).firstOrNull { frame.legendAt(x.toFloat(), it.toFloat()) == "odd" }?.let { Offset(x + 2f, it + 2f) } }
        fun hidden() = listOf(state.view[0].hidden, state.view[1].hidden)
        onNodeWithTag("figure").performTouchInput { click(entry) }
        waitForIdle()
        assertEquals(listOf(setOf("odd"), setOf("odd")), hidden())
        onNodeWithTag("figure").performTouchInput { click(entry) }
        waitForIdle()
        assertEquals(listOf(emptySet(), emptySet()), hidden())
        onNodeWithTag("figure").performTouchInput { longClick(entry) }
        waitForIdle()
        assertEquals(listOf(setOf("even"), setOf("even")), hidden())
        onNodeWithTag("figure").performMouseInput { moveTo(entry) }
        waitForIdle()
        assertEquals("odd", state.view[1].highlighted)
        val actions = onNodeWithTag("figure").fetchSemanticsNode().config[SemanticsActions.CustomActions].map { it.label }
        assertEquals(listOf("Reset view", "Show even", "Show only even", "Hide odd", "Show only odd"), actions)
    }

    @Test
    fun aLegendOfAPanelActsOnItsPanel() = runComposeUiTest {
        class Row(val x: Double, val kind: String)
        val rows = List(12) { Row(it.toDouble(), if (it % 2 == 0) "even" else "odd") }
        val fig = figure(1, 2) {
            legend = FigureLegend.PerPanel
            for (c in 0..1) panel(0, c) { subtitle = "P$c"; point(rows, x = { it.x }, y = { it.x }) { colorBy { it.kind } } }
        }
        val state = FigureState()
        setContent { Figure(fig, Modifier.size(500.dp, 200.dp).testTag("figure"), state, dark = false) }
        waitForIdle()
        val frame = state.frame!!
        fun entry(panel: Int) = (0..500 step 3).firstNotNullOf { x ->
            (0..200 step 3).firstOrNull { frame.legendAt(x.toFloat(), it.toFloat()) == "odd" && frame.panelAt(x.toFloat(), it.toFloat()) == panel }?.let { Offset(x + 2f, it + 2f) }
        }
        val node = onNodeWithTag("figure")
        node.performTouchInput { click(entry(1)) }
        waitForIdle()
        assertEquals(setOf(1), state.view.panels)
        assertEquals(setOf("odd"), state.view[1].hidden)
        node.performTouchInput { click(entry(1)) }
        // The highlight moves from one legend to the other, and leaves nothing behind.
        node.performMouseInput { moveTo(entry(0)) }
        waitForIdle()
        assertEquals(listOf("odd", null), listOf(state.view[0].highlighted, state.view[1].highlighted))
        node.performMouseInput { moveTo(entry(1)) }
        waitForIdle()
        assertEquals(listOf(null, "odd"), listOf(state.view[0].highlighted, state.view[1].highlighted))
        val actions = node.fetchSemanticsNode().config[SemanticsActions.CustomActions]
        actions.first { it.label == "Show only even in P0" }.action()
        waitForIdle()
        assertEquals(setOf("odd"), state.view[0].hidden)
        assertEquals(emptySet(), state.view[1].hidden)
    }

    @Test
    fun theStateOfAFigureSurvivesASave() {
        val view = FigureView.Initial.with(1, PlotView(ViewRange(1.0, 2.0), null, setOf(MarkKey("a", "3")))).with(4, PlotView(y = ViewRange(0.0, 5.0)))
        val saver = FigureState.saver()
        val saved = with(saver) { SaverScope { true }.save(FigureState(view)) }!!
        assertEquals(view, saver.restore(saved)!!.view)
    }

    @Test
    fun aMathTitleDrawsAndReadsAsPlainText() = runComposeUiTest {
        val spec = plot {
            title = math("E = mc^2")
            point(listOf(1.0 to 1.0, 2.0 to 4.0), x = { it.first }, y = { it.second })
        }
        setContent { Plot(spec, Modifier.size(300.dp, 200.dp).testTag("plot"), dark = false, animate = false) }
        val root = onNodeWithTag("plot", useUnmergedTree = true).fetchSemanticsNode()
        val texts = buildList {
            fun walk(n: androidx.compose.ui.semantics.SemanticsNode) {
                n.config.getOrNull(SemanticsProperties.ContentDescription)?.let { addAll(it) }
                n.children.forEach(::walk)
            }
            walk(root)
        }
        assertTrue(texts.any { "E=mc^2" in it }, "descriptions: $texts")
        assertTrue(texts.none { '\uE000' in it }, "no math marker reaches a reader")
    }
}
