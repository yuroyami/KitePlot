/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.network

import io.github.yuroyami.kiteplot.CartesianScope
import io.github.yuroyami.kiteplot.ExperimentalKitePlotApi
import io.github.yuroyami.kiteplot.pipeline.PlotPipeline
import io.github.yuroyami.kiteplot.plot
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

@OptIn(ExperimentalKitePlotApi::class)
class NetworkTest {
    // Links that only go to a higher number, so they form no circle.
    private fun random(seed: Int): List<Link> {
        val rnd = Random(seed)
        return List(rnd.nextInt(3, 40)) { val a = rnd.nextInt(0, 12); Link("n$a", "n${rnd.nextInt(a + 1, 14)}", rnd.nextDouble(0.5, 10.0)) }
    }

    @Test
    fun aSankeyColumnIsTheLongestWayFromAStart() {
        val s = sankey(listOf(Link("a", "b"), Link("b", "c"), Link("a", "c"), Link("a", "d"), Link("x", "c")), 10.0, 5.0, 1.0, 0.1)
        assertEquals(mapOf("a" to 0, "b" to 1, "c" to 2, "d" to 2, "x" to 0), s.nodes.associate { it.name to it.column })
        assertEquals(listOf(0.0, 4.5, 9.0), s.nodes.map { it.left }.distinct().sorted())
        assertEquals(3.0, s.nodes.first { it.name == "a" }.value)
    }

    @Test
    fun sankeyNodesStayInsideAndApart() {
        for (seed in 0 until 60) {
            val s = sankey(random(seed), 10.0, 5.0, 0.5, 0.1)
            for (c in s.nodes.groupBy { it.column }.values) {
                val down = c.sortedByDescending { it.top }
                assertTrue(down.first().top <= 5 + 1e-6 && down.last().bottom >= -1e-6, "seed $seed: ${down.first().top} to ${down.last().bottom}")
                for ((a, b) in down.zipWithNext()) assertTrue(a.bottom - b.top > 1e-3, "seed $seed: $a and $b")
            }
            val scale = s.links[0].width / s.links[0].link.value
            for (n in s.nodes) assertEquals(n.value * scale, n.top - n.bottom, 1e-9)
        }
    }

    @Test
    fun sankeyBandsFillTheirNodesWithoutOverlap() {
        for (seed in 0 until 60) {
            val s = sankey(random(seed), 10.0, 5.0, 0.5, 0.1)
            for (n in s.nodes) for (side in listOf(s.links.filter { it.from === n }.map { it.startY to it.width }, s.links.filter { it.to === n }.map { it.endY to it.width })) {
                var y = n.top
                for ((middle, width) in side.sortedByDescending { it.first }) {
                    assertEquals(y - width / 2, middle, 1e-9)
                    y -= width
                }
                assertTrue(y >= n.bottom - 1e-9)
            }
        }
    }

    @Test
    fun aSankeyKeepsAPairOfFlowsFromCrossing() {
        val s = sankey(listOf(Link("a", "x"), Link("b", "y"), Link("c", "z"), Link("a", "y", 0.1), Link("b", "z", 0.1)), 10.0, 5.0, 0.5, 0.1)
        fun top(name: String) = s.nodes.first { it.name == name }.top
        assertEquals(top("a") > top("b"), top("x") > top("y"))
        assertEquals(top("b") > top("c"), top("y") > top("z"))
    }

    @Test
    fun aCircleOfFlowsGivesAClearError() {
        val e = assertFailsWith<IllegalArgumentException> { sankey(listOf(Link("a", "b"), Link("b", "c"), Link("c", "a")), 1.0, 1.0, 0.1, 0.0) }
        assertTrue("[a, b, c]" in e.message!!, e.message)
        assertFailsWith<IllegalArgumentException> { sankey(listOf(Link("a", "a")), 1.0, 1.0, 0.1, 0.0) }
    }

    @Test
    fun chordEndsFillTheirNodes() {
        for (seed in 0 until 40) {
            val c = chord(random(seed) + Link("n1", "n1", 2.0) + Link("n5", "n2", 3.0))
            assertTrue(c.nodes.first().from >= 0 && c.nodes.last().to <= 1)
            for (n in c.nodes) {
                val ends = c.links.filter { it.link.from == n.name }.map { it.startFrom to it.startTo } + c.links.filter { it.link.to == n.name }.map { it.endFrom to it.endTo }
                var at = n.from
                for ((from, to) in ends.sortedBy { it.first }) {
                    assertEquals(at, from, 1e-9)
                    at = to
                }
                assertEquals(n.to, at, 1e-9)
            }
        }
    }

    @Test
    fun aForceLayoutPutsLinkedNodesClose() {
        // Two groups of five with one link between them.
        val links = listOf("a", "b").flatMap { g -> (0 until 5).flatMap { i -> (i + 1 until 5).map { j -> Link("$g$i", "$g$j") } } } + Link("a0", "b0")
        val places = forceLayout(links, listOf("alone"))
        assertEquals(11, places.size)
        fun distance(a: GraphNode, b: GraphNode) = hypot(a.x - b.x, a.y - b.y)
        val (a, b) = listOf("a", "b").map { g -> places.filter { it.name.startsWith(g) && it.name != "alone" } }
        val inside = a.flatMap { p -> a.filter { it !== p }.map { distance(p, it) } }
        val between = a.drop(1).flatMap { p -> b.drop(1).map { distance(p, it) } }
        assertTrue(inside.max() < between.min(), "${inside.max()} and ${between.min()}")
        for (p in places) for (q in places) if (p !== q) assertTrue(distance(p, q) > 0.3, "$p and $q")
        assertEquals(places.map { it.x }, forceLayout(links, listOf("alone")).map { it.x })
    }

    @Test
    fun aLongChainUnfolds() {
        val places = forceLayout(List(30) { Link("$it", "${it + 1}") })
        val steps = places.zipWithNext { a, b -> hypot(a.x - b.x, a.y - b.y) }
        assertTrue(steps.max() < 4 * steps.min(), "${steps.min()} to ${steps.max()}")
        assertTrue(places.all { abs(it.x) < 30 && abs(it.y) < 30 })
    }

    @Test
    fun everyChartDrawsAnyLinks() {
        for (links in listOf(random(1), emptyList(), listOf(Link("a", "b")), listOf(Link("a", "b", Double.NaN), Link("b", "c", -1.0)))) {
            for (chart in listOf<CartesianScope.() -> Unit>({ sankeyChart(links) }, { chordChart(links) }, { arcDiagram(links) }, { networkGraph(links) }, { networkGraph(links, listOf("z")) })) {
                PlotPipeline().scene(plot(chart), 300f, 200f)
            }
        }
        // A link from a node to itself has no arc and no line, but a chord.
        for (chart in listOf<CartesianScope.() -> Unit>({ chordChart(listOf(Link("a", "a"))) }, { arcDiagram(listOf(Link("a", "a"))) }, { networkGraph(listOf(Link("a", "a"))) })) PlotPipeline().scene(plot(chart), 300f, 200f)
        val pipeline = PlotPipeline()
        pipeline.scene(plot { sankeyChart(listOf(Link("Wind", "Grid", 45.0))) }, 300f, 200f)
        assertEquals(listOf("Wind to Grid: 45", "Wind: 45", "Grid: 45"), pipeline.last!!.marks.map { it.text })
    }
}
