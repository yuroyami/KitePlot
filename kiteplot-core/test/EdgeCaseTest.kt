/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

@file:OptIn(ExperimentalKitePlotApi::class)

package io.github.yuroyami.kiteplot

import io.github.yuroyami.kiteplot.data.stream.TimeSeriesRing
import io.github.yuroyami.kiteplot.interact.PlotView
import io.github.yuroyami.kiteplot.interact.ViewRange
import io.github.yuroyami.kiteplot.interact.ViewRules
import io.github.yuroyami.kiteplot.interact.PlotAction
import io.github.yuroyami.kiteplot.pipeline.PlotPipeline
import io.github.yuroyami.kiteplot.scale.ScaleTransform
import io.github.yuroyami.kiteplot.scene.Group
import io.github.yuroyami.kiteplot.scene.PathItem
import io.github.yuroyami.kiteplot.scene.PointBatch
import io.github.yuroyami.kiteplot.scene.PolylineBatch
import io.github.yuroyami.kiteplot.scene.RectBatch
import io.github.yuroyami.kiteplot.scene.Scene
import io.github.yuroyami.kiteplot.scene.SceneItem
import io.github.yuroyami.kiteplot.scene.TextAnchor
import io.github.yuroyami.kiteplot.scene.TextRun
import io.github.yuroyami.kiteplot.scene.TriangleMesh
import io.github.yuroyami.kiteplot.stat.Bins
import io.github.yuroyami.kiteplot.stat.FunctionSampler
import io.github.yuroyami.kiteplot.stat.Loess
import io.github.yuroyami.kiteplot.theme.Theme
import kotlin.math.expm1
import kotlin.math.ln1p
import kotlin.math.log10
import kotlin.math.sqrt
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import kotlin.time.Instant

/** Inputs that once crashed the pipeline or drew a wrong plot. */
class EdgeCaseTest {
    private class Row(val x: Double, val y: Double, val group: String = "a")
    private enum class Size { Small, Large; override fun toString() = "size $name" }

    private val day = 86_400_000L
    private fun date(i: Int) = Instant.fromEpochMilliseconds(1_772_323_200_000L + i * day)
    private val pair = listOf(1.0 to 1.0, 2.0 to 2.0)

    private fun Scene.bars(): List<FloatArray> = layers.first { it.id == "marks" }.items.filterIsInstance<RectBatch>()
        .flatMap { b -> (0 until b.rects.size / 4).map { b.rects.copyOfRange(it * 4, it * 4 + 4) } }

    private fun Scene.yLabels() = layers.flatMap { it.items }.filterIsInstance<TextRun>().filter { it.align == TextAnchor.Horizontal.End }.map { it.text }

    private fun assertFinite(items: List<SceneItem>, what: String) {
        for (item in items) {
            val v: FloatArray? = when (item) {
                is RectBatch -> item.rects
                is PolylineBatch -> item.points.copyOf(item.pointCount * 2)
                is PointBatch -> item.points
                is TriangleMesh -> item.vertices
                is PathItem -> item.path.bounds()?.let { floatArrayOf(it.left, it.top, it.right, it.bottom) }
                is Group -> { assertFinite(item.items, what); null }
                else -> null
            }
            if (v != null) assertTrue(v.all { it.isFinite() }, "$what has a position that is not finite in $item")
        }
    }

    @Test
    fun aListThatGrowsBetweenTwoPlotsBuildsEachTime() {
        val data = arrayListOf(0.0 to 0.0)
        val p = PlotPipeline()
        repeat(5) { k ->
            data += (k + 1.0) to k.toDouble()
            p.scene(plot { title = "${data.size} rows"; line(data, x = { it.first }, y = { it.second }) }, 300f, 200f)
        }
        assertEquals(5, p.buildRuns)
    }

    @Test
    fun aSpecKeepsTheRowsItWasMadeWith() {
        val data = arrayListOf(1.0 to 1.0, 2.0 to 2.0)
        val spec = plot { point(data, x = { it.first }, y = { it.second }) }
        data += 3.0 to 3.0
        val p = PlotPipeline()
        assertEquals(2, p.scene(spec, 300f, 200f).anchors().count { it.role == "point" })
        p.scene(plot { point(pair, x = { it.first }, y = { it.second }) }, 300f, 200f)
    }

