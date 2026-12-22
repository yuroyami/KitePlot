/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot

import io.github.yuroyami.kiteplot.pipeline.FigurePipeline
import io.github.yuroyami.kiteplot.pipeline.PlotPipeline
import io.github.yuroyami.kiteplot.scene.Clip
import io.github.yuroyami.kiteplot.scene.Fill
import io.github.yuroyami.kiteplot.scene.Group
import io.github.yuroyami.kiteplot.scene.PathItem
import io.github.yuroyami.kiteplot.scene.PolylineBatch
import io.github.yuroyami.kiteplot.scene.Scene
import io.github.yuroyami.kiteplot.scene.SceneItem
import io.github.yuroyami.kiteplot.scene.SceneRect
import io.github.yuroyami.kiteplot.scene.TextRun
import io.github.yuroyami.kiteplot.scene.Transform
import io.github.yuroyami.kiteplot.theme.LineElement
import io.github.yuroyami.kiteplot.theme.Theme
import kotlin.math.pow
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Instant

/** The layout keeps every text inside the plot and leaves room for the marks. */
class LayoutTest {
    private class Row(val x: Double, val y: Double, val group: String)

    private val long = "A very long name that does not fit beside a small plot at all"
    private val rows = List(40) { Row(it.toDouble(), it * 1000.0, "series ${it % 8}") }

    // Every text of the scene with its box in scene units.
    private fun texts(scene: Scene): List<Pair<String, SceneRect>> {
        val out = ArrayList<Pair<String, SceneRect>>()
        fun walk(items: List<SceneItem>, t: Transform) {
            for (item in items) when (item) {
                is TextRun -> out += item.text to t.map(item.bounds())
                is Group -> walk(item.items, item.transform.then(t))
                else -> Unit
            }
        }
        for (layer in scene.layers) walk(layer.items, layer.transform)
        return out
    }

    private fun assertInside(scene: Scene, what: String) {
        for ((text, box) in texts(scene)) {
            val fits = box.left >= -1f && box.top >= -1f && box.right <= scene.width + 1f && box.bottom <= scene.height + 1f
            assertTrue(fits, "'$text' leaves the $what: ${box.left}, ${box.top}, ${box.right}, ${box.bottom}")
        }
    }

    private fun Scene.runs(layer: String) = layers.filter { it.id == layer }.flatMap { it.items }.filterIsInstance<TextRun>()

    private fun day(i: Int) = Instant.fromEpochMilliseconds(1_772_323_200_000L + i * 86_400_000L)

    private val specs: Map<String, PlotSpec> = mapOf(
        "many series" to plot {
            title = long; subtitle = long; caption = long
            line(rows, x = { it.x }, y = { it.y }) { colorBy { it.group } }
        },
        "long categories" to plot { bar(List(6) { "$long $it" to it + 1.0 }, x = { it.first }, y = { it.second }) },
        "long categories flipped" to plot { flip(); bar(List(6) { "$long $it" to it + 1.0 }, x = { it.first }, y = { it.second }) },
        "large numbers" to plot { line(List(9) { 1_234_567_001.0 + it to 9.87e12 + it }, x = { it.first }, y = { it.second }) },
        "time on both axes" to plot { point(List(9) { it }, x = { day(it) }, y = { day(it * 40) }) },
        "a second axis" to plot {
            yAxis { title = long }
            line(rows, x = { it.x }, y = { it.y })
            secondaryY({ title = long }) { line(rows, x = { it.x }, y = { it.y * 1e6 }) }
        },
        "a polar plot" to polarPlot { point(List(8) { "$long $it" to it + 1.0 }, x = { it.first }, y = { it.second }) },
        "a pie" to polarPlot { pie(List(5) { "$long $it" to it + 1.0 }, value = { it.second }, category = { it.first }) },
        "a color scale" to plot { point(rows, x = { it.x }, y = { it.y }) { colorBy { it.y } } },
    )

    @Test
    fun everyTextStaysInsideThePlot() {
        for ((what, spec) in specs) for ((w, h) in listOf(640f to 400f, 320f to 240f, 200f to 200f, 120f to 90f)) {
            assertInside(PlotPipeline().scene(spec, w, h), "plot of $what at $w by $h")
        }
    }

