/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot

import io.github.yuroyami.kiteplot.pipeline.PlotPipeline
import io.github.yuroyami.kiteplot.scene.PathItem
import io.github.yuroyami.kiteplot.scene.PolylineBatch
import io.github.yuroyami.kiteplot.stat.LinearFit
import io.github.yuroyami.kiteplot.stat.Loess
import io.github.yuroyami.kiteplot.stat.Normal
import io.github.yuroyami.kiteplot.stat.PolyFit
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
        val hit = assertNotNull(pipeline.last!!.nearest(line.points[0], line.points[1]))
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

    @Test
    fun loessMatchesTheDirectDefinition() {
        val xs = doubleArrayOf(1.0, 2.0, 3.0, 4.5, 5.0, 6.2, 7.0, 8.1, 9.0, 10.0, 11.5, 12.0)
        val ys = doubleArrayOf(2.0, 2.9, 3.4, 5.6, 5.1, 6.0, 7.7, 7.1, 8.9, 10.2, 9.4, 11.8)
        val quad = Loess(xs, ys)
        val line = Loess(xs, ys, span = 0.5, degree = 1)
        val ref = listOf(
            Triple(1.0, 1.9695152003007714, 1.9490413497661088), Triple(4.0, 4.568718128139771, 4.550122066257792),
            Triple(6.2, 6.3785858441070795, 6.38046106203512), Triple(9.7, 9.26675740890631, 9.275023397800975),
            Triple(12.0, 11.021071626482879, 11.000036992250875),
        )
        for ((x, q, l) in ref) { close(q, quad.at(x)); close(l, line.at(x)) }
        val built = io.github.yuroyami.kiteplot.pipeline.Builder.build(
            plot { smooth(xs.indices.toList(), x = { xs[it] }, y = { ys[it] }, method = SmoothMethod.Loess) },
            io.github.yuroyami.kiteplot.theme.Theme.KiteLight,
        ).layers.single()
        close(quad.at(1.0), built.y!!.numbers!!.first())
        val curve = built.y!!.numbers!!
        for (i in 0 until built.n) assertTrue(built.yMin!![i] < curve[i] && curve[i] < built.yMax!![i], "the band wraps the curve at row $i")
    }

    @Test
    fun aPolynomialFitAndItsBandMatchTheReferenceAndDegreeOneMatchesTheLine() {
        val fit = PolyFit(doubleArrayOf(0.0, 1.0, 2.0, 3.0, 4.0), doubleArrayOf(1.1, 1.9, 5.2, 9.8, 17.1), 2)
        for ((x, f, lo, hi) in listOf(
            listOf(0.5, 1.2903571428571494, 0.658058668602927, 1.9226556171113718),
            listOf(2.0, 4.977142857142873, 4.304709815339413, 5.649575898946333),
            listOf(5.0, 26.139999999999997, 24.070632982412285, 28.20936701758771),
        )) {
            close(f, fit.at(x))
            val (a, b) = fit.band(x)
            close(lo, a); close(hi, b)
        }
        val xs = doubleArrayOf(1.0, 2.0, 4.0, 7.0)
        val ys = doubleArrayOf(2.3, 2.9, 5.1, 7.4)
        val line = LinearFit(xs, ys)
        val poly = PolyFit(xs, ys, 1)
        for (x in doubleArrayOf(0.0, 3.0, 8.0)) {
            close(line.at(x), poly.at(x))
            close(line.band(x).first, poly.band(x).first); close(line.band(x).second, poly.band(x).second)
        }
    }

    @Test
    fun theLoessBandMatchesTheExactStatisticsOfR() {
        val xs = doubleArrayOf(0.0, 0.5, 1.1, 1.9, 2.4, 3.0, 3.7, 4.1, 4.8, 5.5, 6.1, 7.0)
        val ys = doubleArrayOf(1.2, 1.9, 2.1, 3.5, 3.1, 4.4, 4.0, 5.2, 4.9, 6.3, 6.0, 7.4)
        val fit = Loess(xs, ys)
        close(0.4778469818225318, fit.residualError!!)
        close(6.876120494870864, fit.degreesOfFreedom!!)
        for ((x, f, se) in listOf(
            Triple(0.3, 1.5491460990124228, 0.3017068312511843),
            Triple(2.0, 3.2006830941235305, 0.27277064186592026),
            Triple(4.5, 5.061446085540047, 0.2826817895774907),
            Triple(6.8, 7.092032301728378, 0.36916662637940467),
        )) {
            close(f, fit.at(x)); close(se, fit.standardError(x)!!)
            val (lo, hi) = fit.band(x)!!
            close(f, (lo + hi) / 2)
            close(StudentT.quantile(0.975, 6.876120494870864) * se, (hi - lo) / 2)
        }
        val big = DoubleArray(Loess.BAND_LIMIT + 1) { it.toDouble() }
        assertEquals(null, Loess(big, DoubleArray(big.size) { kotlin.math.sin(it / 50.0) }).band(10.0), "too many pairs for the exact band")
    }
}
