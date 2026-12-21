/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot

import io.github.yuroyami.kiteplot.lod.M4
import io.github.yuroyami.kiteplot.lod.MinMaxIndex
import io.github.yuroyami.kiteplot.pipeline.PlotPipeline
import io.github.yuroyami.kiteplot.scene.PolylineBatch
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalKitePlotApi::class)
class LodTest {
    @Test
    fun thePyramidAgreesWithAPlainScan() {
        val rnd = Random(7)
        for (size in listOf(1, 63, 64, 65, 1_000, 70_000)) {
            val v = DoubleArray(size) { if (rnd.nextInt(50) == 0) Double.NaN else rnd.nextDouble(-1e3, 1e3) }
            val index = MinMaxIndex(v)
            val out = IntArray(3)
            repeat(200) {
                val a = rnd.nextInt(size)
                val b = a + 1 + rnd.nextInt(size - a)
                index.query(a, b, out)
                var mn = -1; var mx = -1; var nan = -1
                for (i in a until b) {
                    if (v[i].isNaN()) { if (nan < 0) nan = i; continue }
                    if (mn < 0 || v[i] < v[mn]) mn = i
                    if (mx < 0 || v[i] > v[mx]) mx = i
                }
                assertEquals(if (mn < 0) -1 else v[mn], if (out[0] < 0) -1 else v[out[0]], "min of $a until $b, size $size")
                assertEquals(if (mx < 0) -1 else v[mx], if (out[1] < 0) -1 else v[out[1]], "max of $a until $b, size $size")
                assertEquals(nan, out[2], "first NaN of $a until $b, size $size")
            }
        }
    }

    @Test
    fun m4KeepsTheExtremesOfEveryColumn() {
        val rnd = Random(11)
        val n = 10_000
        val y = DoubleArray(n) { rnd.nextDouble() }
        val x = DoubleArray(n) { it / (n - 1.0) }
        val rows = M4.select(n, { x[it] }, MinMaxIndex(y), firstEdge = 0.01, step = 0.01)
        assertTrue(rows.size <= 4 * 101 + 2, "kept ${rows.size} rows")
        // Column edges at 0.01 + k × 0.01, the last column closed at 1.
        val edges = listOf(0.0) + (0 until 99).map { 0.01 + it * 0.01 } + listOf(Double.POSITIVE_INFINITY)
        for (c in 0 until edges.size - 1) {
            val inColumn = (0 until n).filter { x[it] >= edges[c] && x[it] < edges[c + 1] }
            if (inColumn.isEmpty()) continue
            val lowest = inColumn.minBy { y[it] }
            val highest = inColumn.maxBy { y[it] }
            assertTrue(lowest in rows && highest in rows && inColumn.first() in rows && inColumn.last() in rows, "column $c")
        }
    }

    @Test
    fun aMillionPointLineDrawsAFewPointsPerPixelColumn() {
        val n = 1_000_000
        val xs = DoubleArray(n) { it.toDouble() }
        var acc = 0.0
        val rnd = Random(5)
        val ys = DoubleArray(n) { acc += rnd.nextDouble(-1.0, 1.0); acc }
        val spec = plot { line(xs.indices.toList(), x = { xs[it] }, y = { ys[it] }) }
        val pipeline = PlotPipeline()
        val line = pipeline.scene(spec, 800f, 400f).layers.first { it.id == "marks" }.items.filterIsInstance<PolylineBatch>().single()
        // Four M4 columns per pixel, four points each.
        assertTrue(line.pointCount in 100..16 * 800 + 8, "drew ${line.pointCount} points")
        // A pixel scale of two doubles the columns.
        val sharp = PlotPipeline().scene(spec, 800f, 400f, pixelScale = 2f).layers.first { it.id == "marks" }.items.filterIsInstance<PolylineBatch>().single()
        assertTrue(sharp.pointCount > line.pointCount, "${sharp.pointCount} at scale 2, ${line.pointCount} at scale 1")
    }

    @Test
    fun aGapInALongLineStaysAGap() {
        val n = 100_000
        val ys = DoubleArray(n) { if (it in 40_000 until 40_010) Double.NaN else it % 100.0 }
        val spec = plot { line((0 until n).toList(), x = { it.toDouble() }, y = { ys[it] }) }
        val line = PlotPipeline().scene(spec, 600f, 300f).layers.first { it.id == "marks" }.items.filterIsInstance<PolylineBatch>().single()
        assertEquals(2, line.starts.size)
    }
}