    @Test
    fun everyMarkStaysFiniteOnALogAxisWithZeros() {
        val rows = listOf(Row(1.0, 0.0), Row(2.0, 5.0), Row(3.0, 20.0, "b"), Row(3.0, 2.0, "b"))
        val marks: Map<String, CartesianScope.() -> Unit> = mapOf(
            "stacked bar" to { bar(rows, x = { it.x.toString() }, y = { it.y }) { colorBy { it.group }; stack() } },
            "stacked area" to { area(rows, x = { it.x }, y = { it.y }) { colorBy { it.group }; stack() } },
            "error bar" to { errorbar(rows, x = { it.x }, y = { it.y + 1 }, low = { 0.0 }, high = { it.y + 2 }) },
            "candlestick" to { candlestick(rows, x = { it.x }, open = { it.y }, high = { it.y + 3 }, low = { 0.0 }, close = { it.y + 1 }) },
            "box plot" to { boxplot(rows, x = { it.group }, y = { it.y }) },
            "violin" to { violin(rows, x = { it.group }, y = { it.y }) },
            "line" to { line(rows, x = { it.x }, y = { it.y }) },
            "point" to { point(rows, x = { it.x }, y = { it.y }) },
            "contour" to { contour(ValueGrid.of(4, 4) { c, r -> c * r }, filled = true) },
        )
        for ((name, mark) in marks) {
            val scene = PlotPipeline().scene(plot { yAxis { log() }; mark() }, 400f, 300f)
            for (l in scene.layers) assertFinite(l.items, name)
            assertTrue(scene.anchors().all { it.bounds.top.isFinite() && it.bounds.bottom.isFinite() }, name)
        }
    }

    @Test
    fun aFunctionDrawsOnATimeAxisAndNotOnCategories() {
        val p = PlotPipeline()
        val scene = p.scene(plot { line((0..5).toList(), x = { date(it) }, y = { it.toDouble() }); function { 2.0 } }, 300f, 200f)
        assertEquals(2, scene.layers.first { it.id == "marks" }.items.filterIsInstance<PolylineBatch>().size)
        val e = assertFailsWith<PlotSpecException> {
            p.scene(plot { bar(listOf("a" to 1.0), x = { it.first }, y = { it.second }); function { it } }, 300f, 200f)
        }
        assertTrue("categories" in e.message!!)
    }

    @Test
    fun aFunctionOnALogAxisFollowsTheCurve() {
        val f = { x: Double -> 1 / sqrt(1 + (x / 10) * (x / 10)) }
        val (xs, ys) = FunctionSampler.sample(f, 1.0, 1e6, 400, ScaleTransform.log())
        for (at in listOf(3.0, 50.0, 700.0)) {
            val k = xs.indexOfFirst { it >= at }
            val drawn = ys[k - 1] + (ys[k] - ys[k - 1]) * (log10(at) - log10(xs[k - 1])) / (log10(xs[k]) - log10(xs[k - 1]))
            assertEquals(f(at), drawn, 1e-3, "at $at")
        }
    }

    @Test
    fun categoryColorsAndNumberColorsWorkInOnePlot() {
        val rows = listOf(Row(1.0, 1.0, "a"), Row(2.0, 2.0, "b"))
        val points: CartesianScope.() -> Unit = { point(rows, x = { it.x }, y = { it.y }) { colorBy { it.group } } }
        val lines: CartesianScope.() -> Unit = { contour(ValueGrid.of(3, 3) { c, r -> c + r }) }
        for (order in listOf(listOf(points, lines), listOf(lines, points))) {
            val p = PlotPipeline()
            val scene = p.scene(plot { order.forEach { it() } }, 300f, 200f)
            assertEquals(2, scene.layers.first { it.id == "marks" }.items.filterIsInstance<PointBatch>().flatMap { it.fills.toList() }.distinct().size)
            assertEquals(listOf("a", "b"), p.last!!.legend.map { it.series })
        }
    }

    @Test
    fun sizeByWithAStatThatMakesRowsIsAClearError() {
        val more = Stat("more") { _, _ -> StatResult(DoubleArray(9) { it.toDouble() }, DoubleArray(9) { it.toDouble() }) }
        val e = assertFailsWith<PlotSpecException> {
            PlotPipeline().scene(plot { point(pair, x = { it.first }, y = { it.second }) { sizeBy { it.second }; stat(more) } }, 300f, 200f)
        }
        assertTrue("sizeBy" in e.message!!)
    }

