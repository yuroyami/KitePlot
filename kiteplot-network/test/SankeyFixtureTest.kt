/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.network

import io.github.yuroyami.kiteplot.network.fixtures.d3Flows
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Compares [sankey] with d3-sankey. */
class SankeyFixtureTest {
    // The same links as in tools/fixtures/layouts.mjs.
    private fun links(k: Int): List<Link> {
        var s = k + 1L
        fun next(): Double { s = (s * 1103515245 + 12345) % (1L shl 31); return s.toDouble() / (1L shl 31) }
        val stages = 2 + (next() * 4).toInt()
        val sizes = List(stages) { 1 + (next() * 6).toInt() }
        val out = ArrayList<Link>()
        fun add(from: String, to: String) { out += Link(from, to, 1 + next() * 20) }
        for (t in 0 until stages - 1) for (a in 0 until sizes[t]) for (b in 0 until sizes[t + 1]) if (next() < 0.6) add("$t.$a", "${t + 1}.$b")
        for (t in 0 until stages - 2) if (next() < 0.5) add("$t.0", "${t + 2}.0")
        return out
    }

    @Test
    fun nodesAndLinksLieWhereD3PutsThem() {
        val seen = HashSet<String>()
        for (row in d3Flows.map { it.split(' ') }) {
            seen += row[0]
            val layout = sankey(links(row[0].toInt()), 600.0, 400.0, nodeWidth = 12.0, gap = 8.0)
            // d3 counts y from the top.
            val got = if (row[1] == "nodes") layout.nodes.map { listOf(it.left, 400 - it.top, it.right, 400 - it.bottom) } else layout.links.map { listOf(it.width, 400 - it.startY, 400 - it.endY) }
            val want = row.drop(2).map { it.substringAfter(':').split(',').map(String::toDouble) }
            if (row[1] == "nodes") assertEquals(row.drop(2).map { it.substringBefore(':') }, layout.nodes.map { it.name })
            assertEquals(want.size, got.size)
            for ((i, at) in got.withIndex()) for ((a, b) in at.zip(want[i])) assertTrue(abs(a - b) <= 1e-4, "flow ${row[0]}, ${row[1]} $i: $at is not ${want[i]}")
        }
        assertTrue(seen.size >= 18, "$seen")
    }
}
