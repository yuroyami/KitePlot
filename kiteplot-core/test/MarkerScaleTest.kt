/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot

import io.github.yuroyami.kiteplot.interact.PlotView
import io.github.yuroyami.kiteplot.pipeline.PlotPipeline
import io.github.yuroyami.kiteplot.pipeline.toScene
import io.github.yuroyami.kiteplot.scene.MarkerShape
import io.github.yuroyami.kiteplot.scene.PointBatch
import io.github.yuroyami.kiteplot.scene.Scene
import io.github.yuroyami.kiteplot.scene.SemanticAnchor
import io.github.yuroyami.kiteplot.scene.TextRun
import io.github.yuroyami.kiteplot.theme.Theme
import kotlin.math.PI
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

@OptIn(ExperimentalKitePlotApi::class)
class MarkerScaleTest {
    private class P(val x: Double, val y: Double, val kind: String, val size: Double)

    private val rows = List(12) { P(it.toDouble(), it % 5.0, "abc"[it % 3].toString(), it * 10.0) }

    private fun CartesianScope.dots(style: PointScope<P>.() -> Unit) = point(rows, x = { it.x }, y = { it.y }, style = style)
    private fun scene(spec: PlotSpec, view: PlotView = PlotView()): Scene = PlotPipeline().frame(spec, 500f, 400f, view = view).scene
    private fun Scene.dots(layer: String) = layers.filter { it.id == layer }.flatMap { it.items }.filterIsInstance<PointBatch>()
    private fun Scene.legendTexts() = layers.first { it.id == "legend" }.items.filterIsInstance<TextRun>().map { it.text }

    @Test
    fun eachCategoryGetsAShapeAndALegendEntry() {
        val s = scene(plot { dots { shapeBy { it.kind } } })
        assertEquals(Theme.KiteLight.shapes.take(3), s.dots("marks").map { it.shape })
        assertEquals(listOf(4, 4, 4), s.dots("marks").map { it.count })
        assertEquals(1, s.dots("marks").flatMap { it.fills.toList() }.distinct().size, "the shape does not change the color")
        assertEquals(listOf("a", "b", "c"), s.legendTexts())
        assertEquals(Theme.KiteLight.shapes.take(3), s.dots("legend").map { it.shape })
    }

    @Test
    fun colorsAndShapesOfTheSameCategoriesShareTheirLegend() {
        val s = scene(plot { dots { colorBy { it.kind }; shapeBy { it.kind } } })
        assertEquals(listOf("a", "b", "c"), s.legendTexts())
        assertEquals(s.dots("marks").map { it.shape to it.fills[0] }, s.dots("legend").map { it.shape to it.fills[0] })
        val other = scene(plot { dots { colorBy { it.kind }; shapeBy { if (it.x < 6) "early" else "late" } } })
        assertEquals(listOf("a", "b", "c", "early", "late"), other.legendTexts())
    }

    @Test
    fun aHiddenShapeLevelHidesItsPoints() {
        val s = scene(plot { dots { shapeBy { it.kind } } }, PlotView(hidden = setOf("b")))
        assertEquals(8, s.dots("marks").sumOf { it.count })
    }

    @Test
    fun theSizeLegendHasTheSizesOfThePoints() {
        val s = scene(plot { dots { sizeBy { it.size } } })
        val texts = s.legendTexts()
        assertTrue(texts.size in 2..5 && "50" in texts, "$texts")
        val drawn = s.dots("marks").single().sizes[5]
        assertEquals(drawn, s.dots("legend")[texts.indexOf("50")].sizes[0], 1e-4f, "the sixth row has the value 50")
        assertTrue(s.layers.flatMap { it.items }.none { it is SemanticAnchor && it.role == "legend" }, "a size is no series to hide")
        assertTrue(PlotPipeline().frame(plot { dots { sizeBy { it.size } } }, 500f, 400f).legend.isEmpty())
    }

