/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot

import io.github.yuroyami.kiteplot.pipeline.Builder
import io.github.yuroyami.kiteplot.pipeline.PlotPipeline
import io.github.yuroyami.kiteplot.scene.PathItem
import io.github.yuroyami.kiteplot.scene.PointBatch
import io.github.yuroyami.kiteplot.scene.PolylineBatch
import io.github.yuroyami.kiteplot.scene.RectBatch
import io.github.yuroyami.kiteplot.stat.Distribution
import io.github.yuroyami.kiteplot.stat.Kde
import io.github.yuroyami.kiteplot.theme.Theme
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * Reference values come from a plain Python script with the formulas of `numpy.quantile` (linear method) and
 * `scipy.stats.gaussian_kde` (Scott factor, sample standard deviation).
 */
@OptIn(ExperimentalKitePlotApi::class)
class DistributionTest {
    private val data = doubleArrayOf(2.1, 3.7, 1.2, 9.8, 4.4, 4.9, 5.0, 3.3, 6.1, 2.8, 15.2, 4.0, 3.9, 5.5, 0.4)

    private fun close(expected: Double, actual: Double) =
        assertTrue(abs(expected - actual) <= 1e-9 * abs(expected), "expected $expected, got $actual")

    @Test
    fun quantilesMatchTheLinearMethod() {
        val ps = doubleArrayOf(0.0, 0.1, 0.25, 0.5, 0.75, 0.9, 1.0)
        val expected = doubleArrayOf(0.4, 1.56, 3.05, 4.0, 5.25, 8.319999999999999, 15.2)
        for (k in ps.indices) close(expected[k], Distribution.quantile(data, ps[k]))
        assertTrue(Distribution.quantile(doubleArrayOf(Double.NaN), 0.5).isNaN())
    }

    @Test
    fun aGaussianKdeMatchesTheScottRule() {
        val kde = Kde(data)
        close(2.1096099162492097, kde.bandwidth)
        val xs = doubleArrayOf(-2.0, 0.0, 3.5, 4.2, 10.0, 15.0)
        val expected = doubleArrayOf(
            0.015051397185860205, 0.050458027637283, 0.1285357564245991, 0.12908976318745027, 0.01923619561414605, 0.013157545983240935,
        )
        for (k in xs.indices) close(expected[k], kde.at(xs[k]))
    }

    @Test
    fun boxStatsFollowTukey() {
        val b = Distribution.box(data)
        close(3.05, b.q1); close(4.0, b.median); close(5.25, b.q3)
        close(0.4, b.low); close(6.1, b.high)
        assertEquals(listOf(9.8, 15.2), b.outliers.toList())
        assertEquals(15, b.count)
    }

    @Test
    fun aBoxPlotDrawsBoxesWhiskersAndOutliersAndHoverReadsTheNumbers() {
        val rows = data.map { "A" to it } + data.map { "B" to it * 2 }
        val pipeline = PlotPipeline()
        val scene = pipeline.scene(plot { boxplot(rows, x = { it.first }, y = { it.second }) }, 400f, 300f)
        val marks = scene.layers.first { it.id == "marks" }.items
        assertEquals(8, marks.filterIsInstance<RectBatch>().single().rects.size)
        assertEquals(4, marks.filterIsInstance<PointBatch>().single().points.size / 2, "two outliers in each box")
        assertEquals(2, marks.filterIsInstance<PolylineBatch>().size)
        val r = marks.filterIsInstance<RectBatch>().single().rects
        val hit = assertNotNull(pipeline.last!!.nearest((r[0] + r[2]) / 2, (r[1] + r[3]) / 2))
        assertTrue("median 4" in hit.text && "2 outliers" in hit.text, hit.text)
    }

    @Test
    fun aDensityCurveHasAreaOneAndOneCurvePerGroup() {
        data class Row(val g: String, val v: Double)
        val rows = data.map { Row("a", it) } + data.map { Row("b", it + 20) }
        val scene = PlotPipeline().scene(plot { density(rows, x = { it.v }) { colorBy { it.g } } }, 400f, 300f)
        val lines = scene.layers.first { it.id == "marks" }.items.filterIsInstance<PolylineBatch>()
        assertEquals(2, lines.sumOf { it.starts.size }, "one curve per group")
        val (xs, ys) = Kde(data).sample(-10.0, 30.0, 4001)
        val area = (1 until xs.size).sumOf { (xs[it] - xs[it - 1]) * (ys[it] + ys[it - 1]) / 2 }
        assertTrue(abs(area - 1.0) < 1e-6, "area $area")
    }

