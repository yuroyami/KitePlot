/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.hierarchy

import io.github.yuroyami.kiteplot.CartesianScope
import io.github.yuroyami.kiteplot.PlotShape
import io.github.yuroyami.kiteplot.ShapeScope
import io.github.yuroyami.kiteplot.format.NumberFormat
import io.github.yuroyami.kiteplot.shape
import kotlin.math.sqrt

/** How far apart two groups are, from the distances between their rows. */
public enum class Linkage {
    /** The smallest distance between a row of one group and a row of the other. */
    Single,

    /** The largest distance. */
    Complete,

    /** The mean of all distances. */
    Average,

    /** How much the spread inside the groups grows when they join. The distances must be straight-line distances. */
    Ward,
}

/**
 * A group of rows. A group of one row has a [height] of 0 and no parts. Any other group joins two groups, [first] and [second],
 * at the distance [height].
 */
public class Cluster internal constructor(public val rows: List<Int>, public val height: Double, public val first: Cluster?, public val second: Cluster?) {
    override fun toString(): String = "Cluster(${rows.size} rows at $height)"
}

/** The straight-line distance between each two of [rows]. */
public fun distances(rows: List<DoubleArray>): Array<DoubleArray> = Array(rows.size) { i ->
    DoubleArray(rows.size) { j ->
        val a = rows[i]
        val b = rows[j]
        require(a.size == b.size) { "all rows need the same number of values, but row $i has ${a.size} and row $j has ${b.size}" }
        sqrt(a.indices.sumOf { (a[it] - b[it]) * (a[it] - b[it]) })
    }
}

/**
 * Joins the two nearest groups again and again, until one group holds every row (hierarchical clustering).
 * [Cluster.rows] of the result keeps similar rows together. Use it as the order of the rows for a clustered heatmap.
 *
 * @param distances the distance between each two rows, as a square table. [distances] with rows of numbers gives one.
 */
public fun cluster(distances: Array<DoubleArray>, linkage: Linkage = Linkage.Average): Cluster {
    val n = distances.size
    require(n > 0) { "clustering needs one row or more" }
    require(distances.all { r -> r.size == n && r.all { it >= 0 && it.isFinite() } }) { "the distances must be a square table of numbers, 0 or more" }
    // A chain of nearest neighbors ends in two groups that are nearest to each other, and these can join at once (Murtagh, 1983).
    // For Ward, the table holds squares.
    val d = Array(n) { i -> DoubleArray(n) { j -> if (linkage == Linkage.Ward) distances[i][j] * distances[i][j] else distances[i][j] } }
    val sizes = IntArray(n) { 1 }
    val alive = BooleanArray(n) { true }
    class Join(val a: Int, val b: Int, val height: Double)
    val joins = ArrayList<Join>()
    val chain = IntArray(n)
    var length = 0
    while (joins.size < n - 1) {
        if (length == 0) chain[length++] = alive.indexOfFirst { it }
        while (true) {
            val at = chain[length - 1]
            val before = if (length > 1) chain[length - 2] else -1
            // On a tie the group before wins, or the chain would never end.
            var best = before
            var nearest = if (before >= 0) d[at][before] else Double.POSITIVE_INFINITY
            for (j in 0 until n) if (alive[j] && j != at && d[at][j] < nearest) { nearest = d[at][j]; best = j }
            if (best == before) {
                length -= 2
                joins += Join(minOf(at, best), maxOf(at, best), nearest)
                join(d, sizes, alive, at, best, linkage)
                break
            }
            chain[length++] = best
        }
    }
    // The chain finds the groups out of order. By height, each join finds its parts ready.
    val groups = Array(n) { Cluster(listOf(it), 0.0, null, null) }
    val parent = IntArray(n) { it }
    fun find(i: Int): Int { var k = i; while (parent[k] != k) { parent[k] = parent[parent[k]]; k = parent[k] }; return k }
    for (j in joins.sortedBy { it.height }) {
        val a = find(j.a)
        val b = find(j.b)
        // The tighter group goes first, which gives a calm picture.
        val (first, second) = listOf(groups[a], groups[b]).sortedWith(compareBy({ it.height }, { it.rows[0] }))
        parent[b] = a
        groups[a] = Cluster(first.rows + second.rows, if (linkage == Linkage.Ward) sqrt(j.height) else j.height, first, second)
    }
    return groups[find(0)]
}

// Puts group b into group a, with the distances of Lance and Williams (1967).
private fun join(d: Array<DoubleArray>, sizes: IntArray, alive: BooleanArray, a: Int, b: Int, linkage: Linkage) {
    val na = sizes[a].toDouble()
    val nb = sizes[b].toDouble()
    alive[b] = false
    for (k in d.indices) if (alive[k] && k != a) {
        val v = when (linkage) {
            Linkage.Single -> minOf(d[a][k], d[b][k])
            Linkage.Complete -> maxOf(d[a][k], d[b][k])
            Linkage.Average -> (na * d[a][k] + nb * d[b][k]) / (na + nb)
            Linkage.Ward -> sizes[k].let { nk -> ((na + nk) * d[a][k] + (nb + nk) * d[b][k] - nk * d[a][b]) / (na + nb + nk) }
        }
        d[a][k] = v
        d[k][a] = v
    }
    sizes[a] += sizes[b]
}

/** The lines of a dendrogram: for each join, the points of a bracket as place, height pairs. The first row has the place 0. */
internal fun brackets(root: Cluster): Map<Cluster, DoubleArray> {
    val out = LinkedHashMap<Cluster, DoubleArray>()
    val middle = HashMap<Cluster, Double>()
    // Without recursion, because the groups of a long chain nest as deep as there are rows.
    val order = arrayListOf(root)
    var i = 0
    while (i < order.size) order[i++].let { c -> if (c.first != null) { order += c.first; order += c.second!! } }
    val place = root.rows.withIndex().associate { (p, row) -> row to p.toDouble() }
    for (c in order.asReversed()) {
        val first = c.first
        val second = c.second
        if (first == null || second == null) { middle[c] = place.getValue(c.rows[0]); continue }
        val a = middle.getValue(first)
        val b = middle.getValue(second)
        middle[c] = (a + b) / 2
        out[c] = doubleArrayOf(a, first.height, a, c.height, b, c.height, b, second.height)
    }
    return out
}

/** A dendrogram: a tree that shows at which distance the groups of a [cluster] join. [name] gives the name of a row. */
public fun CartesianScope.dendrogram(root: Cluster, name: (row: Int) -> String, style: ShapeScope<Cluster>.() -> Unit = {}) {
    xAxis {
        limits(-0.5, root.rows.size - 0.5)
        ticks(root.rows.indices.map { it.toDouble() }, root.rows.map(name))
    }
    yAxis { limits(0.0, if (root.height > 0) root.height * 1.04 else 1.0) }
    joins(root, sideways = false, style)
}

// The brackets of a dendrogram. With [sideways], x is the height and y is the place of a row.
internal fun CartesianScope.joins(root: Cluster, sideways: Boolean, style: ShapeScope<Cluster>.() -> Unit) {
    val lines = brackets(root)
    fun turned(p: DoubleArray) = if (sideways) DoubleArray(p.size) { p[it xor 1] } else p
    shape(lines.keys.toList(), { PlotShape(emptyList(), listOf(turned(lines.getValue(it)))) }) {
        describe { "${it.rows.size} rows join at ${NumberFormat.significant(4).format(it.height)}" }
        showInLegend = false
        style()
    }
}
