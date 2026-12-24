/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot

import io.github.yuroyami.kiteplot.color.PlotColor
import io.github.yuroyami.kiteplot.interact.Motion
import io.github.yuroyami.kiteplot.pipeline.PlotPipeline
import io.github.yuroyami.kiteplot.scene.PointBatch
import io.github.yuroyami.kiteplot.scene.PolylineBatch
import io.github.yuroyami.kiteplot.scene.RectBatch
import io.github.yuroyami.kiteplot.scene.Scene
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.days

@OptIn(ExperimentalKitePlotApi::class)
class TweenTest {
    private fun bars(vararg rows: Pair<String, Double>) = plot { bar(rows.toList(), x = { it.first }, y = { it.second }) { name = "sales" } }
    private fun Scene.marks() = layers.first { it.id == "marks" }.items

    @Test
    fun theEndsOfATweenAreThePlainScenes() {
        val from = bars("a" to 2.0, "b" to 3.0)
        val to = bars("a" to 4.0, "b" to 1.0)
        val p = PlotPipeline()
        assertEquals(p.scene(from, 400f, 300f).dump(), p.tween(from, to, 0.0, 400f, 300f).scene.dump())
        assertEquals(p.scene(to, 400f, 300f).dump(), p.tween(from, to, 1.0, 400f, 300f).scene.dump())
        assertEquals(2, p.buildRuns)
    }

    @Test
    fun aBarAtHalfwayIsBetweenItsEnds() {
        val from = bars("a" to 2.0, "b" to 3.0)
        val to = bars("a" to 4.0, "b" to 1.0)
        val p = PlotPipeline()
        fun topOf(scene: Scene, i: Int) = (scene.marks().single() as RectBatch).rects[i * 4 + 1]
        val start = p.scene(from, 400f, 300f)
        val end = p.scene(to, 400f, 300f)
        val mid = p.tween(from, to, 0.5, 400f, 300f).scene
        for (i in 0..1) {
            val lo = minOf(topOf(start, i), topOf(end, i))
            val hi = maxOf(topOf(start, i), topOf(end, i))
            assertTrue(topOf(mid, i) > lo && topOf(mid, i) < hi, "bar $i top ${topOf(mid, i)} is not between $lo and $hi")
        }
    }

    @Test
    fun staggeredBarsStartFromLeftToRightAndEndInTime() {
        val names = List(40) { "n$it" }
        val from = bars(*names.map { it to 1.0 }.toTypedArray())
        val to = bars(*names.map { it to 3.0 }.toTypedArray(), "z" to 4.0)
        val p = PlotPipeline()
        // How far each bar is on its way, from the height of the box against its scale: the axis moves too.
        fun shares(progress: Double): List<Float> {
            val r = p.tween(from, to, progress, 800f, 300f, stagger = true).scene.marks().single() as RectBatch
            return (0 until 40).map { r.rects[it * 4 + 3] - r.rects[it * 4 + 1] }
        }
        val middle = shares(0.5)
        assertTrue(middle.zipWithNext().all { (a, b) -> a >= b - 0.01f }, "a bar on the left is further: $middle")
        assertTrue(middle.first() > middle.last() * 1.5f, "$middle")
        val end = shares(0.999)
        assertTrue(end.max() - end.min() < 1f, "all end with the animation: $end")
        // A plain animation keeps every bar at one height.
        val plain = p.tween(from, to, 0.5, 800f, 300f).scene.marks().single() as RectBatch
        assertEquals(1, (0 until 40).map { plain.rects[it * 4 + 1] }.distinct().size)
    }

    @Test
    fun rowsThatComeFadeInAndRowsThatGoFadeOut() {
        val from = bars("a" to 2.0, "b" to 2.0)
        val to = bars("b" to 2.0, "c" to 2.0)
        val rects = PlotPipeline().tween(from, to, 0.5, 400f, 300f).scene.marks().single() as RectBatch
        assertEquals(3, rects.count)
        // New rows first (b, c), then the row that leaves (a).
        val alphas = (0 until 3).map { (rects.fills[it] ushr 24) and 0xFF }
        assertEquals(255, alphas[0])
        assertTrue(abs(alphas[1] - 128) <= 2 && abs(alphas[2] - 128) <= 2, "alphas $alphas")
    }

