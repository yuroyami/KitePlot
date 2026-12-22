/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.finance

import io.github.yuroyami.kiteplot.CartesianScope
import io.github.yuroyami.kiteplot.ExperimentalKitePlotApi
import io.github.yuroyami.kiteplot.pipeline.PlotPipeline
import io.github.yuroyami.kiteplot.plot
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalKitePlotApi::class)
class PriceChartsTest {
    private fun DoubleArray.kagiText(reversal: Double) = kagi(this, reversal).map { "${it.column}:${it.from.toInt()}-${it.to.toInt()}${if (it.isThick) "T" else ""}" }

    @Test
    fun aKagiLineTurnsAtTheReversalAndChangesAtItsLastHighAndLow() {
        val prices = doubleArrayOf(100.0, 102.0, 110.0, 107.0, 104.0, 115.0, 90.0, 95.0, 112.0, 120.0)
        // 107 is a move of 3, too small to turn. The fall to 90 passes the last low of 104, and the rise to 120 the last high of 115.
        assertEquals(listOf("0:100-110T", "1:110-104T", "2:104-115T", "3:115-104T", "3:104-90", "4:90-115", "4:115-120T"), prices.kagiText(4.0))
        assertEquals(emptyList(), doubleArrayOf(100.0, 101.0, 99.5).kagiText(4.0))
        assertEquals(emptyList(), DoubleArray(0).kagiText(4.0))
    }

    @Test
    fun aKagiLineHasNoGap() {
        val rnd = Random(2)
        var v = 100.0
        val prices = DoubleArray(500) { v += rnd.nextDouble(-2.0, 2.0); v }
        val parts = kagi(prices, 3.0)
        assertTrue(parts.size > 20)
        for ((a, b) in parts.zipWithNext()) assertEquals(a.to, b.from)
        for (p in parts.groupBy { it.column }.values.drop(1).dropLast(1)) assertTrue(kotlin.math.abs(p.last().to - p.first().from) >= 3.0)
    }

    @Test
    fun pointAndFigureNeedsThreeBoxesToTurn() {
        val c = pointAndFigure(doubleArrayOf(10.0, 12.5, 15.0, 13.0, 12.0, 11.0, 13.9, 14.0, 17.0), 1.0)
        assertEquals(listOf(PointAndFigureColumn(true, 10, 15), PointAndFigureColumn(false, 11, 14), PointAndFigureColumn(true, 12, 17)), c)
        assertEquals(listOf(PointAndFigureColumn(true, 1, 3)), pointAndFigure(doubleArrayOf(0.1, 0.1 + 0.2), 0.1), "0.1 + 0.2 reaches the level at 0.3")
        assertTrue(pointAndFigure(doubleArrayOf(5.0, 5.2), 1.0).isEmpty())
    }

    @Test
    fun aVolumeProfileKeepsAllTheVolume() {
        val v = volumeProfile(doubleArrayOf(10.0, 11.0, 12.0, 20.0, Double.NaN), doubleArrayOf(1.0, 2.0, 3.0, 4.0, 100.0), 5)
        assertEquals(listOf(3.0, 3.0, 0.0, 0.0, 4.0), v.map { it.volume })
        assertEquals(10.0 to 20.0, v.first().from to v.last().to)
        assertEquals(1, volumeProfile(doubleArrayOf(5.0, 5.0), doubleArrayOf(1.0, 1.0)).size)
        assertTrue(volumeProfile(DoubleArray(0), DoubleArray(0)).isEmpty())
    }

    @Test
    fun depthAddsUpFromTheMarketOutwards() {
        val bids = depth(listOf(Order(99.0, 1.0), Order(97.0, 5.0), Order(98.0, 2.0), Order(98.0, 1.0)), isBid = true)
        assertEquals(listOf(97.0 to 9.0, 98.0 to 4.0, 99.0 to 1.0), bids.map { it.price to it.total })
        val asks = depth(listOf(Order(102.0, 4.0), Order(101.0, 2.0)), isBid = false)
        assertEquals(listOf(101.0 to 2.0, 102.0 to 6.0), asks.map { it.price to it.total })
    }

    @Test
    fun thePanelDoesNotCutTheOuterColumns() {
        val prices = doubleArrayOf(100.0, 110.0, 104.0, 115.0, 90.0, 120.0)
        for (chart in listOf<CartesianScope.() -> Unit>({ kagiChart(prices, 4.0) }, { pointAndFigureChart(prices, 2.0) })) {
            val pipeline = PlotPipeline()
            pipeline.scene(plot(chart), 300f, 200f)
            val frame = pipeline.last!!
            assertTrue(frame.marks.isNotEmpty())
            for (b in frame.markBounds) assertTrue(b.left > frame.panel.left + 2 && b.right < frame.panel.right - 2, "${b.left} to ${b.right}")
        }
    }

    @Test
    fun everyChartDrawsAlsoWithNoPrices() {
        val prices = doubleArrayOf(100.0, 110.0, 104.0, 115.0, 90.0, 120.0)
        for (p in listOf(prices, DoubleArray(0), doubleArrayOf(1.0))) {
            val charts = listOf<CartesianScope.() -> Unit>(
                { renkoChart(p, 3.0) }, { kagiChart(p, 4.0) }, { pointAndFigureChart(p, 2.0) }, { volumeProfileChart(p, p) },
                { depthChart(p.map { Order(it, 1.0) }, p.map { Order(it + 50, 1.0) }) },
            )
            for (chart in charts) {
                val pipeline = PlotPipeline()
                pipeline.scene(plot(chart), 300f, 200f)
                if (p.size > 1) assertTrue(pipeline.last!!.summary.isNotEmpty())
            }
        }
        val pipeline = PlotPipeline()
        pipeline.scene(plot { renkoChart(prices, 10.0) }, 300f, 200f)
        assertEquals("up from 100 to 110", pipeline.last!!.marks.first().text)
    }
}
