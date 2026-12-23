/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.hierarchy

import io.github.yuroyami.kiteplot.ExperimentalKitePlotApi
import io.github.yuroyami.kiteplot.pipeline.toScene
import io.github.yuroyami.kiteplot.plot
import io.github.yuroyami.kiteplot.scene.TextRun
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class SetChartsTest {
    private fun shared(a: SetCircle, b: SetCircle) = lens(a.radius, b.radius, hypot(a.x - b.x, a.y - b.y))

    @Test
    fun theSharedAreaOfTwoCirclesIsRight() {
        // Counts points on a fine grid, which does not use the formula.
        for ((r, s, d) in listOf(Triple(2.0, 1.0, 1.5), Triple(1.0, 1.0, 0.3), Triple(3.0, 0.5, 2.7), Triple(1.0, 2.0, 2.9))) {
            val step = 0.004
            var n = 0
            var x = -r
            while (x < r) {
                var y = -r
                while (y < r) {
                    if (hypot(x, y) < r && hypot(x - d, y) < s) n++
                    y += step
                }
                x += step
            }
            assertEquals(n * step * step, lens(r, s, d), 0.02)
        }
    }

    @Test
    fun areasShowTheSizesOfTwoSets() {
        val rnd = Random(4)
        repeat(100) {
            val a = List(rnd.nextInt(1, 200)) { rnd.nextInt(300) }.toSet()
            val b = List(rnd.nextInt(1, 200)) { rnd.nextInt(300) }.toSet()
            val (p, q) = euler(mapOf("a" to a, "b" to b))
            assertEquals(a.size.toDouble(), PI * p.radius * p.radius, 1e-9)
            assertEquals((a intersect b).size.toDouble(), shared(p, q), 0.01)
        }
    }

    @Test
    fun threeSetsShareTheRightAreas() {
        val sets = mapOf("a" to (0 until 100).toSet(), "b" to (60 until 150).toSet(), "c" to ((90 until 110) + (140 until 200) + (0 until 20)).toSet())
        val circles = euler(sets)
        for (i in 0..2) for (j in 0 until i) {
            val want = (sets.getValue(circles[i].name) intersect sets.getValue(circles[j].name)).size
            assertEquals(want.toDouble(), shared(circles[i], circles[j]), 0.1)
        }
    }

    @Test
    fun setsApartAndSetsInsideLookLikeIt() {
        val c = euler(mapOf("all" to (0 until 100).toSet(), "some" to (0 until 20).toSet(), "other" to (200 until 230).toSet(), "none" to emptySet<Int>())).associateBy { it.name }
        fun apart(a: String, b: String) = hypot(c.getValue(a).x - c.getValue(b).x, c.getValue(a).y - c.getValue(b).y)
        assertTrue(apart("all", "some") <= c.getValue("all").radius - c.getValue("some").radius + 1e-6)
        assertTrue(apart("all", "other") >= c.getValue("all").radius + c.getValue("other").radius)
        assertEquals(0.0, c.getValue("none").radius)
    }

    @Test
    fun regionsCountEachElementOnce() {
        val r = regions(listOf(setOf(1, 2, 3), setOf(3, 4), setOf(3, 1)))
        assertEquals(mapOf(0b001 to 1, 0b010 to 1, 0b101 to 1, 0b111 to 1), r)
    }

    @Test
    fun aSpotLiesInsideOfItsCirclesOnly() {
        val circles = listOf(SetCircle("a", -0.55, 0.0, 1.0), SetCircle("b", 0.55, 0.0, 1.0))
        val spots = spots(circles, -1.55, 1.55, -1.0, 1.0)
        assertEquals(setOf(1, 2, 3), spots.keys)
        assertTrue(abs(spots.getValue(3).x) < 0.05 && spots.getValue(1).x < -0.55 && spots.getValue(2).x > 0.55)
    }

    @OptIn(ExperimentalKitePlotApi::class)
    @Test
    fun namesStayInsideOfThePlot() {
        val names = listOf("A very long name", "Another long name", "Third")
        val spec = plot { vennDiagram(names.withIndex().associate { (i, n) -> n to setOf(i, 9) }) }
        val texts = spec.toScene(260f, 260f).layers.flatMap { it.items }.filterIsInstance<TextRun>().filter { it.text in names }
        assertEquals(names, texts.map { it.text })
        for (t in texts) t.bounds().let { assertTrue(it.left >= 0f && it.right <= 260f && it.top >= 0f && it.bottom <= 260f, "${t.text} at $it") }
    }

    @Test
    fun aVennDiagramTakesTwoOrThreeSets() {
        assertFailsWith<IllegalArgumentException> { plot { vennDiagram(mapOf("a" to setOf(1))) } }
        assertFailsWith<IllegalArgumentException> { plot { vennDiagram((0..3).associate { "$it" to setOf(it) }) } }
    }
}