    @Test
    fun aCustomMarkCanLoseARowInAnAnimation() {
        val dot = markOf<Row>("dot") { draw { r, x, y -> circle(x, y, 1f + r.y.toFloat()) } }
        fun s(rows: List<Row>) = plot { mark(dot, rows, x = { it.x }, y = { it.y }) { name = "d" } }
        PlotPipeline().tween(s(listOf(Row(1.0, 1.0), Row(2.0, 2.0), Row(3.0, 3.0))), s(listOf(Row(1.0, 1.0), Row(3.0, 3.0))), 0.5, 300f, 200f)
    }

    @Test
    fun aSecondAxisBlockAddsToTheFirst() {
        val spec = plot {
            xAxis { title = "Day"; limits(0.0, 10.0) }
            xAxis { reverse() }
            point(listOf(1.0), x = { it }, y = { it })
        }
        assertEquals("Day", spec.x.title.toString())
        assertEquals(10.0, spec.x.max)
        assertTrue(spec.x.reversed)
    }

    @Test
    fun aDeepZoomStopsInsteadOfFailing() {
        val times = plot { line((0..60).toList(), x = { Instant.fromEpochMilliseconds(1_772_323_200_000L + it * 1000L) }, y = { it.toDouble() }) }
        val numbers = plot { line((0..60).toList(), x = { 1e15 + it }, y = { it.toDouble() }) }
        for (spec in listOf(times, numbers)) {
            val p = PlotPipeline()
            p.scene(spec, 400f, 300f)
            var view = PlotView.Initial
            repeat(60) {
                view = view.reduce(PlotAction.ZoomAt(3.0, 0.37, 0.4), p.last!!.axes, ViewRules(minSpan = 1e-15))
                p.scene(spec, 400f, 300f, view = view)
            }
        }
    }

    @Test
    fun theYFitReadsOnlyTheLayersOfItsAxis() {
        val rows = (0..30).map { Row(it.toDouble(), it.toDouble()) }
        val scene = PlotPipeline().scene(
            plot { line(rows, x = { it.x }, y = { it.y }); secondaryY { line(rows, x = { it.x }, y = { it.y + 1000 }) } }, 400f, 300f,
            view = PlotView(x = ViewRange(6.0, 24.0)),
        )
        assertTrue(scene.yLabels().all { it.toDouble() < 100 }, "left labels ${scene.yLabels()}")
    }

    @Test
    fun dateBarsStayInsideThePanelAndDodge() {
        val rows = (0..2).flatMap { i -> listOf(Triple(i, 1.0, "a"), Triple(i, 2.0, "b")) }
        val p = PlotPipeline()
        val bars = p.scene(plot { bar(rows, x = { date(it.first) }, y = { it.second }) { colorBy { it.third }; dodge() } }, 400f, 300f).bars()
        assertEquals(6, bars.map { it[0] }.distinct().size)
        assertTrue(bars.minOf { it[0] } >= p.last!!.panel.left && bars.maxOf { it[2] } <= p.last!!.panel.right)
        val sorted = bars.sortedBy { it[0] }
        for (k in 1 until sorted.size) assertTrue(sorted[k][0] >= sorted[k - 1][2] - 0.01f, "bars overlap")
    }

    @Test
    fun barsWithNearlyEqualXKeepTheirWidth() {
        val bars = PlotPipeline().scene(plot { bar(listOf(0.1 + 0.2 to 1.0, 0.3 to 2.0, 0.6 to 3.0), x = { it.first }, y = { it.second }) }, 400f, 300f).bars()
        assertTrue(bars.all { it[2] - it[0] > 50f })
    }

    @Test
    fun barsOnASymlogAxisStartAtZero() {
        val p = PlotPipeline()
        val bars = p.scene(plot { yAxis { transform(ScaleTransform.symlog()) }; bar(listOf("a" to 10.0, "b" to 100.0), x = { it.first }, y = { it.second }) }, 400f, 300f).bars()
        val heights = bars.map { it[3] - it[1] }
        assertEquals(log10(11.0) / log10(101.0), (heights[0] / heights[1]).toDouble(), 0.01)
    }

    @Test
    fun aHiddenBarSeriesIsNotDrawn() {
        val rows = listOf(Triple("x", "A", 5.0), Triple("x", "B", 2.0))
        val spec = plot { bar(rows, x = { it.first }, y = { it.third }) { colorBy { it.second }; dodge() } }
        val view = PlotView(hidden = setOf("A"))
        assertEquals(1, PlotPipeline().scene(spec, 400f, 300f, view = view).bars().size)
    }

