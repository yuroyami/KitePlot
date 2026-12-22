/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot

import io.github.yuroyami.kiteplot.mark.catmullRomTangents
import io.github.yuroyami.kiteplot.mark.knots
import io.github.yuroyami.kiteplot.mark.naturalTangents
import io.github.yuroyami.kiteplot.pipeline.toScene
import io.github.yuroyami.kiteplot.scene.PolylineBatch
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalKitePlotApi::class)
class CurveTest {
    @Test
    fun theNaturalSplineHasNoCurvatureAtItsEndsAndNoJumpInside() {
        val t = doubleArrayOf(0.0, 1.0, 3.0, 4.0, 7.0)
        val p = doubleArrayOf(0.0, 2.0, 1.0, 5.0, 4.0)
        val m = naturalTangents(t, p)
        // The second derivative at the start and at the end of piece k.
        fun start(k: Int) = (t[k + 1] - t[k]).let { h -> (6 * (p[k + 1] - p[k]) / h - 4 * m[k] - 2 * m[k + 1]) / h }
        fun end(k: Int) = (t[k + 1] - t[k]).let { h -> (-6 * (p[k + 1] - p[k]) / h + 2 * m[k] + 4 * m[k + 1]) / h }
        assertEquals(0.0, start(0), 1e-12)
        assertEquals(0.0, end(3), 1e-12)
        for (k in 1..3) assertEquals(end(k - 1), start(k), 1e-12, "point $k")
    }

    @Test
    fun aStraightLineStaysStraight() {
        val t = doubleArrayOf(0.0, 1.0, 1.5, 4.0)
        val p = DoubleArray(4) { 3 * t[it] - 1 }
        for (m in listOf(naturalTangents(t, p), catmullRomTangents(t, p), naturalTangents(t.copyOf(2), p.copyOf(2)), catmullRomTangents(t.copyOf(2), p.copyOf(2)))) {
            for (v in m) assertEquals(3.0, v, 1e-12)
        }
    }

    @Test
    fun aNaturalSplineOverRisingXIsAFunctionOfX() {
        val x = doubleArrayOf(0.0, 0.1, 0.9, 1.0)
        assertContentEquals(x, knots(x, doubleArrayOf(0.0, 1.0, 0.0, 1.0), 300.0, 200.0, Curve.Natural))
        val square = knots(doubleArrayOf(0.0, 1.0, 1.0, 0.0), doubleArrayOf(0.0, 0.0, 1.0, 1.0), 300.0, 200.0, Curve.Natural)
        assertContentEquals(doubleArrayOf(0.0, 300.0, 500.0, 800.0), square)
    }

    @Test
    fun everyCurveGoesThroughItsPoints() {
        val rows = listOf(0.0 to 1.0, 1.0 to 5.0, 1.2 to 0.5, 4.0 to 3.0, 4.0 to 3.0, 6.0 to 2.0)
        fun points(curve: Curve): List<Pair<Float, Float>> =
            plot { line(rows, x = { it.first }, y = { it.second }) { curve(curve) } }.toScene(400f, 300f)
                .layers.first { it.id == "marks" }.items.filterIsInstance<PolylineBatch>().first().let { it.points.take(it.pointCount * 2) }.chunked(2) { (x, y) -> x to y }
        val straight = points(Curve.Linear)
        for (curve in listOf(Curve.Monotone, Curve.CatmullRom, Curve.Natural)) {
            val drawn = points(curve)
            assertTrue(drawn.size > straight.size * 5, "$curve")
            assertTrue(drawn.all { it.first.isFinite() && it.second.isFinite() }, "$curve")
            for ((x, y) in straight) assertTrue(drawn.any { abs(it.first - x) < 0.01f && abs(it.second - y) < 0.01f }, "$curve misses $x, $y")
        }
    }
}
