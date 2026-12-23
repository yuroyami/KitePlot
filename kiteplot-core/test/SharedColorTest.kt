/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot

import io.github.yuroyami.kiteplot.color.PlotColor
import io.github.yuroyami.kiteplot.pipeline.BuiltPlot
import io.github.yuroyami.kiteplot.pipeline.Builder
import io.github.yuroyami.kiteplot.pipeline.PlotPipeline
import io.github.yuroyami.kiteplot.scene.PolylineBatch
import io.github.yuroyami.kiteplot.theme.Theme
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

class SharedColorTest {
    private val rows = listOf(1.0, 2.0, 3.0)
    private fun build(block: CartesianScope.() -> Unit): BuiltPlot = Builder.build(plot { block() }, Theme.KiteLight)
    private fun BuiltPlot.color(layer: Int, row: Int = 0) = layers[layer].colorOf(row)

    @Test
    fun aLineTakesTheColorOfItsBandButNotItsOpacity() {
        val built = build {
            area(rows, x = { it }, y = { it + 1 }) { yMin { it - 1 }; alpha(0.3f) }
            line(rows, x = { it }, y = { it }) { sharesColor() }
            line(rows, x = { it }, y = { it * 2 })
        }
        assertEquals(built.color(0).withAlpha(1f), built.color(1))
        assertNotEquals(built.color(1), built.color(2), "the next layer takes the next color")
        val alone = build { line(rows, x = { it }, y = { it }); line(rows, x = { it }, y = { it * 2 }) }
        assertEquals(alone.color(1), built.color(2), "a shared color uses up no color of the palette")
    }

    @Test
    fun aGroupKeepsTheColorThatItHasInTheLayerBefore() {
        val built = build {
            point(rows, x = { it }, y = { it }) { colorBy { if (it < 3) "a" else "b" } }
            line(rows, x = { it }, y = { it }) { group { if (it < 3) "a" else "b" }; sharesColor() }
            // Its first group is the second one of the points.
            line(rows.reversed(), x = { it }, y = { it * 2 }) { group { if (it < 3) "a" else "b" }; sharesColor() }
        }
        assertEquals(listOf(built.color(0, 0), built.color(0, 2)).map { it.withAlpha(1f) }, listOf(built.color(1, 0), built.color(1, 2)))
        assertEquals(listOf(built.color(1, 2), built.color(1, 0)), listOf(built.color(2, 0), built.color(2, 2)))
    }

    @Test
    fun aBandHasALineOnBothEdgesAndAPlainAreaOnlyOnTop() {
        fun lines(block: AreaScope<Double>.() -> Unit) = PlotPipeline().scene(plot { area(rows, x = { it }, y = { it + 1 }, style = block) }, 300f, 200f)
            .layers.first { it.id == "marks" }.items.count { it is PolylineBatch }
        assertEquals(1, lines { })
        assertEquals(2, lines { yMin { it - 1 } })
        assertEquals(1, lines { yMin { 0.5 } }, "a flat lower edge is a base")
    }

    @Test
    fun aColorOfItsOwnWins() {
        val red = PlotColor.rgb(0xFF0000)
        val built = build {
            line(rows, x = { it }, y = { it })
            line(rows, x = { it }, y = { it * 2 }) { sharesColor(); color(red) }
            // The first layer has none before it, so it takes the palette.
            line(rows, x = { it }, y = { it * 3 }) { sharesColor() }
        }
        assertEquals(listOf(red, red), listOf(built.color(1), built.color(2)))
        assertEquals(build { line(rows, x = { it }, y = { it }) }.color(0), build { line(rows, x = { it }, y = { it }) { sharesColor() } }.color(0))
    }
}
