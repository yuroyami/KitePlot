/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot

import io.github.yuroyami.kiteplot.pipeline.PlotFrame
import io.github.yuroyami.kiteplot.pipeline.PlotPipeline
import io.github.yuroyami.kiteplot.pipeline.toScene
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan
import kotlin.math.hypot
import kotlin.math.log10
import kotlin.math.sqrt
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalKitePlotApi::class)
class CoordinatesTest {
    private val rnd = Random(3)

    private fun frame(block: CartesianScope.() -> Unit): PlotFrame {
        val p = PlotPipeline()
        p.scene(plot(block), 400f, 400f)
        return p.last!!
    }

    @Test
    fun ternaryPlacesGoThereAndBack() {
        plot {
            ternary("A", "B", "C") {
                assertEquals(0.5 to sqrt(3.0) / 2, place(3.0, 0.0, 0.0))
                assertEquals(0.0 to 0.0, place(0.0, 1.0, 0.0))
                assertEquals(1.0 to 0.0, place(0.0, 0.0, 9.0))
                repeat(200) {
                    val v = List(3) { rnd.nextDouble() }
                    val (x, y) = place(v[0], v[1], v[2])!!
                    val back = shares(x, y).toList()
                    for (k in 0..2) assertEquals(v[k] / v.sum(), back[k], 1e-12)
                }
                for (bad in listOf(listOf(0.0, 0.0, 0.0), listOf(-1.0, 1.0, 1.0), listOf(Double.NaN, 1.0, 1.0))) assertNull(place(bad[0], bad[1], bad[2]))
            }
        }
    }

    @Test
    fun aTernaryPointSaysItsShares() {
        val f = frame { ternary("Sand", "Silt", "Clay") { point(listOf(listOf(2.0, 1.0, 1.0), listOf(0.0, 0.0, 0.0)), { it[0] }, { it[1] }, { it[2] }) } }
        assertEquals(listOf("Sand 50%, Silt 25%, Clay 25%"), f.marks.map { it.text })
        frame { ternary("A", "B", "C") { contour(filled = true) { a, b, c -> a * b + c }; line(listOf(0.1, 0.5, 0.3), { it }, { 1 - it }, { 0.2 }) } }
    }

    @Test
    fun smithPlacesGoThereAndBack() {
        plot {
            smithChart {
                assertEquals(0.0 to 0.0, place(1.0, 0.0))
                assertEquals(-1.0 to 0.0, place(0.0, 0.0))
                repeat(200) {
                    val r = rnd.nextDouble(0.0, 20.0)
                    val x = rnd.nextDouble(-20.0, 20.0)
                    val (gx, gy) = place(r, x)
                    assertTrue(hypot(gx, gy) <= 1 + 1e-12, "a resistance of 0 or more stays inside of the circle")
                    val back = impedance(gx, gy)
                    assertEquals(r, back.first, 1e-9)
                    assertEquals(x, back.second, 1e-9)
                }
            }
        }
        assertEquals(listOf("0.5 − j1.2"), frame { smithChart { point(listOf(0), { 0.5 }, { -1.2 }) } }.marks.map { it.text })
    }

    @Test
    fun parallelPlacesGoThereAndBack() {
        for (reversed in listOf(false, true)) {
            val axis = ParallelAxis<Double>("v", reversed = reversed) { it }
            val range = axis.range(listOf(-4.0, 10.0, Double.NaN))
            assertEquals(-4.0..10.0, range)
            for (v in listOf(-4.0, 0.0, 3.3, 10.0)) assertEquals(v, axis.valueAt(axis.place(v, range), range), 1e-12)
            assertEquals(if (reversed) 0.0 else 1.0, axis.place(10.0, range))
        }
        assertEquals(6.5..7.5, ParallelAxis<Double>("v") { it }.range(listOf(7.0)))
    }