    @Test
    fun aLayerOutsideOfTheLegendHidesItsShapesSizesAndCategories() {
        fun texts(style: PointScope<P>.() -> Unit) = scene(plot { dots(style) }).layers.filter { it.id == "legend" }.flatMap { it.items }.filterIsInstance<TextRun>().map { it.text }
        assertEquals(emptyList(), texts { sizeBy { it.size }; showInLegend = false })
        assertEquals(emptyList(), texts { shapeBy { it.kind }; showInLegend = false })
        assertEquals(emptyList(), texts { colorBy { it.kind }; showInLegend = false })
        // Another layer with the same scale keeps the entries.
        val both = scene(plot { dots { colorBy { it.kind }; showInLegend = false }; dots { colorBy { it.kind } } })
        assertEquals(listOf("a", "b", "c"), both.legendTexts())
    }

    @Test
    fun barsWithoutANameKeepTheirCategoriesInTheLegend() {
        val kinds = listOf("low", "high")
        fun spec(inLegend: Boolean) = plot { bar(kinds, x = { it }, y = { it.length }) { colorBy { it }; showInLegend = inLegend } }
        assertEquals(kinds, scene(spec(true)).legendTexts())
        assertEquals(emptyList(), PlotPipeline().frame(spec(false), 500f, 400f).legend)
    }

    @Test
    fun theAreaOfAPointGrowsEvenlyAcrossLayers() {
        fun area(d: Float) = PI * d * d / 4
        val s = scene(plot {
            point(listOf(0.0, 1.0), x = { it }, y = { it }) { sizeBy { it } }
            point(listOf(0.5, 2.0), x = { it }, y = { it }) { sizeBy { it } }
        })
        val (first, second) = s.dots("marks").map { it.sizes }
        assertEquals((area(first[0]) + area(first[1])) / 2, area(second[0]), 1e-2, "half way between 0 and 1")
        assertEquals((area(first[0]) + area(second[1])) / 2, area(first[1]), 1e-2, "half way between 0 and 2")
    }

    @Test
    fun thePanelsOfAFigureShareShapes() {
        val f = facetWrap(rows, by = { if (it.x < 6) "one" else "two" }) { part -> point(part.filter { p -> p.kind != "a" || p.x < 6 }, x = { it.x }, y = { it.y }) { shapeBy { it.kind } } }
        val s = f.toScene(700f, 400f)
        val second = s.layers.filter { it.id.startsWith("panel-1/") && it.id.endsWith("marks") }.flatMap { it.items }.filterIsInstance<PointBatch>()
        assertEquals(Theme.KiteLight.shapes.slice(1..2), second.map { it.shape }, "b and c keep their shapes with no a")
    }

    @Test
    fun aPointSaysItsSizeAndShape() {
        val words = PlotPipeline().frame(plot { dots { name = "Cities"; shapeBy { it.kind }; sizeBy { it.size } } }, 500f, 400f).scene
            .layers.flatMap { it.items }.filterIsInstance<SemanticAnchor>().first { it.role == "point" }.label
        assertTrue("a" in words && "size 0" in words, words)
    }

    @Test
    fun shapeByWithAStatThatMakesRowsIsAClearError() {
        val more = Stat("more") { _, _ -> StatResult(doubleArrayOf(1.0), doubleArrayOf(1.0)) }
        val e = assertFailsWith<PlotSpecException> { scene(plot { dots { shapeBy { it.kind }; stat(more) } }) }
        assertTrue("shapeBy" in e.message!!)
        assertEquals(MarkerShape.Circle, scene(plot { dots { } }).dots("marks").single().shape)
    }

    @Test
    fun theSizeLegendShowsRoundValuesForAnyRange() {
        fun texts(from: Double, to: Double): List<String> =
            scene(plot { point(listOf(from, to), x = { it }, y = { it }) { sizeBy { it } } }).legendTexts()
        for ((from, to) in listOf(2.32e-7 to 96.3, 0.0 to 110.0, 3.01 to 3.07, -40.0 to 7.0, 1200.0 to 98_000.0)) {
            val t = texts(from, to)
            assertTrue(t.size in 2..6 && t.all { it.length <= 7 }, "$from to $to: $t")
        }
    }
}
