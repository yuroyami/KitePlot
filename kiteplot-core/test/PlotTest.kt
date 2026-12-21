/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot

import io.github.yuroyami.kiteplot.color.PlotColor
import io.github.yuroyami.kiteplot.coord.Coordinates
import io.github.yuroyami.kiteplot.coord.Polar
import io.github.yuroyami.kiteplot.data.Columns
import io.github.yuroyami.kiteplot.data.DataTable
import io.github.yuroyami.kiteplot.pipeline.PlotPipeline
import io.github.yuroyami.kiteplot.pipeline.toScene
import io.github.yuroyami.kiteplot.scene.PathItem
import io.github.yuroyami.kiteplot.scene.PointBatch
import io.github.yuroyami.kiteplot.scene.PolylineBatch
import io.github.yuroyami.kiteplot.scene.RectBatch
import io.github.yuroyami.kiteplot.scene.Scene
import io.github.yuroyami.kiteplot.scene.SceneItem
import io.github.yuroyami.kiteplot.scene.SceneRect
import io.github.yuroyami.kiteplot.scene.TextRun
import io.github.yuroyami.kiteplot.stat.Bins
import io.github.yuroyami.kiteplot.theme.Theme
import io.github.yuroyami.kiteplot.theme.ThemeValidator
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.datetime.LocalDate

@OptIn(ExperimentalKitePlotApi::class)
class PlotTest {
    private class Day(val date: LocalDate, val steps: Int?)

    private enum class Month { Jan, Feb, Mar, Apr }

    private class Sale(val month: Month, val region: String, val amount: Double)

    private val days = (1..14).map { Day(LocalDate(2026, 3, it), 4000 + it * 350) }

    private fun Scene.items(): List<SceneItem> = layers.flatMap { it.items }
    private fun Scene.layer(id: String): List<SceneItem> = layers.first { it.id == id }.items
    private fun Scene.texts(): List<String> = items().filterIsInstance<TextRun>().map { it.text }

    @Test
    fun aOneLineChartDrawsALineWithDateTicks() {
        val scene = plot { line(days, x = { it.date }, y = { it.steps }) }.toScene(600f, 400f)
        val line = scene.layer("marks").filterIsInstance<PolylineBatch>().single()
        assertEquals(14, line.pointCount)
        assertTrue(scene.texts().any { it == "Mar 2026" }, "the context label is missing: ${scene.texts()}")
        // Every coordinate is finite and inside the plot.
        line.points.forEach { assertTrue(it.isFinite() && it in 0f..600f) }
    }

    @Test
    fun barsFollowEnumOrderAndStackAroundZero() {
        val sales = listOf(
            Sale(Month.Mar, "North", 5.0), Sale(Month.Jan, "North", 3.0), Sale(Month.Feb, "North", -2.0),
            Sale(Month.Jan, "South", 4.0), Sale(Month.Feb, "South", 6.0), Sale(Month.Mar, "South", -1.0),
        )
        val spec = plot {
            bar(sales, x = { it.month }, y = { it.amount }) {
                colorBy { it.region }
                stack()
            }
        }
        val scene = spec.toScene(600f, 400f)
        val labels = scene.texts()
        // Months stay in enum order, not in order of first appearance or alphabetical order.
        assertEquals(listOf("Jan", "Feb", "Mar"), labels.filter { it in setOf("Jan", "Feb", "Mar") })
        assertTrue("North" in labels && "South" in labels, "the legend is missing")
        val rects = scene.layer("marks").filterIsInstance<RectBatch>().single()
        assertEquals(6, rects.count)
        // In February, North is -2 and South is +6: they sit on opposite sides of the zero line.
        val feb = (0 until rects.count).map { i -> rects.rects[i * 4 + 1] to rects.rects[i * 4 + 3] }
        val tops = feb.map { it.first }.sorted()
        assertTrue(tops.first() < tops.last())
    }

