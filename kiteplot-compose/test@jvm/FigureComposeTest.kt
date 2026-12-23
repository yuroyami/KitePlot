/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.compose

import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.dp
import io.github.yuroyami.kiteplot.ExperimentalKitePlotApi
import io.github.yuroyami.kiteplot.color.PlotColor
import io.github.yuroyami.kiteplot.facetWrap
import io.github.yuroyami.kiteplot.math
import io.github.yuroyami.kiteplot.pipeline.FigurePipeline
import io.github.yuroyami.kiteplot.plot
import io.github.yuroyami.kiteplot.point
import io.github.yuroyami.kiteplot.theme.Theme
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class, ExperimentalKitePlotApi::class)
class FigureComposeTest {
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
