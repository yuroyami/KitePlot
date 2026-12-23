/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

@file:OptIn(ExperimentalKitePlotApi::class)

package io.github.yuroyami.kiteplot

import io.github.yuroyami.kiteplot.color.PlotColor
import io.github.yuroyami.kiteplot.interact.MarkKey
import io.github.yuroyami.kiteplot.interact.PlotAction
import io.github.yuroyami.kiteplot.interact.PlotView
import io.github.yuroyami.kiteplot.pipeline.PlotPipeline
import io.github.yuroyami.kiteplot.scene.PointBatch
import io.github.yuroyami.kiteplot.scene.PolylineBatch
import io.github.yuroyami.kiteplot.scene.RectBatch
import io.github.yuroyami.kiteplot.scene.SceneItem
import io.github.yuroyami.kiteplot.theme.Theme
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class SelectionTest {
    private class Row(val id: String, val v: Double)

    private val rows = listOf(Row("a", 1.0), Row("b", 2.0), Row("c", 3.0))

    private fun marks(spec: PlotSpec, vararg keys: MarkKey): List<SceneItem> =
        PlotPipeline().frame(spec, 400f, 300f, view = PlotView(selection = keys.toSet())).scene.layers.first { it.id == "marks" }.items

    private fun alphas(fills: List<IntArray>) = fills.flatMap { it.toList() }.map { PlotColor(it).alpha }

    private val points = plot { point(rows, x = { it.v }, y = { it.v }) { name = "P"; key { it.id } } }
    private val bars = plot { bar(rows, x = { it.id }, y = { it.v }) { name = "B"; key { it.id } } }

    @Test
    fun marksOutsideOfTheSelectionFade() {
        fun of(vararg keys: MarkKey) = alphas(marks(points, *keys).filterIsInstance<PointBatch>().map { it.fills })
            // A batch in one color holds it once.
            .let { if (it.size == 1) List(rows.size) { _ -> it[0] } else it }
        val full = of()[0]
        val faint = PlotColor.rgb(0xFF0000).withAlpha(0.25f * full / 255f).alpha
        assertEquals(listOf(full, full, full), of())
        assertEquals(listOf(faint, full, faint), of(MarkKey("P", "b")))
        assertEquals(listOf(faint, faint, faint), of(MarkKey("Other", "b")))
    }

    @Test
    fun aSharedKeySelectsInEachPlot() {
        val key = MarkKey(MarkKey.ANY_SERIES, "c")
        val p = alphas(marks(points, key).filterIsInstance<PointBatch>().map { it.fills })
        val b = alphas(marks(bars, key).filterIsInstance<RectBatch>().map { it.fills })
        assertEquals(listOf(false, false, true), p.map { it == p.max() })
        assertEquals(listOf(false, false, true), b.map { it == b.max() })
    }

    @Test
    fun aLineStaysWhenOneOfItsRowsIsSelected() {
        val spec = plot {
            line(rows, x = { it.v }, y = { it.v }) { name = "One"; key { "1${it.id}" } }
            line(rows, x = { it.v }, y = { -it.v }) { name = "Two"; key { "2${it.id}" } }
        }
        val lines = marks(spec, MarkKey(MarkKey.ANY_SERIES, "1b")).filterIsInstance<PolylineBatch>().map { it.stroke.color.alpha }
        assertEquals(listOf(255, 64), lines)
    }

    @Test
    fun theBarsOfAHistogramHaveKeysOfTheirOwn() {
        val spec = plot { histogram(rows, x = { it.v }) { name = "H" } }
        fun lit(key: MarkKey) = alphas(marks(spec, key).filterIsInstance<RectBatch>().map { it.fills }).count { it > 100 }
        assertEquals(0, lit(MarkKey(MarkKey.ANY_SERIES, "0")))
        assertEquals(1, lit(MarkKey("H", "0")))
    }

    @Test
    fun theThemeSetsHowMuchTheyFade() {
        val spec = plot { theme = Theme.KiteLight.copy(unselectedAlpha = 1f); point(rows, x = { it.v }, y = { it.v }) { name = "P" } }
        assertEquals(1, alphas(marks(spec, MarkKey("P", 0)).filterIsInstance<PointBatch>().map { it.fills }).distinct().size)
    }

    @Test
    fun theHighlightedSeriesStandsOut() {
        val spec = plot { point(rows, x = { it.v }, y = { it.v }) { name = "P"; colorBy { it.id } } }
        val frame = PlotPipeline().frame(spec, 400f, 300f, view = PlotView(highlighted = "b"))
        val seen = alphas(frame.scene.layers.first { it.id == "marks" }.items.filterIsInstance<PointBatch>().map { it.fills })
        assertEquals(listOf(false, true, false), seen.map { it == seen.max() })
    }

    @Test
    fun hideOnlyShowsAllOthers() {
        val view = PlotView(hidden = setOf("a"), selection = setOf(MarkKey("P", "b"))).reduce(PlotAction.HideOnly(setOf("b", "c")))
        assertEquals(setOf("b", "c"), view.hidden)
        assertEquals(setOf(MarkKey("P", "b")), view.selection)
        assertEquals("x", view.reduce(PlotAction.Highlight("x")).reduce(PlotAction.Reset).highlighted)
    }

    @Test
    fun aLassoFindsTheMarksInsideOfItsOutline() {
        val frame = PlotPipeline().frame(points, 400f, 300f)
        val (a, b, c) = frame.marks
        // An outline like the letter L goes around the first and the last point, and leaves out the middle one.
        val outline = floatArrayOf(a.x - 9, a.y + 9, c.x + 9, a.y + 9, c.x + 9, c.y - 9, c.x - 9, c.y - 9, c.x - 9, a.y - 9, a.x - 9, a.y - 9)
        assertEquals(setOf(a.key, c.key), frame.marksInside(outline))
        assertEquals(setOf(a.key, b.key, c.key), frame.marksInside(floatArrayOf(0f, 0f, 400f, 0f, 400f, 300f, 0f, 300f)))
        assertEquals(emptySet(), frame.marksInside(floatArrayOf(0f, 0f, 9f, 9f)))
    }

    @Test
    fun anXValueGoesToItsLineAndBack() {
        val frame = PlotPipeline().frame(points, 400f, 300f)
        val line = assertNotNull(frame.lineAt(2.0))
        assertEquals(line.left, line.right)
        assertEquals(2.0, assertNotNull(frame.xAt(line.left, 100f)), 1e-3)
        assertEquals("2", frame.xText(2.0))
        assertNull(frame.lineAt(99.0))
        assertNull(frame.xAt(1f, 1f))
        assertNull(PlotPipeline().frame(bars, 400f, 300f).let { it.xAt(it.panel.left + 5, it.panel.top + 5) })
    }
}
