/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot

import io.github.yuroyami.kiteplot.color.Colormap
import io.github.yuroyami.kiteplot.color.PlotColor
import io.github.yuroyami.kiteplot.pipeline.PlotPipeline
import io.github.yuroyami.kiteplot.scene.PointBatch
import io.github.yuroyami.kiteplot.scene.TextRun
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalKitePlotApi::class)
class ColorRangeTest {
    private fun spec(values: List<Double>, block: CartesianScope.() -> Unit) = plot {
        colormap = Colormap.RdBu
        point(values, x = { it }, y = { it }) { colorBy { it } }
        block()
    }

    private fun colors(values: List<Double>, block: CartesianScope.() -> Unit): List<PlotColor> =
        PlotPipeline().scene(spec(values, block), 300f, 200f).layers.first { it.id == "marks" }.items.filterIsInstance<PointBatch>().flatMap { b -> b.fills.map { PlotColor(it) } }

    private fun map(vararg positions: Double) = positions.map { Colormap.RdBu.map(it) }

    @Test
    fun theEndsAreTheEndsOfTheColormap() {
        assertEquals(map(0.0, 0.25, 1.0), colors(listOf(0.0, 1.0, 4.0)) {})
        assertEquals(map(0.5, 0.6, 0.9), colors(listOf(0.0, 1.0, 4.0)) { colorRange(-5.0, 5.0) })
        assertEquals(map(0.0, 0.125, 0.5), colors(listOf(0.0, 1.0, 4.0)) { colorRange(max = 8.0) })
        assertEquals(map(-0.1, 1.5), colors(listOf(0.0, 4.0)) { colorRange(0.25, 2.75) })
    }

    @Test
    fun theCenterHasTheMiddleColor() {
        // Both sides reach as far as the longer one.
        assertEquals(map(0.375, 0.5, 1.0), colors(listOf(-1.0, 0.0, 4.0)) { colorRange(center = 0.0) })
        assertEquals(map(0.0, 0.5, 1.0), colors(listOf(-1.0, 0.0, 4.0)) { colorRange(-1.0, 4.0, 0.0) })
        assertEquals(map(0.5), colors(listOf(3.0)) { colorRange(center = 3.0) })
        // All data on one side of the center.
        assertEquals(map(0.75, 1.0), colors(listOf(2.0, 4.0)) { colorRange(center = 0.0) })
    }

    @Test
    fun theColorBarShowsTheRange() {
        fun texts(range: CartesianScope.() -> Unit) = PlotPipeline().scene(spec(listOf(0.2, 0.3), range), 300f, 200f).layers.first { it.id == "legend" }.items.filterIsInstance<TextRun>().map { it.text }
        assertEquals(listOf("−1.0", "−0.5", "0.0", "0.5", "1.0"), texts { colorRange(-1.0, 1.0) })
        // Two slopes: the low end and the center each keep a label.
        val uneven = texts { colorRange(-1.0, 4.0, 0.0) }.map { it.replace('−', '-').toDouble() }
        assertTrue(-1.0 in uneven && 0.0 in uneven && uneven == uneven.sorted(), "$uneven")
    }

    @Test
    fun aRangeOutsideOfTheDataStillDraws() {
        colors(listOf(1.0, 2.0)) { colorRange(min = 9.0) }
        colors(listOf(1.0, 2.0)) { colorRange(max = -9.0) }
        colors(listOf(Double.NaN)) { colorRange(center = 0.0) }
        for (bad in listOf<CartesianScope.() -> Unit>({ colorRange(2.0, 1.0) }, { colorRange(0.0, 1.0, 2.0) }, { colorRange(Double.NaN) })) assertFailsWith<IllegalArgumentException> { plot(bad) }
    }

    @Test
    fun aSpecWithAnotherRangeIsNotEqual() {
        assertNotEquals(spec(listOf(1.0)) { colorRange(0.0, 1.0) }.colorRange, spec(listOf(1.0)) { colorRange(0.0, 2.0) }.colorRange)
        assertEquals(plot { colorRange(0.0, 1.0) }, plot { colorRange(0.0, 1.0) })
        assertNotEquals(plot { colorRange(0.0, 1.0) }, plot { colorRange(0.0, 2.0) })
    }
}