    @Test
    fun anEcdfStepsFromZeroToOne() {
        val built = Builder.build(plot { ecdf(listOf(3.0, 1.0, 2.0, 2.0), x = { it }) }, Theme.KiteLight)
        val layer = built.layers.single()
        assertEquals(listOf(1.0, 1.0, 2.0, 2.0, 3.0), layer.x!!.numbers!!.toList())
        assertEquals(listOf(0.0, 0.25, 0.5, 0.75, 1.0), layer.y!!.numbers!!.toList())
        assertEquals(Curve.StepAfter, layer.spec.curve)
    }

    @Test
    fun aViolinIsCutToTheDataAndHoverReadsTheBoxNumbers() {
        val rows = data.map { "A" to it } + data.map { "B" to it * 2 }
        val pipeline = PlotPipeline()
        val built = Builder.build(plot { violin(rows, x = { it.first }, y = { it.second }) }, Theme.KiteLight)
        val (ys, dens) = built.layers.single().violins!![0]
        assertEquals(0.4, ys.first()); assertEquals(15.2, ys.last())
        assertTrue(dens.all { it > 0.0 })
        val scene = pipeline.scene(plot { violin(rows, x = { it.first }, y = { it.second }) }, 400f, 300f)
        val marks = scene.layers.first { it.id == "marks" }.items
        assertEquals(2, marks.filterIsInstance<PathItem>().size)
        val dot = marks.filterIsInstance<PointBatch>().single().points
        val hit = assertNotNull(pipeline.last!!.nearest(dot[0], dot[1]))
        assertTrue("median 4" in hit.text, hit.text)
    }

    @Test
    fun summaryGivesTheMeanWithItsIntervalAndErrorbarDrawsWhiskers() {
        val rows = listOf("A" to 1.0, "A" to 2.0, "A" to 4.0, "B" to 5.0)
        fun layer(interval: SummaryInterval) =
            Builder.build(plot { summary(rows, x = { it.first }, y = { it.second }, interval = interval) }, Theme.KiteLight).layers.single()
        val ci = layer(SummaryInterval.ConfidenceInterval)
        close(2.3333333333333335, ci.y!!.numbers!![0])
        close(-1.4612497002634264, ci.yMin!![0]); close(6.127916366930093, ci.yMax!![0])
        assertTrue(ci.yMin!![1].isNaN(), "one value has no interval")
        close(2.3333333333333335 + 1.5275252316519468, layer(SummaryInterval.StandardDeviation).yMax!![0])
        close(2.3333333333333335 - 0.881917103688197, layer(SummaryInterval.StandardError).yMin!![0])
        assertEquals(2.0, layer(SummaryInterval.Quartiles).y!!.numbers!![0])

        val pipeline = PlotPipeline()
        val scene = pipeline.scene(plot { errorbar(rows, x = { it.first }, y = { it.second }, low = { it.second - 1 }, high = { it.second + 1 }) }, 300f, 300f)
        val marks = scene.layers.first { it.id == "marks" }.items
        assertEquals(12, marks.filterIsInstance<PolylineBatch>().single().starts.size, "a whisker and two caps per row")
        val dot = marks.filterIsInstance<PointBatch>().single().points
        val hit = assertNotNull(pipeline.last!!.nearest(dot[0], dot[1]))
        assertTrue("band 0 to 2" in hit.text, hit.text)
    }

    @Test
    fun aSwarmKeepsPointsApartAndNearTheirCategory() {
        val rows = List(60) { "A" to (it % 7).toDouble() } + List(40) { "B" to (it % 5) * 1.5 }
        val theme = Theme.KiteLight
        val scene = PlotPipeline().scene(plot { point(rows, x = { it.first }, y = { it.second }) { swarm() } }, 400f, 300f)
        val pts = scene.layers.first { it.id == "marks" }.items.filterIsInstance<PointBatch>().single().points
        val d = theme.pointSize + 1f
        for (a in pts.indices step 2) for (b in a + 2 until pts.size step 2) {
            val dist = kotlin.math.hypot(pts[a] - pts[b], pts[a + 1] - pts[b + 1])
            assertTrue(dist >= d - 0.01f, "points ${a / 2} and ${b / 2} are $dist apart")
        }
        // Equal values spread sideways around their category center.
        val xsA = (0 until 60).map { pts[it * 2] }
        assertTrue(xsA.max() - xsA.min() > 3 * d, "spread ${xsA.max() - xsA.min()}")
    }