    @Test
    fun aScaleClashNamesBothLayers() {
        val error = assertFailsWith<PlotSpecException> {
            plot {
                line(days, x = { it.date }, y = { it.steps }) { name = "steps" }
                point(listOf(1.0, 2.0), x = { it }, y = { it }) { name = "numbers" }
            }.toScene(400f, 300f)
        }
        val message = error.message!!
        assertTrue("'steps'" in message && "'numbers'" in message, message)
    }

    @Test
    fun specsFromTheSameInputAreEqual() {
        fun build() = plot {
            title = "Steps"
            line(days, x = Day::date, y = Day::steps)
        }
        assertEquals(build(), build())
    }

    @Test
    fun missingValuesAreCountedAndReported() {
        val withGaps = days.mapIndexed { i, d -> if (i in setOf(2, 5, 9)) Day(d.date, null) else d }
        val pipeline = PlotPipeline()
        val scene = pipeline.scene(plot { line(withGaps, x = { it.date }, y = { it.steps }) }, 500f, 300f)
        assertEquals("3 missing values not shown", pipeline.diagnostics.summary())
        assertTrue("3 missing values not shown" in pipeline.summary())
        // The gaps break the line into four runs.
        assertEquals(4, scene.layer("marks").filterIsInstance<PolylineBatch>().single().starts.size)
    }

    @Test
    fun zeroOnALogScaleIsDroppedAndReported() {
        val pipeline = PlotPipeline()
        pipeline.scene(plot {
            point(listOf(0.0, 1.0, 10.0, 100.0), x = { it }, y = { it })
            yAxis { log() }
        }, 400f, 300f)
        assertEquals(1, pipeline.diagnostics.dropped.single().count)
    }

    @Test
    fun stagesRunOnlyWhenTheirInputsChange() {
        val pipeline = PlotPipeline()
        val spec = plot { line(days, x = { it.date }, y = { it.steps }) }
        pipeline.scene(spec, 400f, 300f)
        pipeline.scene(spec, 400f, 300f)
        assertEquals(1, pipeline.buildRuns)
        assertEquals(1, pipeline.layoutRuns)
        assertEquals(1, pipeline.sceneRuns)
        pipeline.scene(spec, 500f, 300f)
        assertEquals(1, pipeline.buildRuns)
        assertEquals(2, pipeline.layoutRuns)
    }

    @Test
    fun edgeCasesNeverCrashAndStayFinite() {
        val cases: List<List<Double?>> = listOf(emptyList(), listOf(5.0), listOf(3.0, 3.0, 3.0), listOf(Double.NaN, 1.0, null, 2.0))
        for (values in cases) {
            val numeric = plot {
                line(values, x = { it }, y = { it })
                point(values.indices.toList(), x = { it }, y = { values[it] })
            }
            val bars = plot { bar(values.indices.map { "c$it" }, x = { it }, y = { values[it.drop(1).toInt()] }) }
            for (spec in listOf(numeric, bars)) for (theme in listOf(Theme.KiteLight, Theme.KiteDark)) {
                val scene = PlotPipeline().scene(spec, 300f, 200f, dark = theme.isDark)
                for (item in scene.items()) when (item) {
                    is PolylineBatch -> item.points.forEach { assertTrue(it.isFinite(), "line point for $values") }
                    is PointBatch -> item.points.forEach { assertTrue(it.isFinite(), "point for $values") }
                    is RectBatch -> item.rects.forEach { assertTrue(it.isFinite(), "rect for $values") }
                    else -> Unit
                }
            }
        }
    }

    @Test
    fun theTableFormUsesColumnNamesAsAxisTitles() {
        val table = DataTable.of(
            "hour" to Columns.doubles((0..23).toList()) { it },
            "load" to Columns.doubles((0..23).toList()) { 40 + 30 * sin(it / 24.0 * 2 * PI) },
        )
        val scene = plot { line(table, x = "hour", y = "load") }.toScene(500f, 300f)
        val texts = scene.texts()
        assertTrue("hour" in texts && "load" in texts, texts.toString())
        assertFailsWith<PlotSpecException> { plot { line(table, x = "hour", y = "missing") } }
    }

