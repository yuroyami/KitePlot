/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot

import io.github.yuroyami.kiteplot.interact.MarkKey
import io.github.yuroyami.kiteplot.color.PlotColor
import io.github.yuroyami.kiteplot.pipeline.PlotPipeline
import io.github.yuroyami.kiteplot.scene.Group
import io.github.yuroyami.kiteplot.scene.PathItem
import io.github.yuroyami.kiteplot.scene.PolylineBatch
import io.github.yuroyami.kiteplot.scene.SemanticAnchor
import io.github.yuroyami.kiteplot.scene.TextRun
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ExtensionTest {
    private class Wind(val lon: Double, val lat: Double, val speedKn: Double, val fromDeg: Double)

    private val winds = listOf(Wind(1.0, 1.0, 10.0, 0.0), Wind(2.0, 2.0, 25.0, 90.0), Wind(3.0, 1.5, 40.0, 225.0))

    // A wind barb: a staff toward the wind, with one feather for each 10 knots.
    private val barb = markOf<Wind>("wind barb") {
        draw { w, x, y ->
            val a = (90.0 - w.fromDeg) * PI / 180
            val ex = x + 16f * cos(a).toFloat()
            val ey = y - 16f * sin(a).toFloat()
            line(x, y, ex, ey)
            repeat((w.speedKn / 10).toInt()) { k ->
                val t = 1f - k * 0.2f
                val fx = x + (ex - x) * t
                val fy = y + (ey - y) * t
                line(fx, fy, fx + 6f * cos(a + PI / 3).toFloat(), fy - 6f * sin(a + PI / 3).toFloat())
            }
            circle(x, y, 1.5f)
        }
        legendKey { box -> line(box.left, box.bottom, box.right, box.top) }
        describe { "wind ${it.speedKn.toInt()} kn from ${it.fromDeg.toInt()} degrees" }
        hitRadius(14f)
    }

    private fun spec() = plot {
        mark(barb, winds, x = { it.lon }, y = { it.lat }) { name = "Wind" }
        point(listOf(1.0 to 3.0), x = { it.first }, y = { it.second }) { name = "Station" }
    }

    @Test
    fun aWindBarbDrawsHitTestsShowsInTheLegendAndReads() {
        val pipeline = PlotPipeline()
        val scene = pipeline.scene(spec(), 400f, 300f)
        val marks = scene.layers.first { it.id == "marks" }.items
        // Feathers: 1, 2 and 4, plus a staff for each row.
        assertEquals(3 + 1 + 2 + 4, marks.filterIsInstance<PolylineBatch>().size)
        assertEquals(3, marks.filterIsInstance<PathItem>().size, "one dot for each row")

        val anchors = scene.layers.first { it.id == "semantics" }.items.filterIsInstance<SemanticAnchor>()
        val second = anchors.single { it.key == MarkKey("Wind", 1) }
        assertEquals("wind 25 kn from 90 degrees", second.label)
        val cx = (second.bounds.left + second.bounds.right) / 2
        val cy = (second.bounds.top + second.bounds.bottom) / 2
        val hit = assertNotNull(pipeline.last!!.nearest(cx + 10f, cy, radius = 4f), "the hit radius of the mark wins over the host's")
        assertEquals(MarkKey("Wind", 1), hit.key)
        assertEquals("wind 25 kn from 90 degrees", hit.text)

        val legend = scene.layers.first { it.id == "legend" }.items
        assertTrue(legend.filterIsInstance<Group>().single().items.single() is PolylineBatch, "the custom key draws")
        assertTrue(legend.filterIsInstance<TextRun>().any { it.text == "Wind" })
        val alone = PlotPipeline()
        alone.scene(plot { mark(barb, winds, x = { it.lon }, y = { it.lat }) }, 400f, 300f)
        assertTrue(alone.last!!.summary.startsWith("Wind barb plot."), alone.last!!.summary)
    }

    @Test
    fun hooksDrawBehindAndAboveTheMarksAtDataPositions() {
        var mapped: ScenePoint? = null
        var outside: ScenePoint? = ScenePoint(0f, 0f)
        val spec = plot {
            drawBehindPanel { rect(panel, fill = PlotColor(0x2000FF00)) }
            drawAbovePanel {
                mapped = at(2.0, 20.0)
                outside = at("not a number", 20.0)
                val p = at(2.0, 20.0)!!
                text("peak", p.x, p.y - 8f)
            }
            line(listOf(1.0 to 10.0, 2.0 to 20.0, 3.0 to 15.0), x = { it.first }, y = { it.second })
        }
        val pipeline = PlotPipeline()
        val scene = pipeline.scene(spec, 400f, 300f)
        val ids = scene.layers.map { it.id }
        assertTrue(ids.indexOf("grid") < ids.indexOf("behind") && ids.indexOf("behind") < ids.indexOf("marks") && ids.indexOf("marks") < ids.indexOf("above"), "$ids")
        val line = scene.layers.first { it.id == "marks" }.items.filterIsInstance<PolylineBatch>().single()
        val peak = assertNotNull(mapped)
        assertEquals(line.points[2], peak.x, 0.01f, "the hook maps data the way the line does")
        assertEquals(line.points[3], peak.y, 0.01f)
        assertNull(outside, "a value the scale cannot place maps to null")
        assertEquals(io.github.yuroyami.kiteplot.scene.Fill.Solid(PlotColor(0x2000FF00)), (scene.layers.first { it.id == "behind" }.items.single() as PathItem).fill)
        assertTrue(scene.layers.first { it.id == "above" }.items.any { it is TextRun && it.text == "peak" })
    }

    @Test
    fun hooksPlaceCategories() {
        var at: ScenePoint? = null
        val spec = plot {
            drawAbovePanel { at = at("b", 0.0) }
            bar(listOf("a" to 1.0, "b" to 2.0, "c" to 3.0), x = { it.first }, y = { it.second })
        }
        val pipeline = PlotPipeline()
        pipeline.scene(spec, 300f, 200f)
        val p = assertNotNull(at)
        val panel = pipeline.last!!.panel
        assertEquals((panel.left + panel.right) / 2, p.x, 1f, "the middle category sits in the middle")
    }

    @Test
    fun aPlotWithoutHooksKeepsItsLayers() {
        val scene = PlotPipeline().scene(plot { point(listOf(1.0 to 1.0), x = { it.first }, y = { it.second }) }, 200f, 100f)
        assertTrue(scene.layers.none { it.id == "behind" || it.id == "above" })
    }

    @Test
    fun aMarkWithoutADrawBlockIsRefused() {
        assertFailsWith<PlotSpecException> { markOf<Wind>("empty") { describe { "" } } }
    }

    private val spikes = markOf<Wind>("spikes") {
        drawAll {
            val lines = lines()
            val dots = points()
            val boxes = rects()
            for (i in 0 until size) if (isShown(i)) {
                lines.segment(x(i), y(i), x(i), panel.bottom)
                dots.add(x(i), y(i), 4f, color(i))
                boxes.add(x(i) - 1f, y(i) - 1f, x(i) + 1f, y(i) + 1f, color(i))
            }
        }
        describe { "spike of ${it.speedKn}" }
        includeZero()
    }

    @Test
    fun aBatchMarkDrawsHitTestsAndReads() {
        val pipeline = PlotPipeline()
        val scene = pipeline.scene(plot { mark(spikes, winds, x = { it.lon }, y = { it.speedKn }) { colorBy { it.lat.toString() } } }, 400f, 300f)
        val items = scene.layers.first { it.id == "marks" }.items
        val lines = items.filterIsInstance<PolylineBatch>().single()
        assertEquals(3, lines.lineCount)
        assertEquals(6, lines.pointCount)
        val dots = items.filterIsInstance<io.github.yuroyami.kiteplot.scene.PointBatch>().single()
        assertEquals(3, dots.count, "the arrays are longer than what is in use: ${dots.points.size}")
        assertEquals(3, (0 until 3).map { dots.fillAt(it) }.distinct().size, "each row has the color of its category")
        assertEquals(3, items.filterIsInstance<io.github.yuroyami.kiteplot.scene.RectBatch>().single().count)
        assertEquals("spike of 25.0", pipeline.last!!.nearest(dots.points[2], dots.points[3], 5f)!!.text)
        assertEquals(3, scene.layers.first { it.id == "semantics" }.items.filterIsInstance<SemanticAnchor>().count { it.label.startsWith("spike") })
        assertTrue(scene.layers.first { it.id == "text" }.items.filterIsInstance<TextRun>().any { it.text == "0" }, "includeZero widens the y axis")
    }

    @Test
    fun aBatchMarkKeepsItsMemoryForThreeFrames() {
        val pipeline = PlotPipeline()
        val spec = plot { mark(spikes, winds, x = { it.lon }, y = { it.speedKn }) }
        val frames = List(6) { pipeline.scene(spec, 400f + it, 300f).layers.first { l -> l.id == "marks" }.items.filterIsInstance<PolylineBatch>().single().points }
        assertTrue(frames[0] === frames[3] && frames[1] === frames[4], "every third frame reuses a batch")
        assertTrue(frames[0] !== frames[1] && frames[1] !== frames[2], "the scene before stays as it was drawn")
    }

    @Test
    fun aMarkHasOneDrawBlock() {
        assertFailsWith<PlotSpecException> { markOf<Wind>("both") { draw { _, _, _ -> }; drawAll { } } }
    }

    // A trapezoid: the panel gets narrower toward the top, as a floor that runs away from the viewer.
    private object Floor : io.github.yuroyami.kiteplot.coord.Coordinates {
        override val isLinear: Boolean get() = false
        private fun inset(v: Double, panel: io.github.yuroyami.kiteplot.scene.SceneRect) = panel.width * 0.25 * v
        override fun forward(u: Double, v: Double, panel: io.github.yuroyami.kiteplot.scene.SceneRect, out: FloatArray, offset: Int) {
            val inset = inset(v, panel)
            out[offset] = (panel.left + inset + u * (panel.width - 2 * inset)).toFloat()
            out[offset + 1] = (panel.bottom - v * panel.height).toFloat()
        }
        override fun inverse(x: Float, y: Float, panel: io.github.yuroyami.kiteplot.scene.SceneRect): DoubleArray {
            val v = (panel.bottom - y).toDouble() / panel.height
            val inset = inset(v, panel)
            return doubleArrayOf((x - panel.left - inset) / (panel.width - 2 * inset), v)
        }
    }

    @Test
    fun aUserCoordinateSystemPlacesMarksGridAndLabels() {
        val rows = listOf(0.0 to 0.0, 5.0 to 5.0, 10.0 to 10.0)
        val spec = plot {
            coordinates(Floor)
            xAxis { limits(0.0, 10.0) }
            yAxis { limits(0.0, 10.0) }
            point(rows, x = { it.first }, y = { it.second })
            bar(rows, x = { it.first }, y = { it.second }) { name = "Bars" }
        }
        val pipeline = PlotPipeline()
        val scene = pipeline.scene(spec, 400f, 300f)
        val panel = pipeline.last!!.panel
        val dots = scene.layers.first { it.id == "marks" }.items.filterIsInstance<io.github.yuroyami.kiteplot.scene.PointBatch>().single()
        val top = (0 until dots.count).minBy { dots.points[it * 2 + 1] }
        assertEquals(panel.right - panel.width * 0.25f, dots.points[top * 2], 0.01f, "the top right corner is a quarter further in")
        assertTrue(scene.layers.first { it.id == "grid" }.items.filterIsInstance<PolylineBatch>().single().lineCount >= 8)
        val labels = scene.layers.first { it.id == "text" }.items.filterIsInstance<TextRun>()
        assertEquals(2, labels.count { it.text.toDouble() == 0.0 }, "a zero for each axis: ${labels.map { it.text }}")
        assertTrue(scene.layers.first { it.id == "marks" }.clip is io.github.yuroyami.kiteplot.scene.Clip.Shape)
        assertTrue(scene.layers.first { it.id == "marks" }.items.any { it is PathItem }, "a bar is a bent shape and no box")
    }

    @Test
    fun aBuiltInSystemWorksAsOneOfYourOwn() {
        val rows = listOf(1.0 to 2.0, 2.0 to 3.0)
        fun marks(spec: PlotSpec) = PlotPipeline().scene(spec, 300f, 300f).layers.first { it.id == "marks" }.items.filterIsInstance<io.github.yuroyami.kiteplot.scene.PointBatch>().single().points.toList()
        val polar = plot { coordinates(io.github.yuroyami.kiteplot.coord.Polar()); point(rows, x = { it.first }, y = { it.second }) }
        assertEquals(marks(polarPlot { point(rows, x = { it.first }, y = { it.second }) }), marks(polar))
        val flipped = plot { coordinates(io.github.yuroyami.kiteplot.coord.Cartesian(flip = true)); point(rows, x = { it.first }, y = { it.second }) }
        assertEquals(marks(plot { flip(); point(rows, x = { it.first }, y = { it.second }) }), marks(flipped))
    }

    private class Reading(val t: Double, val v: Double, val site: String)

    // Doubles each y, and keeps only the first and the last row of each group.
    private val ends = Stat("ends") { x, y -> StatResult(doubleArrayOf(x.first(), x.last()), doubleArrayOf(2 * y.first(), 2 * y.last())) }

    @Test
    fun aStatRunsOncePerGroupAndKeepsItsColor() {
        val rows = listOf(Reading(3.0, 1.0, "a"), Reading(1.0, 5.0, "a"), Reading(2.0, 9.0, "a"), Reading(1.0, 2.0, "b"), Reading(4.0, 3.0, "b"))
        val seen = ArrayList<List<Double>>()
        val spy = Stat("spy") { x, y -> seen += x.toList(); StatResult(x, y) }
        PlotPipeline().scene(plot { line(rows, x = { it.t }, y = { it.v }) { colorBy { it.site }; stat(spy) } }, 300f, 200f)
        assertEquals(listOf(listOf(1.0, 2.0, 3.0), listOf(1.0, 4.0)), seen, "one call per group, sorted by x")

        val pipeline = PlotPipeline()
        val scene = pipeline.scene(plot { line(rows, x = { it.t }, y = { it.v }) { colorBy { it.site }; stat(ends) } }, 300f, 200f)
        val lines = scene.layers.first { it.id == "marks" }.items.filterIsInstance<PolylineBatch>()
        assertEquals(2, lines.size, "a line per group")
        assertEquals(2, lines.map { it.stroke.color }.distinct().size, "each group keeps its color")
        assertTrue(pipeline.last!!.summary.contains("highest 10"), pipeline.last!!.summary)
    }

    @Test
    fun aStatKeepsTimeOnX() {
        val day = 86_400_000L
        val rows = listOf(0L, 1L, 2L).map { kotlin.time.Instant.fromEpochMilliseconds(it * day) to it.toDouble() }
        var got: DoubleArray? = null
        val spec = plot {
            line(rows, x = { it.first }, y = { it.second }) { stat(Stat { x, y -> got = x; StatResult(x, y) }) }
        }
        val pipeline = PlotPipeline()
        pipeline.scene(spec, 300f, 200f)
        assertEquals(listOf(0.0, day.toDouble(), 2.0 * day), got!!.toList(), "times arrive as epoch milliseconds")
        assertTrue(pipeline.last!!.summary.contains("1970"), "x stays a time axis: ${pipeline.last!!.summary}")
    }

    @Test
    fun aStatOnCategoriesIsAClearError() {
        assertFailsWith<PlotSpecException> {
            PlotPipeline().scene(plot { line(listOf("a" to 1.0, "b" to 2.0), x = { it.first }, y = { it.second }) { stat(ends) } }, 200f, 100f)
        }
    }

    // A transform written outside the library: y squared.
    private object Square : io.github.yuroyami.kiteplot.scale.ScaleTransform() {
        override val name: String get() = "square"
        override fun forward(value: Double): Double = if (value >= 0) value * value else Double.NaN
        override fun inverse(value: Double): Double = kotlin.math.sqrt(value)
    }

    @Test
    fun aUserScaleTransformPlacesMarksAndTicks() {
        val spec = plot {
            yAxis { transform(Square); limits(0.0, 10.0) }
            point(listOf(1.0 to 5.0, 2.0 to 10.0, 3.0 to -1.0), x = { it.first }, y = { it.second })
        }
        val pipeline = PlotPipeline()
        val scene = pipeline.scene(spec, 400f, 300f)
        val panel = pipeline.last!!.panel
        val pts = scene.layers.first { it.id == "marks" }.items.filterIsInstance<io.github.yuroyami.kiteplot.scene.PointBatch>().single()
        assertEquals(2, pts.points.size / 2, "the negative value is dropped")
        assertEquals(panel.bottom - panel.height * 0.25f, pts.points[1], 0.5f, "5 squared is a quarter of 10 squared")
        assertTrue(pipeline.last!!.diagnostics.summary()?.isNotEmpty() == true, "the dropped value is reported")
        val labels = scene.layers.flatMap { it.items }.filterIsInstance<TextRun>().filter { it.align == io.github.yuroyami.kiteplot.scene.TextAnchor.Horizontal.End }
        assertTrue(labels.size >= 3, "the y axis has ticks: ${labels.map { it.text }}")
        assertTrue(labels.all { it.text.toDouble() in 0.0..10.0 })
    }
}
