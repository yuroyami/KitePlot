/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot

import io.github.yuroyami.kiteplot.pipeline.PlotPipeline
import io.github.yuroyami.kiteplot.scene.PathItem
import io.github.yuroyami.kiteplot.scene.PolylineBatch
import io.github.yuroyami.kiteplot.stat.LinearFit
import io.github.yuroyami.kiteplot.stat.Normal
import io.github.yuroyami.kiteplot.stat.StudentT
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** Reference values: closed forms of the t quantile for 1 and 2 degrees of freedom, and a plain Python fit. */
class RegressionTest {
    private fun close(expected: Double, actual: Double, tolerance: Double = 1e-9) =
        assertTrue(abs(expected - actual) <= tolerance * abs(expected), "expected $expected, got $actual")

    @Test
    fun theTQuantileMatchesTheClosedForms() {
        close(12.706204736174696, StudentT.quantile(0.975, 1.0))
        close(4.302652729749462, StudentT.quantile(0.975, 2.0))
        close(1.8856180831641267, StudentT.quantile(0.9, 2.0))
        close(-4.302652729749462, StudentT.quantile(0.025, 2.0))
        // With many degrees of freedom, the Cornish-Fisher expansion is exact to well below 1e-9.
        close(1.962339080826407, StudentT.quantile(0.975, 1000.0))
        close(1.9599877075346088, StudentT.quantile(0.975, 100_000.0))
    }

    @Test
    fun aLinearFitAndItsBandMatchTheReference() {
        val fit = LinearFit(doubleArrayOf(1.0, 2.0, 4.0, 7.0), doubleArrayOf(2.3, 2.9, 5.1, 7.4))
        close(1.3666666666666663, fit.intercept)
        close(0.8738095238095239, fit.slope)
        close(0.23779743280283488, fit.residualError)
        val expected = listOf(
            Triple(0.0, 0.432653853649666, 2.3006794796836667),
            Triple(3.0, 3.4644765304822807, 4.511713945708196),
            Triple(8.0, 7.229675699827381, 9.484610014458333),
        )
        for ((x, lo, hi) in expected) {
            val (a, b) = fit.band(x)
            close(lo, a); close(hi, b)
        }
    }

    @Test
    fun aSmoothDrawsOneBandAndOneLinePerGroupAndHoverShowsTheBand() {
        data class Row(val g: String, val x: Double, val y: Double)
        val rows = listOf(1.0, 2.0, 4.0, 7.0).zip(listOf(2.3, 2.9, 5.1, 7.4)).flatMap { (x, y) -> listOf(Row("a", x, y), Row("b", x, y * 3)) }
        val pipeline = PlotPipeline()
        val scene = pipeline.scene(plot { smooth(rows, x = { it.x }, y = { it.y }) { colorBy { it.g } } }, 400f, 300f)
        val marks = scene.layers.first { it.id == "marks" }.items
        assertEquals(2, marks.filterIsInstance<PathItem>().size, "one band per group")
        assertEquals(2, marks.filterIsInstance<PolylineBatch>().sumOf { it.starts.size }, "one line per group")
        val line = marks.filterIsInstance<PolylineBatch>().first()
        val hit = assertNotNull(pipeline.nearest(line.points[0], line.points[1]))
        assertTrue("band" in hit.text, hit.text)
        val bare = PlotPipeline().scene(plot { smooth(rows, x = { it.x }, y = { it.y }, level = null) }, 400f, 300f)
        assertEquals(0, bare.layers.first { it.id == "marks" }.items.filterIsInstance<PathItem>().size)
    }

    @Test
    fun theNormalQuantileMatchesPython() {
        val ref = listOf(
            1e-10 to -6.361340902404057, 0.001 to -3.090232306167813, 0.025 to -1.9599639845400538, 0.3 to -0.5244005127080408,
            0.8 to 0.8416212335729144, 0.975 to 1.9599639845400534, 0.999999 to 4.753424308817086,
        )
        for ((p, z) in ref) close(z, Normal.quantile(p))
        assertEquals(0.0, Normal.quantile(0.5))
    }

    @Test
    fun aQqPlotUsesPpointsAndTheQuartileLine() {
        val data = listOf(2.1, 3.7, 1.2, 9.8, 4.4, 4.9, 5.0, 3.3, 6.1, 2.8, 15.2, 4.0, 3.9, 5.5, 0.4)
        val built = io.github.yuroyami.kiteplot.pipeline.Builder.build(plot { qq(data, y = { it }) }, io.github.yuroyami.kiteplot.theme.Theme.KiteLight)
        val (points, line) = built.layers
        val tx = points.x!!.numbers!!
        close(-1.8339146358159142, tx[0]); close(-1.2815515655446006, tx[1]); close(-0.9674215661017012, tx[2])
        assertEquals(data.sorted(), points.y!!.numbers!!.toList())
        val lx = line.x!!.numbers!!; val ly = line.y!!.numbers!!
        val slope = (ly[1] - ly[0]) / (lx[1] - lx[0])
        close(1.6308624403561622, slope)
        close(4.15, ly[0] - slope * lx[0])
        assertEquals(false, line.spec.showInLegend)
    }
}