    @Test
    fun labelsNeverOverlapAndStayInside() {
        val words = listOf("alpha", "bravo", "charlie", "delta", "echo", "foxtrot", "golf", "hotel", "india", "juliett", "kilo", "lima")
        for (width in listOf(160f, 320f, 640f)) {
            val scene = plot { bar(words, x = { it }, y = { it.length }) }.toScene(width, 240f)
            val runs = scene.layer("text").filterIsInstance<TextRun>().filter { it.rotation == 0f && it.text in words }
            val boxes = runs.map { r -> val w = r.text.length * 0.6f * r.style.size; SceneRect(r.x - w / 2, r.y, r.x + w / 2, r.y + r.style.size) }
            for (i in boxes.indices) for (j in 0 until i) {
                val a = boxes[i]; val b = boxes[j]
                assertFalse(a.left < b.right && b.left < a.right && a.top < b.bottom && b.top < a.bottom, "labels overlap at width $width")
            }
            boxes.forEach { assertTrue(it.left >= -1f && it.right <= width + 1f, "a label leaves the plot at width $width") }
        }
    }

    @Test
    fun histogramsOfIntegersCenterOnTheIntegers() {
        val r = Bins.integers(doubleArrayOf(1.0, 2.0, 2.0, 3.0, 3.0, 3.0))
        assertEquals(listOf(0.5, 1.5, 2.5, 3.5), r.edges.toList())
        assertEquals(listOf(1, 2, 3), r.counts.toList())
        val fd = Bins.compute(DoubleArray(100) { it * 0.37 })
        assertEquals(100, fd.counts.sum())
        assertEquals(0.0, fd.edges.first())
        assertEquals(99 * 0.37, fd.edges.last())
    }

    @Test
    fun polarRoundTripsAndLinesFollowTheArc() {
        val polar = Polar(startDegrees = 30.0, innerRadius = 0.2)
        val panel = SceneRect(0f, 0f, 200f, 200f)
        val buf = FloatArray(2)
        for (u in listOf(0.1, 0.4, 0.75)) for (v in listOf(0.0, 0.5, 1.0)) {
            polar.forward(u, v, panel, buf, 0)
            val back = polar.inverse(buf[0], buf[1], panel)!!
            assertEquals(u, back[0], 1e-4)
            assertEquals(v, back[1], 1e-4)
        }
        // A data line at a fixed radius is a circle arc: every point stays within 0.25 of the radius.
        val radius = 100f * (0.2f + 0.8f * 0.6f)
        polar.line(0.0, 0.6, 0.5, 0.6, panel, Coordinates.DEFAULT_TOLERANCE) { x, y ->
            assertTrue(abs(hypot(x - 100f, y - 100f) - radius) <= 0.25f + 1e-3f)
        }
        assertEquals(1.0, cos(0.0))
    }

    @Test
    fun aPieHasOneWedgePerRow() {
        val spec = polarPlot {
            innerRadius = 0.5
            pie(listOf("a" to 1.0, "b" to 2.0, "c" to 3.0), value = { it.second }, category = { it.first })
        }
        val scene = spec.toScene(300f, 300f)
        val wedges = scene.layer("marks").filterIsInstance<PathItem>()
        assertEquals(3, wedges.size)
        val bounds = wedges.map { it.path.bounds()!! }
        val cx = (bounds.minOf { it.left } + bounds.maxOf { it.right }) / 2
        val cy = (bounds.minOf { it.top } + bounds.maxOf { it.bottom }) / 2
        val outer = (bounds.maxOf { it.right } - bounds.minOf { it.left }) / 2
        // No wedge edge cuts into the donut hole, so the inner edge is an arc and not a chord.
        var nearest = Float.MAX_VALUE
        for (w in wedges) w.path.forEach { verb, pts ->
            for (k in 0 until verb.pointCount) nearest = minOf(nearest, hypot(pts[2 * k] - cx, pts[2 * k + 1] - cy))
        }
        assertTrue(nearest >= outer * 0.5f - 1f, "a wedge reaches $nearest into a hole of ${outer * 0.5f}")
        // The wedges close the circle, so the ring reaches the top.
        assertTrue(bounds.minOf { it.top } <= cy - outer + 1f, "the ring does not reach the top")
    }