    @Test
    fun aSharedTooltipHasOneRowForEachSeriesOfALayer() {
        val rows = listOf("a", "b", "c").flatMapIndexed { k, g -> (0..4).map { Row(it.toDouble(), it + k * 10.0, g) } }
        val p = PlotPipeline()
        p.scene(plot { line(rows, x = { it.x }, y = { it.y }) { colorBy { it.group } } }, 400f, 300f)
        assertEquals(3, p.last!!.atX(p.last!!.panel.left + p.last!!.panel.width / 2).size)
    }

    @Test
    fun ticksFollowTheTransformAndNotItsName() {
        fun labels(rows: List<Pair<Double, Double>>, t: ScaleTransform) =
            PlotPipeline().scene(plot { yAxis { transform(t) }; line(rows, x = { it.first }, y = { it.second }) }, 400f, 300f).yLabels()
        assertTrue(labels(listOf(1.0 to 0.01, 2.0 to 0.99), ScaleTransform.Logit).any { it.toDouble() in 0.4..0.6 })
        val log1p = object : ScaleTransform() {
            override val name = "log1p"
            override fun forward(value: Double) = ln1p(value)
            override fun inverse(value: Double) = expm1(value)
        }
        assertTrue(labels(listOf(1.0 to 0.0, 2.0 to 100.0), log1p).size >= 2)
    }

    @Test
    fun aUserNameWinsOverAnAutomaticName() {
        val spec = plot {
            line(pair, x = { it.first }, y = { it.second })
            line(pair, x = { it.first }, y = { it.second }) { name = "line 1" }
            line(pair, x = { it.first }, y = { it.second }) { name = "line 4" }
            line(pair, x = { it.first }, y = { it.second })
        }
        assertEquals(4, spec.layers.map { it.name }.distinct().size)
        assertEquals(listOf("line 1", "line 4"), spec.layers.slice(1..2).map { it.name })
        assertFailsWith<PlotSpecException> {
            plot { repeat(2) { line(pair, x = { it.first }, y = { it.second }) { name = "same" } } }
        }
        plot { qq(listOf(1.0, 2.0, 3.0), y = { it }) { name = "Residuals" } }
    }

    @Test
    fun facetsUseTheNameOfAnEnum() {
        val f = facetWrap(listOf(Size.Large to 1.0, Size.Small to 2.0), by = { it.first }) { rows -> point(rows, x = { it.second }, y = { it.second }) }
        assertEquals(2, f.panels.size)
    }

    @Test
    fun equalSettingsMakeEqualSpecs() {
        fun themed(width: Float) = plot { theme = Theme.KiteLight.copy(lineWidth = width) }
        assertEquals(themed(3f), themed(3f))
        assertEquals(themed(3f).hashCode(), themed(3f).hashCode())
        assertNotEquals(themed(3f), themed(4f))
        val f = { x: Double -> x * x }
        assertNotEquals(plot { function(points = 5, f = f) }, plot { function(points = 500, f = f) })
    }

    @Test
    fun aDashNeedsALength() {
        assertFailsWith<IllegalArgumentException> { plot { line(pair, x = { it.first }, y = { it.second }) { dash() } } }
        assertFailsWith<IllegalArgumentException> { plot { line(pair, x = { it.first }, y = { it.second }) { dash(0f, 0f) } } }
    }

    @Test
    fun aSmallRingHoldsWhatItPromises() {
        val ring = TimeSeriesRing(60)
        for (i in 0 until 1000) ring.append(i.toLong(), i.toFloat())
        assertEquals(1000L - ring.capacity, ring.seqAt(0))
        val lo = FloatArray(4)
        val hi = FloatArray(4)
        assertEquals(999L, ring.minMax(0, 960, 1000, 4, lo, hi))
        assertEquals(listOf(960f, 970f, 980f, 990f), lo.toList())
    }

    @Test
    fun loessStaysInRangeWithFewDistinctX() {
        for (levels in 1..5) {
            val rnd = Random(levels)
            val x = DoubleArray(200) { 1.0 + rnd.nextInt(levels) }
            val y = DoubleArray(200) { x[it] * 1.5 + rnd.nextDouble() * 3 }
            val fit = Loess(x, y)
            var at = 1.0
            while (at <= levels) {
                val v = fit.at(at)
                assertTrue(v in y.min() - 1..y.max() + 1, "$levels levels at $at gives $v")
                at += 0.05
            }
        }
    }

    @Test
    fun aHistogramWithEqualQuartilesHasMoreThanOneBin() {
        val values = DoubleArray(1000) { if (it < 800) 0.0 else it / 7.3 }
        assertEquals(11, Bins.compute(values).binCount)
    }
}