    @Test
    fun aRollingMeanAveragesTheLastRowsInXOrder() {
        val rows = listOf(3 to 30.0, 1 to 10.0, 2 to 20.0, 4 to 40.0, 5 to Double.NaN, 6 to 60.0)
        val layer = Builder.build(plot { rolling(rows, x = { it.first }, y = { it.second }, window = 3) }, Theme.KiteLight).layers.single()
        val byX = (0 until layer.n).associate { layer.x!!.numbers!![it].toInt() to layer.y!!.numbers!![it] }
        assertTrue(byX[1]!!.isNaN() && byX[2]!!.isNaN(), "the first window - 1 rows have no value")
        assertEquals(20.0, byX[3]); assertEquals(30.0, byX[4])
        assertEquals(35.0, byX[5], "a missing value is left out of its window")
        assertEquals(50.0, byX[6])
    }

    @Test
    fun aNotchSpansTheMedianPlusOrMinus158IqrOverRootNAndDrawsAsOnePath() {
        val values = DoubleArray(25) { it.toDouble() }
        val b = Distribution.box(values)
        // Quartiles of 0..24 are 6, 12 and 18, so the notch is 12 -/+ 1.58 * 12 / 5.
        assertEquals(12.0 - 1.58 * 12 / 5, b.notchLow, 1e-12)
        assertEquals(12.0 + 1.58 * 12 / 5, b.notchHigh, 1e-12)
        val rows = values.map { "a" to it }
        val scene = PlotPipeline().scene(plot { boxplot(rows, x = { it.first }, y = { it.second }, notch = true) }, 300f, 300f)
        val marks = scene.layers.first { it.id == "marks" }.items
        assertTrue(marks.none { it is RectBatch }, "a notched box is a path, not a rectangle")
        assertEquals(1, marks.filterIsInstance<PathItem>().size)
        val outline = marks.filterIsInstance<PolylineBatch>().first()
        assertEquals(11, (if (outline.starts.size > 1) outline.starts[1] else outline.points.size / 2) - outline.starts[0], "the notched outline has 11 points")
    }

    @Test
    fun cumulativeSumsInXOrderAndNormalizedRebasesEachGroup() {
        val rows = listOf(Triple("a", 2, 5.0), Triple("a", 1, 10.0), Triple("a", 3, Double.NaN), Triple("a", 4, 1.0), Triple("b", 1, 4.0), Triple("b", 2, 6.0))
        fun built(spec: io.github.yuroyami.kiteplot.PlotSpec) = Builder.build(spec, Theme.KiteLight).layers.single().let { l ->
            (0 until l.n).associate { rows[l.rows.sourceOf(it)].let { r -> r.first to r.second } to l.y!!.numbers!![it] }
        }
        val sum = built(plot { cumulative(rows, x = { it.second }, y = { it.third }) { colorBy { it.first } } })
        assertEquals(listOf(10.0, 15.0, 15.0, 16.0), (1..4).map { sum["a" to it] })
        assertEquals(listOf(4.0, 10.0), (1..2).map { sum["b" to it] })
        val idx = built(plot { normalized(rows, x = { it.second }, y = { it.third }) { colorBy { it.first } } })
        assertEquals(100.0, idx["a" to 1]); assertEquals(50.0, idx["a" to 2]); assertEquals(10.0, idx["a" to 4])
        assertEquals(150.0, idx["b" to 2])
    }

    @Test
    fun aTwoDimensionalDensityMatchesScipyAndDrawsAsContours() {
        val xs = doubleArrayOf(0.1, 0.9, 1.4, 2.2, 2.8, 3.1, 3.9, 4.6)
        val ys = doubleArrayOf(1.0, 1.6, 1.1, 2.9, 2.4, 3.8, 3.3, 4.4)
        val kde = io.github.yuroyami.kiteplot.stat.Kde2d(xs, ys)
        for ((p, want) in listOf((1.0 to 1.2) to 0.07580528137055767, (2.5 to 2.5) to 0.09085408097326755, (4.0 to 4.0) to 0.08451265322348782)) {
            assertEquals(want, kde.at(p.first, p.second), 1e-12)
        }
        assertEquals(2.056782382925659e-15, kde.at(0.0, 4.0), 1e-24)
        val rows = xs.indices.map { xs[it] to ys[it] }
        val lines = Builder.build(plot { density2d(rows, x = { it.first }, y = { it.second }) }, Theme.KiteLight).layers.single()
        assertTrue(lines.n > 0 && lines.groupCount >= 3, "several contour levels")
        val bands = Builder.build(plot { density2d(rows, x = { it.first }, y = { it.second }, filled = true) }, Theme.KiteLight).layers.single()
        assertTrue(bands.meshes != null)
        val line = listOf(1.0 to 1.0, 2.0 to 2.0, 3.0 to 3.0)
        assertEquals(0, Builder.build(plot { density2d(line, x = { it.first }, y = { it.second }) }, Theme.KiteLight).layers.single().n, "points on one line draw nothing")
    }
}
