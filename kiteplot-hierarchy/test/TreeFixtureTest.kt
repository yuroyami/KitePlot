/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.hierarchy

import io.github.yuroyami.kiteplot.hierarchy.fixtures.d3Trees
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Compares the tree layouts with d3-hierarchy. */
class TreeFixtureTest {
    private class Item(val name: String) {
        var value = 0.0
        val children = ArrayList<Item>()
    }

    // The same tree as tree() in tools/fixtures/layouts.mjs.
    private fun tree(k: Int): TreeNode<Item> {
        var s = k + 1L
        fun next(): Double { s = (s * 1103515245 + 12345) % (1L shl 31); return s.toDouble() / (1L shl 31) }
        var id = 0
        fun node(depth: Int): Item {
            val n = Item("n" + id++)
            val count = if (depth == 0) 1 + (next() * 12).toInt() else if (depth < 3 && next() < 0.5) 1 + (next() * 6).toInt() else 0
            if (count == 0 || next() < 0.2) n.value = next() * next() * 100 + 0.01
            repeat(count) { n.children += node(depth + 1) }
            return n
        }
        return treeOf(node(0), { it.children }, { it.value })
    }

    private fun check(layout: String, tolerance: Double, place: (TreeNode<Item>) -> List<Pair<String, List<Double>>>) {
        val rows = d3Trees.map { it.split(' ') }.filter { it[1] == layout }
        assertEquals(20, rows.size)
        for (row in rows) {
            val want = row.drop(2).associate { it.substringBefore(':') to it.substringAfter(':').split(',').map(String::toDouble) }
            val got = place(tree(row[0].toInt()))
            assertEquals(want.keys.toList(), got.map { it.first }, "tree ${row[0]}, $layout: the order of the nodes")
            for ((name, at) in got) for ((a, b) in at.zip(want.getValue(name))) {
                assertTrue(abs(a - b) <= tolerance, "tree ${row[0]}, $layout, $name: $at is not ${want[name]}")
            }
        }
    }

    // d3 counts y from the top.
    private fun boxes(boxes: List<TreeBox<Item>>, height: Double) = boxes.map { it.node.item.name to listOf(it.left, height - it.top, it.right, height - it.bottom) }

    @Test
    fun aTreemapHasTheBoxesOfD3() {
        check("treemap", 1e-6) { boxes(treemap(it, 600.0, 400.0), 400.0) }
        check("padded", 1e-6) { boxes(treemap(it, 600.0, 400.0, padding = 4.0), 400.0) }
    }

    @Test
    fun anIcicleHasTheBoxesOfD3() = check("icicle", 1e-8) { boxes(icicle(it), 0.0) }

    @Test
    fun aCirclePackingHasTheCirclesOfD3() = check("pack", 1e-6) { root -> circlePacking(root, padding = 0.0).map { it.node.item.name to listOf(it.x, it.y, it.radius) } }
}
