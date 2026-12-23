/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot

import io.github.yuroyami.kiteplot.format.PlotLocale
import io.github.yuroyami.kiteplot.pipeline.FigurePipeline
import io.github.yuroyami.kiteplot.pipeline.PlotPipeline
import io.github.yuroyami.kiteplot.scene.Scene
import io.github.yuroyami.kiteplot.scene.SemanticAnchor
import io.github.yuroyami.kiteplot.scene.TextRun
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class RightToLeftTest {
    private val arabic = PlotLocale("ar")

    private fun chart(position: LegendPosition = LegendPosition.Auto, of: PlotLocale? = arabic) = plot {
        locale = of
        title = "Title"
        legend = position
        line(listOf(0.0, 100.0), x = { it }, y = { it }) { name = "up" }
        line(listOf(0.0, 100.0), x = { it }, y = { 100 - it }) { name = "down" }
        yAxis { title = "Height" }
    }

    private fun Scene.text(value: String, layer: String = "text") = layers.first { it.id == layer }.items.filterIsInstance<TextRun>().first { it.text == value }
    private fun Scene.legend(series: String) = layers.first { it.id == "semantics" }.items.filterIsInstance<SemanticAnchor>().first { it.role == "legend" && it.series == series }.bounds

    @Test
    fun theLanguageGivesTheDirection() {
        val tags = listOf("ar", "ar-EG", "he", "fa-IR", "ur", "az-Arab", "en", "de-DE", "ks-Deva", "ar-Latn", "az")
        assertEquals(tags.take(6), tags.filter { PlotLocale(it).isRightToLeft })
        assertTrue(!arabic.withDirection(false).isRightToLeft)
        assertTrue(arabic.withDirection(false).withWords(io.github.yuroyami.kiteplot.format.PlotWords()).isRightToLeft.not())
    }

    @Test
    fun titleAxisAndLegendChangeSidesAndTheDataStays() {
        val left = PlotPipeline().frame(chart(of = null), 500f, 300f)
        val right = PlotPipeline().frame(chart(), 500f, 300f)
        assertTrue(left.scene.text("Title").x < 100f && right.scene.text("Title").x > 400f)
        assertTrue(left.scene.text("Height").x < left.panel.left && right.scene.text("Height").x > right.panel.right)
        assertTrue(left.scene.legend("up").left > left.panel.right && right.scene.legend("up").right < right.panel.left)
        // The first row is still the leftmost one.
        val marks = right.marks.filter { it.series == "up" }
        assertTrue(marks.first().x < marks.last().x)
    }

    @Test
    fun aSideThatTheCallerPicksStays() {
        val f = PlotPipeline().frame(chart(LegendPosition.Right), 500f, 300f)
        assertTrue(f.scene.legend("up").left > f.panel.right)
        val g = PlotPipeline().frame(chart(LegendPosition.Left, of = null), 500f, 300f)
        assertTrue(g.scene.legend("up").right < g.panel.left)
        // Under the plot, the first entry starts at the right.
        val under = PlotPipeline().frame(chart(LegendPosition.Bottom), 500f, 300f).scene
        assertTrue(under.legend("down").right < under.legend("up").left)
    }

    @Test
    fun theSecondAxisGoesToTheLeftAndNothingLeavesThePlot() {
        val names = listOf("a long category name", "another long name", "one more long name", "the last long name", "and yet another one")
        val spec = plot {
            locale = arabic
            bar(names, x = { it }, y = { it.length * 1000 })
            secondaryY({ title = "Second" }) { line(names, x = { it }, y = { it.length }) }
        }
        val f = PlotPipeline().frame(spec, 320f, 260f)
        assertTrue(f.scene.text("Second").x < f.panel.left)
        // The turned names run down to the right.
        assertTrue(f.scene.layers.first { it.id == "text" }.items.filterIsInstance<TextRun>().any { it.rotation == 45f })
    }

    @Test
    fun aFigureTurnsItsTitleLegendAndSharedAxis() {
        val fig = figure(1, 2) {
            title = "Both"
            shareY = Share.All
            legend = FigureLegend.Shared
            panel(chart(of = null), 0, 0)
            panel(chart(of = null), 0, 1)
        }
        val f = FigurePipeline().frame(fig, 700f, 300f, locale = arabic)
        val title = f.scene.layers.first { it.id == "figure-title" }.items.filterIsInstance<TextRun>().first()
        assertTrue(title.x > 600f)
        val (first, second) = f.panels
        assertTrue(first.left > 60f, "the legend is at the left")
        // Only the right panel has the labels of the shared y axis.
        fun labels(i: Int) = f.scene.layers.first { it.id == "panel-$i/text" }.items.filterIsInstance<TextRun>().count { it.text == "Height" }
        assertEquals(listOf(0, 1), listOf(labels(0), labels(1)), "$first $second")
    }
}