    @Test
    fun aMissingValueCutsAParallelLine() {
        val axes = (0 until 5).map { k -> ParallelAxis<List<Double>>("v$k", 0.0, 1.0) { it[k] } }
        val spec = plot { parallel(listOf(listOf(0.0, 1.0, Double.NaN, 0.5, 0.5), listOf(0.0, Double.NaN, 1.0, Double.NaN, 1.0)), axes) }
        val shapes = spec.layers.single().shapes!!
        assertEquals(listOf(listOf(0.0, 0.0, 1.0, 1.0), listOf(3.0, 0.5, 4.0, 0.5)), shapes[0].lines.map { it.toList() })
        assertEquals(0, shapes[1].lines.size, "a single value has no line")
        assertFailsWith<IllegalArgumentException> { plot { parallel(listOf(1.0), listOf(ParallelAxis("one") { it })) } }
    }

    // A chain of three equal filters, each 1 / (1 + jw). Its gain and its phase have short formulas.
    private val filter = List(121) { i ->
        val w = 10.0.let { b -> var v = 0.01; repeat(i) { v *= sqrt(sqrt(sqrt(sqrt(sqrt(b))))) }; v }
        var re = 1.0
        var im = 0.0
        repeat(3) { val d = 1 + w * w; val r = (re + im * w) / d; im = (im - re * w) / d; re = r }
        FrequencyResponse(w, re, im)
    }

    @Test
    fun gainAndPhaseMatchTheFormula() {
        val phase = phases(filter)
        for ((i, r) in filter.withIndex()) {
            assertEquals(-30 * log10(1 + r.frequency * r.frequency), r.decibels, 1e-9)
            // It passes -180 degrees without a jump.
            assertEquals(-3 * atan(r.frequency) * 180 / PI, phase[i], 1e-9)
        }
        assertTrue(phase.last() < -200)
        assertEquals(2, bodePlot(filter).panels.size)
        bodePlot(filter).toScene(400f, 400f)
        for (chart in listOf<CartesianScope.() -> Unit>({ nyquist(filter) }, { nichols(filter) }, { nyquist(emptyList()) })) frame(chart)
    }

    @Test
    fun correlationMatchesKnownValues() {
        val x = doubleArrayOf(1.0, 2.0, 3.0, 4.0, Double.NaN)
        assertEquals(1.0, correlation(x, doubleArrayOf(2.0, 4.0, 6.0, 8.0, 1.0)), 1e-12)
        assertEquals(-1.0, correlation(x, doubleArrayOf(4.0, 3.0, 2.0, 1.0, 0.0)), 1e-12)
        // By hand: the products of the distances add up to 3, and both spreads are 5.
        assertEquals(0.6, correlation(x, doubleArrayOf(2.0, 1.0, 4.0, 3.0, 0.0)), 1e-12)
        assertTrue(correlation(x, DoubleArray(5) { 3.0 }).isNaN() && correlation(DoubleArray(0), DoubleArray(0)).isNaN())
    }

    @Test
    fun theMatrixRecipesDraw() {
        val rows = List(40) { listOf(rnd.nextDouble(), rnd.nextDouble(), it.toDouble()) }
        val variables = (0..2).map { k -> Variable<List<Double>>("v$k") { it[k] } }
        val f = frame { correlationMatrix(rows, variables) }
        assertEquals(9, f.marks.size)
        assertEquals("v0 and v0: 1.00", f.marks[0].text)
        // The matrix reads from the top left, and it is the same on both sides of the diagonal.
        assertTrue(f.marks[0].y < f.marks[8].y && abs(f.marks[0].x - f.marks[3].x) < 0.01)
        assertEquals(f.marks[1].text.substringAfter(": "), f.marks[3].text.substringAfter(": "))
        val pairs = pairPlot(rows, variables, group = { it[2] < 20 })
        assertEquals(9, pairs.panels.size)
        pairs.toScene(600f, 600f)
        pairPlot(rows, variables).toScene(600f, 600f)
    }
}
