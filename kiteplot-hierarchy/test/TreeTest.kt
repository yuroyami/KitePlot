/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.hierarchy

import io.github.yuroyami.kiteplot.CartesianScope
import io.github.yuroyami.kiteplot.ExperimentalKitePlotApi
import io.github.yuroyami.kiteplot.pipeline.PlotPipeline
import io.github.yuroyami.kiteplot.plot
import kotlin.math.PI
import kotlin.math.hypot
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

@OptIn(ExperimentalKitePlotApi::class)
class TreeTest {
    private class Item(val name: String, val value: Double = 0.0, val children: List<Item> = emptyList())

    private fun leaves(vararg values: Double) = Item("root", children = values.mapIndexed { i, v -> Item("$i", v) })
    private fun tree(item: Item) = treeOf(item, { it.children }, { it.value })

    private fun random(seed: Int): TreeNode<Item> {
        val rnd = Random(seed)
        fun item(depth: Int): Item =
            if (depth == 3 || rnd.nextInt(4) == 0) Item("leaf", rnd.nextDouble(0.1, 20.0)) else Item("group", children = List(rnd.nextInt(1, 9)) { item(depth + 1) })
        return tree(Item("root", children = List(6) { item(1) }))
    }

    @Test
    fun aNodeHasTheSumOfItsValues() {
        val t = tree(Item("root", 1.0, listOf(Item("a", 2.0), Item("b", 0.0, listOf(Item("c", 3.0), Item("d", Double.NaN), Item("e", -4.0))))))
        assertEquals(6.0, t.value)
        assertEquals(listOf("b", "a"), t.children.map { it.item.name })
        assertEquals("b", t.children[0].children[0].branch.item.name)
        val loop = object { val self get() = this }
        assertFailsWith<IllegalArgumentException> { treeOf<Any>(loop, { listOf(it) }, { 1.0 }) }
    }

    @Test
    fun aTreemapMatchesThePaper() {
        // The example of Bruls, Huizing and van Wijk: the first two boxes share a column of 3 by 2 each, then 4 and 3 share a row.
        val boxes = treemap(tree(leaves(6.0, 6.0, 4.0, 3.0, 2.0, 2.0, 1.0)), 6.0, 4.0).drop(1)
        val expected = listOf(
            listOf(0.0, 2.0, 3.0, 4.0), listOf(0.0, 0.0, 3.0, 2.0), listOf(3.0, 5 / 3.0, 33 / 7.0, 4.0), listOf(33 / 7.0, 5 / 3.0, 6.0, 4.0),
        )
        for ((b, e) in boxes.zip(expected)) for ((x, y) in listOf(b.left, b.bottom, b.right, b.top).zip(e)) assertEquals(y, x, 1e-9, "$b")
    }

    @Test
    fun aTreemapKeepsEveryAreaAndNoBoxesOverlap() {
        for (seed in 0 until 20) {
            val t = random(seed)
            val boxes = treemap(t, 300.0, 200.0)
            assertEquals(t.all().size, boxes.size)
            for (b in boxes) assertEquals(60_000 * b.node.value / t.value, (b.right - b.left) * (b.top - b.bottom), 1e-6)
            val leaves = boxes.filter { it.node.isLeaf }
            for ((i, a) in leaves.withIndex()) for (b in leaves.drop(i + 1)) {
                val w = minOf(a.right, b.right) - maxOf(a.left, b.left)
                val h = minOf(a.top, b.top) - maxOf(a.bottom, b.bottom)
                assertTrue(w < 1e-9 || h < 1e-9, "$a and $b overlap")
            }
            for (b in treemap(t, 300.0, 200.0, padding = 3.0)) assertTrue(b.right >= b.left && b.top >= b.bottom && b.left >= 0 && b.right <= 300)
        }
        // The own value of a node stays free.
        val own = treemap(tree(Item("root", 1.0, listOf(Item("a", 3.0)))), 2.0, 2.0)[1]
        assertEquals(3.0, (own.right - own.left) * (own.top - own.bottom), 1e-9)
    }

    @Test
    fun anIcicleSharesTheWidthOfTheParent() {
        val boxes = icicle(random(3))
        for (b in boxes) assertEquals(b.node.value / boxes[0].node.value, b.right - b.left, 1e-9)
        for (b in boxes) assertEquals(b.node.depth.toDouble(), -b.top, 1e-9)
    }

    @Test
    fun packedCirclesTouchButDoNotOverlap() {
        for (seed in 0 until 30) for (padding in listOf(0.0, 0.1)) {
            val circles = circlePacking(random(seed), padding)
            val place = circles.associateBy { it.node }
            assertEquals(1.0, circles[0].radius, 1e-9)
            for (c in circles) {
                val parent = c.node.parent?.let { place.getValue(it) } ?: continue
                assertTrue(hypot(c.x - parent.x, c.y - parent.y) + c.radius <= parent.radius + 1e-6, "$c is outside of $parent")
                for (other in parent.node.children) if (other !== c.node) {
                    val o = place.getValue(other)
                    assertTrue(hypot(c.x - o.x, c.y - o.y) >= c.radius + o.radius - 1e-5, "$c overlaps $o")
                }
            }
            val leaves = circles.filter { it.node.isLeaf }
            for (l in leaves) assertEquals(leaves[0].node.value / l.node.value, (leaves[0].radius / l.radius).let { it * it }, 1e-6)
        }
    }

    @Test
    fun theCircleAroundCirclesIsTheSmallest() {
        val rnd = Random(5)
        repeat(300) {
            val circles = List(rnd.nextInt(1, 12)) { Circle(rnd.nextDouble(-5.0, 5.0), rnd.nextDouble(-5.0, 5.0), rnd.nextDouble(0.0, 3.0)) }
            val a = enclose(circles)
            fun reach(x: Double, y: Double) = circles.maxOf { hypot(it.x - x, it.y - y) + it.r }
            assertEquals(a.r, reach(a.x, a.y), 1e-6)
            // The reach has no local minimum, so a step in any direction makes the smallest circle larger.
            for (k in 0 until 12) assertTrue(reach(a.x + 1e-3 * kotlin.math.cos(k * PI / 6), a.y + 1e-3 * kotlin.math.sin(k * PI / 6)) >= a.r - 1e-6)
        }
    }

    @Test
    fun everyChartDrawsAnyTree() {
        for (t in listOf(random(1), tree(Item("alone", 1.0)), tree(Item("empty")), tree(leaves(0.0, 0.0)), tree(leaves(1.0)))) {
            val charts = listOf<CartesianScope.() -> Unit>(
                { treemapChart(t, { it.name }) }, { treemapChart(t, { it.name }, padding = 0.02) }, { icicleChart(t, { it.name }) },
                { sunburstChart(t, { it.name }) }, { circlePackingChart(t, { it.name }) },
            )
            for (chart in charts) PlotPipeline().scene(plot(chart), 300f, 200f)
        }
        val pipeline = PlotPipeline()
        pipeline.scene(plot { sunburstChart(tree(Item("root", children = listOf(Item("a", children = listOf(Item("b", 2.0))), Item("c", 1.0)))), { it.name }) }, 300f, 300f)
        assertEquals(listOf("root: 3", "a: 2", "c: 1", "a, b: 2"), pipeline.last!!.marks.map { it.text })
    }
}