    @Test
    fun aTinyPlotStillShowsItsMarks() {
        for ((what, spec) in specs) for ((w, h) in listOf(80f to 20f, 40f to 40f, 24f to 12f, 6f to 6f)) {
            val pipeline = PlotPipeline()
            pipeline.scene(spec, w, h)
            val panel = pipeline.last!!.panel
            // A polar panel is square.
            val across = if (spec.coord is CoordSpec.Polar) minOf(w, h) else w
            assertTrue(panel.width >= across * 0.4f && panel.height >= minOf(h, across) * 0.4f, "$what at $w by $h has a panel of ${panel.width} by ${panel.height}")
        }
    }

    @Test
    fun aLongTitleWrapsAtItsSpaces() {
        val scene = PlotPipeline().scene(plot { title = long; line(rows, x = { it.x }, y = { it.y }) }, 260f, 300f)
        val lines = scene.runs("text").filter { it.text in long && it.text.length > 5 }
        assertTrue(lines.size >= 2, "${lines.map { it.text }}")
        assertEquals(long, lines.joinToString(" ") { it.text })
        assertTrue(lines.zipWithNext().all { (a, b) -> b.y > a.y && a.x == b.x })
    }

    @Test
    fun aLegendWithoutRoomCountsTheRest() {
        val many = List(200) { Row(it.toDouble(), it.toDouble(), "entry $it") }
        for (position in listOf(LegendPosition.Right, LegendPosition.Bottom, LegendPosition.Top, LegendPosition.Inside)) {
            val pipeline = PlotPipeline()
            val scene = pipeline.scene(plot { legend = position; point(many, x = { it.x }, y = { it.y }) { colorBy { it.group } } }, 500f, 300f)
            assertInside(scene, "plot with the legend at $position")
            val labels = scene.runs("legend").map { it.text }
            val rest = labels.last().removePrefix("+").toInt()
            assertEquals(200, labels.size - 1 + rest, "$position: $labels")
            assertTrue(labels.size > 5, "$position shows only $labels")
            assertTrue(pipeline.last!!.panel.width > 150f && pipeline.last!!.panel.height > 90f, "$position leaves ${pipeline.last!!.panel}")
        }
    }

    @Test
    fun aVerticalLegendStartsASecondColumn() {
        val some = List(20) { Row(it.toDouble(), it.toDouble(), "n$it") }
        val scene = PlotPipeline().scene(plot { point(some, x = { it.x }, y = { it.y }) { colorBy { it.group } } }, 640f, 220f)
        val runs = scene.runs("legend")
        assertEquals(20, runs.size)
        assertTrue(runs.map { it.x }.distinct().size in 2..3)
    }

    @Test
    fun theSharedLabelOfALeftTimeAxisShows() {
        val hours = List(10) { Instant.fromEpochMilliseconds(1_772_323_200_000L + it * 3_600_000L) }
        val spec = plot { point(hours.indices.toList(), x = { it }, y = { hours[it] }) }
        val scene = PlotPipeline().scene(spec, 400f, 300f)
        assertTrue(texts(scene).any { "2026" in it.first }, "${texts(scene).map { it.first }}")
        assertInside(scene, "plot")
    }

    @Test
    fun labelsAroundACircleNeverOverlap() {
        // The axis is a full turn, so its first and last tick meet at the top.
        val spec = polarPlot { line(List(37) { it * 10.0 }, x = { it }, y = { 1.0 + it / 360 }) }
        val labels = texts(PlotPipeline().scene(spec, 400f, 400f)).map { it.second }
        assertTrue(labels.size >= 3)
        for (i in labels.indices) for (j in 0 until i) {
            val a = labels[i]
            val b = labels[j]
            assertFalse(a.left < b.right && b.left < a.right && a.top < b.bottom && b.top < a.bottom, "two labels overlap")
        }
    }

    @Test
    fun polarMarksStopAtTheCircle() {
        val spec = polarPlot { radiusAxis { limits(0.0, 5.0) }; line(List(30) { it.toDouble() }, x = { it }, y = { it }) }
        val pipeline = PlotPipeline()
        val clip = pipeline.scene(spec, 400f, 400f).layers.first { it.id == "marks" }.clip
        val bounds = assertIs<Clip.Shape>(clip).path.bounds()!!
        val panel = pipeline.last!!.panel
        assertTrue(bounds.width in panel.width..panel.width + 20f, "the clip is ${bounds.width} wide and the panel ${panel.width}")
    }