    @Test
    fun aLineMorphsWhenItsKeysMatchAndCrossFadesWhenTheyDoNot() {
        val xs = (0..9).map { it.toDouble() }
        val up = plot { line(xs, x = { it }, y = { it }) { name = "trend" } }
        val down = plot { line(xs, x = { it }, y = { 9 - it }) { name = "trend" } }
        val shifted = plot { line(xs, x = { it + 0.5 }, y = { it }) { name = "trend" } }
        val p = PlotPipeline()
        val morph = p.tween(up, down, 0.5, 400f, 300f).scene.marks().filterIsInstance<PolylineBatch>()
        assertEquals(1, morph.size)
        // Halfway between rising and falling, the line is flat.
        val ys = (0 until morph[0].pointCount).map { morph[0].points[it * 2 + 1] }
        assertTrue(ys.max() - ys.min() < 0.5f, "a morphed line spans ${ys.max() - ys.min()}")
        val fade = p.tween(up, shifted, 0.5, 400f, 300f).scene.marks().filterIsInstance<PolylineBatch>()
        assertEquals(2, fade.size)
        fade.forEach { assertTrue(abs(it.stroke.color.alpha - 128) <= 2, "alpha ${it.stroke.color.alpha}") }
    }

    @Test
    fun colorsMoveThroughOklab() {
        val red = PlotColor.rgb(0xD00000)
        val blue = PlotColor.rgb(0x0000D0)
        val from = plot { point(listOf(1.0), x = { it }, y = { it }) { name = "p"; color(red) } }
        val to = plot { point(listOf(1.0), x = { it }, y = { it }) { name = "p"; color(blue) } }
        val fill = (PlotPipeline().tween(from, to, 0.5, 300f, 200f).scene.marks().single() as PointBatch).fills[0]
        assertEquals(red.toOklab().lerp(blue.toOklab(), 0.5).toColor().argb, fill)
    }

    @Test
    fun theEasingCurveStartsFastAndEndsSlow() {
        assertEquals(0.0, Motion.fastOutSlowIn(0.0), 1e-9)
        assertEquals(1.0, Motion.fastOutSlowIn(1.0), 1e-9)
        // cubic-bezier(0.4, 0, 0.2, 1) at 0.5 is 0.775561, found by plain bisection.
        assertEquals(0.7756, Motion.fastOutSlowIn(0.5), 1e-3)
        val samples = (0..100).map { Motion.fastOutSlowIn(it / 100.0) }
        assertTrue(samples.zipWithNext().all { (a, b) -> b >= a })
    }

    @Test
    fun aPlotCanTurnIntoOneWithOtherKindsOfAxes() {
        val day = kotlin.time.Instant.parse("2026-01-05T00:00:00Z")
        val times = plot { line(listOf(0, 1, 2), x = { day + it.days }, y = { it * 2.0 }) { name = "old" } }
        val numbers = plot { line(listOf(3.0, 4.0, 5.0), x = { it }, y = { it }) { name = "new" } }
        val names = bars("a" to 2.0, "b" to 3.0)
        val pie = polarPlot { bar(listOf("a", "b"), x = { it }, y = { 1.0 }) }
        val kinds = listOf(times, numbers, names, pie)
        val pipeline = PlotPipeline()
        for (from in kinds) for (to in kinds) if (from !== to) {
            val scene = pipeline.tween(from, to, 0.5, 400f, 300f).scene
            assertTrue(scene.marks().isNotEmpty())
        }
        val labels = pipeline.tween(names, numbers, 0.5, 400f, 300f).scene.layers.first { it.id == "text" }.items
            .filterIsInstance<io.github.yuroyami.kiteplot.scene.TextRun>().map { it.text }
        assertTrue("a" !in labels && "b" !in labels, "names on a number axis: $labels")
    }

    @Test
    fun ticksFadeBetweenTheEndsAndSharedTicksStayOpaque() {
        val xs = listOf(0.0, 1.0, 2.0)
        val small = plot { line(xs, x = { it }, y = { it * 5 }) }
        val big = plot { line(xs, x = { it }, y = { it * 500 }) }
        val pipeline = io.github.yuroyami.kiteplot.pipeline.PlotPipeline()
        fun labels(progress: Double) = pipeline.tween(small, big, progress, 400f, 300f).scene.layers.first { it.id == "text" }.items
            .filterIsInstance<io.github.yuroyami.kiteplot.scene.TextRun>()
        val mid = labels(0.5)
        val faded = mid.filter { it.style.color.alpha < 255 }.map { it.text }
        assertTrue(faded.any { it == "10" } && faded.any { it == "200" }, "faded labels $faded")
        assertTrue(mid.first { it.text == "0" && it.x < 60f }.style.color.alpha == 255, "the shared 0 stays opaque")
        assertTrue(labels(0.0).none { it.style.color.alpha < 255 })
    }
}