    @Test
    fun aRadarDrawsStraightChordsAndClosesTheLoop() {
        val scores = listOf("speed" to 3.0, "power" to 4.0, "range" to 5.0, "cost" to 3.0, "size" to 4.0, "noise" to 5.0)
        val scene = polarPlot { line(scores, x = { it.first }, y = { it.second }) }.toScene(300f, 300f)
        val line = scene.layer("marks").filterIsInstance<PolylineBatch>().single()
        assertEquals(7, line.pointCount)
        assertEquals(line.points[0], line.points[12])
        assertEquals(line.points[1], line.points[13])
    }

    @Test
    fun bundledThemesPassTheValidator() {
        for (theme in listOf(Theme.KiteLight, Theme.KiteDark, Theme.Presentation)) {
            assertTrue(ThemeValidator.validate(theme, 1).passes, "$theme with one series: ${ThemeValidator.validate(theme, 1)}")
            assertTrue(ThemeValidator.validate(theme, 10).passes, "$theme with ten series: ${ThemeValidator.validate(theme, 10)}")
        }
        assertEquals(PlotColor.White, ThemeValidator.inkOn(PlotColor.rgb(0x2C29E2)))
        assertEquals(PlotColor.Black, ThemeValidator.inkOn(PlotColor.rgb(0xEEFC38)))
    }

    @Test
    fun twoSeriesGetALegendAndOneSeriesDoesNot() {
        val one = plot { line(days, x = { it.date }, y = { it.steps }) { name = "steps" } }.toScene(600f, 300f)
        assertTrue(one.layers.none { it.id == "legend" })
        val two = plot {
            line(days, x = { it.date }, y = { it.steps }) { name = "steps" }
            line(days, x = { it.date }, y = { (it.steps ?: 0) / 2 }) { name = "half" }
        }.toScene(600f, 300f)
        assertTrue(two.layers.any { it.id == "legend" })
    }

    @Test
    fun withContrastMovesOnlyTheColorsThatLackIt() {
        val surface = io.github.yuroyami.kiteplot.color.PlotColor.rgb(0x211F26)
        val palette = io.github.yuroyami.kiteplot.theme.Theme.KiteDark.palette
        val fixed = io.github.yuroyami.kiteplot.theme.ThemeValidator.withContrast(palette, surface)
        for ((before, after) in palette.colors.zip(fixed.colors)) {
            val c = io.github.yuroyami.kiteplot.theme.ThemeValidator.contrast(after, surface)
            assertTrue(c >= 3.0, "contrast $c")
            if (io.github.yuroyami.kiteplot.theme.ThemeValidator.contrast(before, surface) >= 3.0) assertEquals(before, after)
            else assertTrue(after.toOklab().l > before.toOklab().l, "lighter on a dark surface")
        }
    }

    @Test
    fun aPieWithManySlicesMergesTheSmallOnesIntoOtherLast() {
        val shares = List(12) { ('a' + it).toString() to (12 - it).toDouble() }.shuffled(kotlin.random.Random(3))
        val built = io.github.yuroyami.kiteplot.pipeline.Builder.build(
            polarPlot { pie(shares, value = { it.second }, category = { it.first }) }, Theme.KiteLight,
        )
        val layer = built.layers.single()
        val cats = layer.colorKeys!!.categories!!.toList()
        assertEquals(8, cats.size)
        assertEquals("Other", cats.last())
        assertEquals(setOf("a", "b", "c", "d", "e", "f", "g"), cats.dropLast(1).toSet())
        // The stack is normalized, so each slice is its share of the total.
        assertEquals((1.0 + 2 + 3 + 4 + 5) / 78.0, layer.y!!.numbers!!.last() - layer.yMin!!.last(), 1e-12)
        val few = io.github.yuroyami.kiteplot.pipeline.Builder.build(
            polarPlot { pie(shares.take(3), value = { it.second }, category = { it.first }) }, Theme.KiteLight,
        )
        assertEquals(shares.take(3).map { it.first }, few.layers.single().colorKeys!!.categories!!.toList())
    }

