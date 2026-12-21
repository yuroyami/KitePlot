/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot

import io.github.yuroyami.kiteplot.pipeline.PlotPipeline
import io.github.yuroyami.kiteplot.scene.PolylineBatch
import io.github.yuroyami.kiteplot.stat.Contours
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ContourTest {
    // The distance from the center of a 41 × 41 grid. Its contours are circles.
    private val cone = ValueGrid(41, 41, FloatArray(41 * 41) { hypot((it % 41 - 20).toDouble(), (it / 41 - 20).toDouble()).toFloat() })

    @Test
    fun aConeGivesOneClosedCircleAtEachLevel() {
        for (level in listOf(5.0, 12.5, 19.0)) {
            val lines = Contours.lines(cone, level)
            assertEquals(1, lines.size, "level $level")
            val line = lines.single()
            assertEquals(line[0], line[line.size - 2]); assertEquals(line[1], line[line.size - 1])
            for (p in line.indices step 2) {
                val r = hypot(line[p] - 20, line[p + 1] - 20)
                // Linear interpolation on the grid stays within a small part of a cell of the true circle.
                assertTrue(abs(r - level) < 0.05, "radius $r at level $level")
            }
        }
    }

    @Test
    fun aLineThatLeavesTheGridIsOpenAndNaNCellsHaveNoLine() {
        val ramp = ValueGrid(5, 4, FloatArray(20) { (it % 5).toFloat() })
        val line = Contours.lines(ramp, 1.5).single()
        assertEquals(8, line.size, "one point on each of the 4 rows")
        assertTrue(line.indices.step(2).all { line[it] == 1.5 })
        val holed = ValueGrid(5, 4, FloatArray(20) { if (it == 6) Float.NaN else (it % 5).toFloat() })
        assertTrue(Contours.lines(holed, 1.5).sumOf { it.size / 2 } < 4)
    }

    @Test
    fun aSaddleConnectsByTheCenterValue() {
        // High corners on one diagonal. The center mean decides which pair of corners joins.
        val high = Contours.lines(ValueGrid(2, 2, floatArrayOf(1f, 0f, 0f, 1f)), 0.4)
        val low = Contours.lines(ValueGrid(2, 2, floatArrayOf(1f, 0f, 0f, 1f)), 0.6)
        assertEquals(2, high.size); assertEquals(2, low.size)
        assertTrue(high.map { it.toList() }.toSet() != low.map { it.toList() }.toSet())
    }

    @Test
    fun theContourMarkDrawsEachLevelAndKeepsTheGridEdgesInView() {
        val pipeline = PlotPipeline()
        val scene = pipeline.scene(plot { contour(cone, x = 0.0..41.0, y = 0.0..41.0, levels = doubleArrayOf(5.0, 10.0, 15.0)) }, 400f, 400f)
        val lines = scene.layers.first { it.id == "marks" }.items.filterIsInstance<PolylineBatch>()
        assertEquals(3, lines.sumOf { it.starts.size })
        // Each level has its own color, and the points follow the line instead of being sorted by x.
        assertEquals(3, lines.map { it.stroke.color }.toSet().size)
        for (batch in lines) for (k in 2 until batch.points.size step 2) {
            val step = hypot((batch.points[k] - batch.points[k - 2]).toDouble(), (batch.points[k + 1] - batch.points[k - 1]).toDouble())
            assertTrue(step < 15.0, "a jump of $step px between neighbor points")
        }
        val labels = scene.layers.flatMap { it.items }.filterIsInstance<io.github.yuroyami.kiteplot.scene.TextRun>().map { it.text }
        assertTrue("40" in labels, "the axis reaches the grid edge: $labels")
    }

    private fun area(t: DoubleArray): Double = (t.indices step 6).sumOf { k ->
        abs((t[k + 2] - t[k]) * (t[k + 5] - t[k + 1]) - (t[k + 4] - t[k]) * (t[k + 3] - t[k + 1])) / 2
    }

    @Test
    fun filledBandsCoverTheGridOnceAndFollowTheLevels() {
        val levels = doubleArrayOf(0.0, 5.0, 10.0, 20.0, 30.0)
        val bands = Contours.bands(cone, levels)
        // 40 × 40 cells, each counted once across all bands.
        assertTrue(abs(bands.sumOf { area(it) } - 1600.0) < 1e-6, "total ${bands.sumOf { area(it) }}")
        // The inner band is a disk of radius 5. Straight chords about 1 cell long lose about 0.5 of its area.
        assertTrue(abs(area(bands[0]) - kotlin.math.PI * 25) < 1.0, "inner band ${area(bands[0])}")
        val scene = PlotPipeline().scene(plot { contour(cone, x = 0.0..41.0, y = 0.0..41.0, count = 4, filled = true) }, 300f, 300f)
        @OptIn(ExperimentalKitePlotApi::class)
        val mesh = scene.layers.first { it.id == "marks" }.items.filterIsInstance<io.github.yuroyami.kiteplot.scene.TriangleMesh>().single()
        assertEquals(3, mesh.colors.toSet().size, "levels 10 and 20 make three bands, each in its own color")
    }

    @Test
    fun contourLabelsSitOnTheLinesWithAGapAndNeverOverlap() {
        val spec = plot { contour(cone, levels = doubleArrayOf(5.0, 10.0, 15.0), labels = true) }
        val scene = PlotPipeline().scene(spec, 400f, 400f)
        val items = scene.layers.first { it.id == "marks" }.items
        val runs = items.filterIsInstance<io.github.yuroyami.kiteplot.scene.TextRun>()
        assertEquals(listOf("5", "10", "15"), runs.map { it.text }.sortedBy { it.toInt() })
        val lines = items.filterIsInstance<PolylineBatch>()
        val plain = PlotPipeline().scene(plot { contour(cone, levels = doubleArrayOf(5.0, 10.0, 15.0)) }, 400f, 400f)
        val plainItems = plain.layers.first { it.id == "marks" }.items
        assertTrue(plainItems.none { it is io.github.yuroyami.kiteplot.scene.TextRun })
        fun length(b: PolylineBatch): Float {
            var sum = 0f
            for (k in b.starts.indices) {
                val end = if (k + 1 < b.starts.size) b.starts[k + 1] else b.points.size / 2
                for (p in b.starts[k] + 1 until end) sum += hypot(b.points[2 * p] - b.points[2 * p - 2], b.points[2 * p + 1] - b.points[2 * p - 1])
            }
            return sum
        }
        for (label in runs) {
            val cut = lines.single { it.stroke.color == label.style.color }
            val whole = plainItems.filterIsInstance<PolylineBatch>().single { it.stroke.color == label.style.color }
            assertEquals(2, cut.starts.size, "the closed ring of level ${label.text} is cut once")
            val removed = length(whole) - length(cut)
            assertTrue(removed in 6f..40f, "the gap for ${label.text} is $removed long")
        }
    }
}
