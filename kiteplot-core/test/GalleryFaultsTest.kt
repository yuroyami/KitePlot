/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot

import io.github.yuroyami.kiteplot.color.ColorScale
import io.github.yuroyami.kiteplot.color.Colormap
import io.github.yuroyami.kiteplot.color.Norm
import io.github.yuroyami.kiteplot.pipeline.Builder
import io.github.yuroyami.kiteplot.pipeline.ColorScales
import io.github.yuroyami.kiteplot.pipeline.PlotPipeline
import io.github.yuroyami.kiteplot.pipeline.PositionScale
import io.github.yuroyami.kiteplot.pipeline.colorbarLabels
import io.github.yuroyami.kiteplot.scale.Interval
import io.github.yuroyami.kiteplot.scene.TextRun
import io.github.yuroyami.kiteplot.theme.Theme
import kotlin.math.pow
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Ranges, room and labels that only show in a picture. */
@OptIn(ExperimentalKitePlotApi::class)
class GalleryFaultsTest {
    @Test
    fun oneNamedLayerHasALegendNextToALayerOfAnotherColor() {
        val xs = listOf(1.0, 2.0, 3.0)
        fun legend(vararg layers: CartesianScope.() -> Unit): List<String> {
            val pipeline = io.github.yuroyami.kiteplot.pipeline.PlotPipeline()
            val scene = pipeline.scene(plot { layers.forEach { it() } }, 400f, 300f)
            return scene.layers.flatMap { it.items }.filterIsInstance<io.github.yuroyami.kiteplot.scene.SemanticAnchor>().filter { it.role == "legend" }.mapNotNull { it.series }
        }
        val mean: CartesianScope.() -> Unit = { line(xs, x = { it }, y = { it }) { name = "Mean"; color(io.github.yuroyami.kiteplot.color.PlotColor.Black) } }
        assertEquals(emptyList(), legend(mean), "one line alone")
        assertEquals(emptyList(), legend(mean, { hline(2.0) }), "a line and a rule")
        assertEquals(emptyList(), legend(mean, { point(xs, x = { it }, y = { it }) { color(io.github.yuroyami.kiteplot.color.PlotColor.Black) } }), "points of the same color")
        assertEquals(listOf("Mean"), legend(mean, { candlestick(xs, x = { it }, open = { it }, high = { it + 1 }, low = { it - 1 }, close = { it + 0.5 }) }))
    }

    private fun x(spec: PlotSpec) = (Builder.build(spec, Theme.KiteLight).x as PositionScale.Continuous).scale.domain

    @Test
    fun aFunctionShowsOverTheRangeThatItNames() {
        assertEquals(Interval(0.0, 12.0), x(plot { function(0.0, 12.0) { it * it } }))
        val both = x(plot { point(listOf(2.0, 3.0), x = { it }, y = { it }); function(from = -5.0) { it } })
        assertTrue(both.low <= -5.0 && both.high >= 3.0, "$both")
    }

    @Test
    fun theFirstAndTheLastErrorBarHaveRoomForTheirCaps() {
        fun domain(log: Boolean) = x(plot {
            errorbar(listOf(1.0, 4.0, 16.0), x = { it }, y = { it }, low = { it - 0.5 }, high = { it + 0.5 })
            xAxis { if (log) log(2.0) }
        })
        for (d in listOf(domain(false), domain(true))) assertTrue(d.low < 1.0 && d.high > 16.0, "$d")
    }

    @Test
    fun ranksHaveNoTicksBetweenThem() {
        val rows = listOf(Triple(1, 1, "a"), Triple(2, 2, "a"), Triple(1, 2, "b"), Triple(2, 1, "b"))
        val y = Builder.build(plot { bump(rows, x = { it.first }, rank = { it.second }, series = { it.third }) }, Theme.KiteLight).y
        assertEquals(listOf("1", "2"), y.ticks(300f, horizontal = false).labels)
    }

    private fun labels(norm: Norm, lo: Double, hi: Double, whole: Boolean = false, length: Float = 160f) =
        colorbarLabels(ColorScales.Continuous(ColorScale(norm, Colormap.Viridis), Interval(lo, hi), whole), length, isVertical = true)

    @Test
    fun aColorbarHasRoundLabels() {
        assertEquals(listOf("\u22122", "\u22121", "0", "1", "2"), labels(Norm.linear(-2.0, 2.00052), -2.0, 2.00052).map { it.second })
        assertEquals(listOf("1", "2", "3"), labels(Norm.linear(1.0, 3.0), 1.0, 3.0, whole = true).map { it.second })
        val log = labels(Norm.log(1.0, 1e5), 1.0, 1e5).map { it.first }
        assertTrue(log.size >= 3 && log.all { v -> kotlin.math.log10(v).let { it == kotlin.math.round(it) } }, "$log")
    }

    @Test
    fun everyColorbarHasTwoOrMoreDifferentLabelsInItsRange() {
        val random = Random(9)
        repeat(2000) {
            val lo = random.nextDouble(-1.0, 1.0) * 10.0.pow(random.nextInt(-6, 7))
            val hi = lo + 10.0.pow(random.nextDouble(-6.0, 7.0))
            val norm = when (it % 4) {
                0 -> Norm.power(lo, hi, random.nextDouble(0.3, 3.0))
                1 -> Norm.symlog(lo, hi, 1.0)
                2 -> Norm.twoSlope(lo, lo + (hi - lo) * random.nextDouble(0.1, 0.9), hi)
                else -> Norm.linear(lo, hi)
            }
            val found = labels(norm, lo, hi, length = random.nextDouble(40.0, 240.0).toFloat())
            assertTrue(found.size >= 2, "$lo to $hi: $found")
            assertEquals(found.size, found.map { l -> l.second }.toSet().size, "$lo to $hi: $found")
            val slack = (hi - lo) * 1e-3
            assertTrue(found.all { l -> l.first in lo - slack..hi + slack }, "$lo to $hi: $found")
        }
    }

    @Test
    fun theTitleOfTheYAxisStaysBesideAPanelWithEqualUnits() {
        val pipeline = PlotPipeline()
        val scene = pipeline.scene(plot { point(listOf(0.0, 1.0), x = { it }, y = { it }); equalAspect(); yAxis { title = "Height" } }, 800f, 300f)
        val title = scene.layers.flatMap { it.items }.filterIsInstance<TextRun>().single { it.text == "Height" }
        assertTrue(pipeline.last!!.panel.left - title.x < 80f, "title at ${title.x}, panel at ${pipeline.last!!.panel.left}")
    }
}