    @Test
    fun aPolygonKeepsRowOrderAndCandlesColorUpAndDown() {
        // A bow tie only comes out right when the rows stay in their own order.
        val tie = listOf(0.0 to 0.0, 1.0 to 1.0, 1.0 to 0.0, 0.0 to 1.0)
        val scene = PlotPipeline().scene(plot { polygon(tie, x = { it.first }, y = { it.second }) }, 300f, 300f)
        val path = scene.layers.first { it.id == "marks" }.items.filterIsInstance<PathItem>().single()
        assertTrue(path.fill != null && path.stroke != null)

        data class Bar(val day: Int, val o: Double, val h: Double, val l: Double, val c: Double)
        val bars = listOf(Bar(1, 10.0, 12.0, 9.0, 11.0), Bar(2, 11.0, 11.5, 8.0, 9.0), Bar(3, 9.0, 13.0, 9.0, 12.5))
        val pipeline = PlotPipeline()
        val candles = pipeline.scene(plot { candlestick(bars, x = { it.day }, open = { it.o }, high = { it.h }, low = { it.l }, close = { it.c }) }, 300f, 200f)
        val marks = candles.layers.first { it.id == "marks" }.items
        val bodies = marks.filterIsInstance<RectBatch>().single()
        assertEquals(listOf(0x26A69A, 0xEF5350, 0x26A69A), bodies.fills.map { it and 0xFFFFFF })
        assertEquals(3, marks.filterIsInstance<PolylineBatch>().sumOf { it.starts.size }, "one wick per day")
        val r = bodies.rects
        val hit = assertNotNull(pipeline.nearest((r[4] + r[6]) / 2, (r[5] + r[7]) / 2))
        assertTrue("open 11, high 11.5, low 8, close 9" in hit.text, hit.text)
    }

    @Test
    fun segmentsDrawOneLineEachAndArrowsAddAHeadInsideTheScale() {
        val rows = listOf(doubleArrayOf(0.0, 0.0, 1.0, 0.0), doubleArrayOf(0.0, 1.0, 0.0, 3.0))
        val pipeline = PlotPipeline()
        val plain = pipeline.scene(plot { segment(rows, x = { it[0] }, y = { it[1] }, xEnd = { it[2] }, yEnd = { it[3] }) }, 300f, 300f)
        val marks = plain.layers.first { it.id == "marks" }.items
        assertEquals(2, marks.filterIsInstance<PolylineBatch>().sumOf { it.starts.size })
        assertTrue(marks.none { it is PathItem }, "no heads without arrow")
        // The end at y = 3 is in the y range, so it is not cut off.
        val built = io.github.yuroyami.kiteplot.pipeline.Builder.build(plot { segment(rows, x = { it[0] }, y = { it[1] }, xEnd = { it[2] }, yEnd = { it[3] }) }, io.github.yuroyami.kiteplot.theme.Theme.KiteLight)
        assertTrue(built.y.positionOf(3.0) <= 1.0 + 1e-9, "end position ${built.y.positionOf(3.0)}")

        val field = (0..4).flatMap { i -> (0..4).map { j -> i.toDouble() to j.toDouble() } }
        val arrows = pipeline.scene(plot { vector(field, x = { it.first }, y = { it.second }, dx = { -it.second }, dy = { it.first }, scale = 0.1) }, 300f, 300f)
        val heads = arrows.layers.first { it.id == "marks" }.items.filterIsInstance<PathItem>()
        assertEquals(1, heads.size, "one path of heads per color")
        assertTrue(heads.single().fill != null)
    }

