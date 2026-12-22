/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.hierarchy

import io.github.yuroyami.kiteplot.ExperimentalKitePlotApi
import io.github.yuroyami.kiteplot.pipeline.PlotPipeline
import io.github.yuroyami.kiteplot.plot
import kotlin.math.sqrt
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

@OptIn(ExperimentalKitePlotApi::class)
class ClustersTest {
    private fun points(seed: Int, n: Int) = Random(seed).let { r -> List(n) { doubleArrayOf(r.nextDouble(), r.nextDouble(), r.nextDouble()) } }

    private fun Cluster.all(): List<Cluster> = listOf(this) + (first?.all() ?: emptyList()) + (second?.all() ?: emptyList())

    // Looks at every pair of groups for each join, with the distance written out from its definition.
    private fun slow(points: List<DoubleArray>, linkage: Linkage): List<Pair<Set<Int>, Double>> {
        val d = distances(points)
        fun middle(g: Set<Int>) = DoubleArray(3) { k -> g.sumOf { points[it][k] } / g.size }
        fun apart(a: Set<Int>, b: Set<Int>): Double {
            val all = a.flatMap { i -> b.map { j -> d[i][j] } }
            return when (linkage) {
                Linkage.Single -> all.min()
                Linkage.Complete -> all.max()
                Linkage.Average -> all.average()
                Linkage.Ward -> {
                    val (p, q) = middle(a) to middle(b)
                    sqrt(2.0 * a.size * b.size / (a.size + b.size) * (0 until 3).sumOf { (p[it] - q[it]) * (p[it] - q[it]) })
                }
            }
        }
        val groups = points.indices.map { setOf(it) }.toMutableList()
        val out = ArrayList<Pair<Set<Int>, Double>>()
        while (groups.size > 1) {
            val (a, b) = groups.flatMapIndexed { i, a -> groups.drop(i + 1).map { a to it } }.minBy { apart(it.first, it.second) }
            out += (a + b) to apart(a, b)
            groups -= setOf(a, b)
            groups += a + b
        }
        return out
    }

    @Test
    fun theJoinsMatchASlowSearch() {
        for (linkage in Linkage.entries) for (seed in 0 until 12) {
            val p = points(seed, 5 + 2 * seed)
            val expected = slow(p, linkage)
            val actual = cluster(distances(p), linkage).all().filter { it.first != null }.associate { it.rows.toSet() to it.height }
            assertEquals(expected.map { it.first }.toSet(), actual.keys, "$linkage $seed")
            for ((rows, height) in expected) assertEquals(height, actual.getValue(rows), 1e-9, "$linkage $seed")
        }
    }

    @Test
    fun equalDistancesStillEnd() {
        for (linkage in Linkage.entries) {
            val c = cluster(Array(9) { i -> DoubleArray(9) { j -> if (i == j) 0.0 else 1.0 } }, linkage)
            assertEquals((0 until 9).toList(), c.rows.sorted())
            assertEquals(9, cluster(Array(9) { DoubleArray(9) }, linkage).rows.size)
        }
        assertEquals(listOf(0), cluster(arrayOf(doubleArrayOf(0.0))).rows)
        assertFailsWith<IllegalArgumentException> { cluster(emptyArray()) }
        assertFailsWith<IllegalArgumentException> { cluster(arrayOf(doubleArrayOf(0.0, 1.0))) }
    }

    @Test
    fun theOrderKeepsGroupsTogether() {
        // Two groups, mixed in the data.
        val c = cluster(distances(List(10) { doubleArrayOf(if (it % 2 == 0) it * 0.1 else 50 + it * 0.1) }))
        assertEquals(setOf(5), c.rows.chunked(5).map { g -> g.count { it % 2 == g[0] % 2 } }.toSet())
    }

    @Test
    fun aDendrogramDrawsEachJoin() {
        val c = cluster(distances(listOf(doubleArrayOf(0.0), doubleArrayOf(1.0), doubleArrayOf(5.0))))
        assertEquals(listOf(2, 0, 1), c.rows)
        assertEquals(listOf(listOf(1.0, 0.0, 1.0, 1.0, 2.0, 1.0, 2.0, 0.0), listOf(0.0, 0.0, 0.0, 4.5, 1.5, 4.5, 1.5, 1.0)), brackets(c).values.map { it.toList() })
        val pipeline = PlotPipeline()
        pipeline.scene(plot { dendrogram(c, { "row $it" }) }, 300f, 200f)
        assertEquals(setOf("2 rows join at 1", "3 rows join at 4.5"), pipeline.last!!.marks.map { it.text }.toSet())
        PlotPipeline().scene(plot { dendrogram(cluster(arrayOf(doubleArrayOf(0.0))), { "one" }) }, 300f, 200f)
        // A chain nests one group in the next.
        assertTrue(brackets(cluster(distances(List(800) { doubleArrayOf(it * it.toDouble()) }), Linkage.Single)).size == 799)
    }
}