    @Test
    fun theMinimalThemeHasNoTextOfItsOwn() {
        val bare = plot { theme = Theme.Minimal; line(rows, x = { it.x }, y = { it.y }) }
        assertEquals(emptyList(), texts(PlotPipeline().scene(bare, 300f, 200f)).map { it.first })
        val named = plot { theme = Theme.Minimal; title = "Load"; xAxis { title = "hour" }; line(rows, x = { it.x }, y = { it.y }) }
        assertEquals(setOf("Load", "hour"), texts(PlotPipeline().scene(named, 300f, 200f)).map { it.first }.toSet())
    }

    @Test
    fun aHiddenAxisTakesNoRoom() {
        fun panel(hidden: Boolean) = PlotPipeline().also { p ->
            p.scene(plot { yAxis { title = "Speed"; if (hidden) hide() }; line(rows, x = { it.x }, y = { it.y }) }, 400f, 300f)
        }.last!!.panel
        assertTrue(panel(hidden = true).left < 12f, "the hidden axis leaves ${panel(hidden = true).left}")
        assertTrue(panel(hidden = false).left > 40f)
    }

    @Test
    fun aLogAxisHasMinorTicksAndAnEvenAxisHasNone() {
        fun ticks(isLog: Boolean): Int {
            val spec = plot { if (isLog) yAxis { log() }; xAxis { hide() }; line(List(5) { it }, x = { it }, y = { 10.0.pow(it) }) }
            return PlotPipeline().scene(spec, 400f, 300f).layers.first { it.id == "axes" }.items.filterIsInstance<PolylineBatch>().sumOf { it.starts.size }
        }
        assertTrue(ticks(isLog = true) > 25, "${ticks(isLog = true)}")
        assertTrue(ticks(isLog = false) < 12, "${ticks(isLog = false)}")
    }

    @Test
    fun aThemeCanShowTheMinorGrid() {
        fun lines(theme: Theme): Int = PlotPipeline().scene(plot { this.theme = theme; line(rows, x = { it.x }, y = { it.y }) }, 400f, 300f)
            .layers.first { it.id == "grid" }.items.filterIsInstance<PolylineBatch>().sumOf { it.starts.size }
        val plain = Theme.KiteLight.copy(gridMinor = LineElement.None)
        assertTrue(lines(plain.copy(gridMinor = plain.gridMajor)) > lines(plain) * 2)
    }

    @Test
    fun anAreaCanFadeToItsLowerEdge() {
        val points = listOf(0.0 to 2.0, 1.0 to 4.0)
        fun fill(spec: PlotSpec) = PlotPipeline().scene(spec, 400f, 300f).layers.first { it.id == "marks" }.items.filterIsInstance<PathItem>().single().fill
        val even = assertIs<Fill.Solid>(fill(plot { area(points, x = { it.first }, y = { it.second }) }))
        val faded = assertIs<Fill.LinearGradient>(fill(plot { area(points, x = { it.first }, y = { it.second }) { fade() } }))
        assertEquals(even.color.argb, faded.colors.first(), "the fade starts with the color of the even fill")
        assertEquals(0, faded.colors.last() ushr 24)
        assertTrue(faded.y1 > faded.y0 && faded.x0 == faded.x1, "it runs down")
        val flipped = assertIs<Fill.LinearGradient>(fill(plot { flip(); area(points, x = { it.first }, y = { it.second }) { fade(0.2f) } }))
        assertTrue(flipped.x1 < flipped.x0 && flipped.y0 == flipped.y1, "on a flipped plot it runs to the left")
        assertTrue(plot { area(points, x = { it.first }, y = { it.second }) { fade() } } != plot { area(points, x = { it.first }, y = { it.second }) })
    }

    @Test
    fun theTextsOfAFigureStayInside() {
        val fig = figure(2, 2) {
            title = "$long $long"
            for (r in 0..1) for (c in 0..1) panel(r, c) { subtitle = long; line(rows, x = { it.x }, y = { it.y * 10.0.pow(3 * r) }) { colorBy { it.group } } }
        }
        for ((w, h) in listOf(800f to 600f, 400f to 300f)) assertInside(FigurePipeline().scene(fig, w, h), "figure at $w by $h")
    }
}