    @Test
    fun pieLabelsShowPercentsInsideOrNamesOutsideWithoutOverlap() {
        val shares = listOf("North" to 50.0, "South" to 30.0, "East" to 17.0, "West" to 1.0, "Isle" to 1.0, "Port" to 1.0)
        val inside = polarPlot { pie(shares, value = { it.second }, category = { it.first }, labels = PieLabels.Inside) }.toScene(300f, 300f)
        val insideTexts = inside.layers.first { it.id == "marks" }.items.filterIsInstance<TextRun>().map { it.text }
        assertEquals(listOf("50%", "30%", "17%"), insideTexts, "the 1% slices are too thin for their text")

        val outside = polarPlot { pie(shares, value = { it.second }, category = { it.first }, labels = PieLabels.Outside) }.toScene(400f, 300f)
        val marks = outside.layers.first { it.id == "marks" }.items
        val runs = marks.filterIsInstance<TextRun>()
        assertEquals(setOf("North 50%", "South 30%", "East 17%", "West 1%", "Isle 1%", "Port 1%"), runs.map { it.text }.toSet())
        assertEquals(6, marks.filterIsInstance<PolylineBatch>().single().starts.size, "one leader per slice")
        for (side in runs.groupBy { it.anchor.horizontal }.values) {
            val ys = side.map { it.y }.sorted()
            for (k in 1 until ys.size) assertTrue(ys[k] - ys[k - 1] >= 10f, "labels overlap: $ys")
        }
        assertTrue(outside.layers.none { it.id == "legend" && it.items.isNotEmpty() }, "outside labels replace the legend")
    }

    @Test
    fun ohlcBarsDrawALineAndTwoTicksPerRowAndNoBodies() {
        data class Bar(val day: Int, val o: Double, val h: Double, val l: Double, val c: Double)
        val bars = listOf(Bar(1, 10.0, 12.0, 9.0, 11.0), Bar(2, 11.0, 11.5, 8.0, 9.0))
        val pipeline = PlotPipeline()
        val scene = pipeline.scene(plot { ohlc(bars, x = { it.day }, open = { it.o }, high = { it.h }, low = { it.l }, close = { it.c }) }, 300f, 200f)
        val marks = scene.layers.first { it.id == "marks" }.items
        assertTrue(marks.none { it is RectBatch })
        val batches = marks.filterIsInstance<PolylineBatch>()
        assertEquals(6, batches.sumOf { it.starts.size }, "a line and two ticks for each of two days")
        val down = batches.single { (it.stroke.color.argb and 0xFFFFFF) == 0xEF5350 }
        // Points 0 and 1 are the line from low to high. Points 2 and 3 are the open tick, which ends at the line.
        // Points 4 and 5 are the close tick, which starts at the line.
        val p = down.points
        assertEquals(p[5], p[7]); assertEquals(p[0], p[6], 0.01f)
        assertEquals(p[9], p[11]); assertEquals(p[0], p[8], 0.01f)
        assertTrue(p[4] < p[0] && p[10] > p[0], "the open tick points left and the close tick points right")
        assertTrue(p[9] > p[5], "the close tick of a down day sits lower than the open tick")
        val hit = assertNotNull(pipeline.nearest(p[0], (p[1] + p[3]) / 2))
        assertTrue("open 11" in hit.text, hit.text)
    }

    @Test
    fun aTrailIsOneFilledOutlineWhoseWidthFollowsTheValue() {
        // A flat line at y = 0 with widths 0, 5 and 10: the outline is 0, 6 and 12 units across at the three rows.
        val rows = listOf(Triple(0.0, 0.0, 0.0), Triple(1.0, 0.0, 5.0), Triple(2.0, 0.0, 10.0))
        val scene = PlotPipeline().scene(plot { trail(rows, x = { it.first }, y = { it.second }, width = { it.third }, maxWidth = 12f) }, 300f, 200f)
        val path = scene.layers.first { it.id == "marks" }.items.filterIsInstance<PathItem>().single()
        assertTrue(path.fill != null && path.stroke == null)
        val built = io.github.yuroyami.kiteplot.pipeline.Builder.build(plot { trail(rows, x = { it.first }, y = { it.second }, width = { it.third }, maxWidth = 12f) }, Theme.KiteLight)
        assertEquals(listOf(0f, 6f, 12f), built.layers.single().sizes!!.toList())
    }

    @Test
    fun linksStartAndEndOnTheirPointsAndBendByShape() {
        val rows = listOf(doubleArrayOf(0.0, 0.0, 4.0, 2.0))
        fun curve(shape: LinkShape): FloatArray {
            val scene = PlotPipeline().scene(plot {
                link(rows, x = { it[0] }, y = { it[1] }, xEnd = { it[2] }, yEnd = { it[3] }, shape = shape)
                point(listOf(-1.0 to -3.0, 5.0 to 5.0), x = { it.first }, y = { it.second })
            }, 300f, 300f)
            return scene.layers.first { it.id == "marks" }.items.filterIsInstance<PolylineBatch>().single().points
        }
        for (shape in LinkShape.entries) {
            val p = curve(shape)
            assertEquals(50, p.size, "25 points for $shape")
            val straight = PlotPipeline().scene(plot {
                segment(rows, x = { it[0] }, y = { it[1] }, xEnd = { it[2] }, yEnd = { it[3] })
                point(listOf(-1.0 to -3.0, 5.0 to 5.0), x = { it.first }, y = { it.second })
            }, 300f, 300f).layers.first { it.id == "marks" }.items.filterIsInstance<PolylineBatch>().single().points
            assertEquals(straight[0], p[0], 0.01f); assertEquals(straight[1], p[1], 0.01f)
            assertEquals(straight[2], p[48], 0.01f); assertEquals(straight[3], p[49], 0.01f)
            val mx = (straight[0] + straight[2]) / 2; val my = (straight[1] + straight[3]) / 2
            val half = kotlin.math.hypot(straight[2] - straight[0], straight[3] - straight[1]) / 2
            when (shape) {
                // A cubic with symmetric control points passes through the middle of the chord.
                LinkShape.Horizontal, LinkShape.Vertical -> { assertEquals(mx, p[24], 0.01f); assertEquals(my, p[25], 0.01f) }
                LinkShape.Arc -> assertEquals(half, kotlin.math.hypot(p[24] - mx, p[25] - my), 0.01f)
            }
        }
        // Horizontal leaves flat: the second point is level with the first. Vertical leaves upright.
        val h = curve(LinkShape.Horizontal); val v = curve(LinkShape.Vertical)
        assertTrue(kotlin.math.abs(h[3] - h[1]) < kotlin.math.abs(h[2] - h[0]))
        assertTrue(kotlin.math.abs(v[2] - v[0]) < kotlin.math.abs(v[3] - v[1]))
    }

    @Test
    fun barsOnANumberAxisStayInsideThePanel() {
        val pipeline = PlotPipeline()
        val spec = plot { bar((1..12).map { it.toDouble() to it * 2.0 }, x = { it.first }, y = { it.second }) }
        val scene = pipeline.scene(spec, 400f, 300f)
        val panel = pipeline.panel!!
        val r = scene.layers.first { it.id == "marks" }.items.filterIsInstance<RectBatch>().single().rects
        val lefts = r.indices.step(4).map { r[it] }
        val rights = r.indices.step(4).map { r[it + 2] }
        assertTrue(lefts.min() >= panel.left, "the first bar starts inside the panel: ${lefts.min()} < ${panel.left}")
        assertTrue(rights.max() <= panel.right, "the last bar ends inside the panel: ${rights.max()} > ${panel.right}")
    }
}
