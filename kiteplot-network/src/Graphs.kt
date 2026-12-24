/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.network

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.round
import kotlin.math.sin
import kotlin.math.sqrt

/** The part of the circle that a node has in a [chord] diagram, as shares of a full turn. 0 is at the top, and it goes clockwise. */
public class ChordNode(public val name: String, public val from: Double, public val to: Double, public val value: Double) {
    override fun toString(): String = "ChordNode($name, $from to $to)"
}

/** The two ends of a link in a [chord] diagram, as shares of a full turn. */
public class ChordLink(public val link: Link, public val startFrom: Double, public val startTo: Double, public val endFrom: Double, public val endTo: Double)

/** The nodes and the links of a [chord] diagram. */
public class ChordLayout(public val nodes: List<ChordNode>, public val links: List<ChordLink>)

/**
 * Places nodes around a circle. The part of a node shows the sum of its links, in both directions, and each link has an end at
 * both of its nodes. [gap] is the space between two nodes, as a share of a full turn.
 */
public fun chord(links: List<Link>, gap: Double = 0.01): ChordLayout {
    require(gap >= 0) { "the gap must be 0 or more, got $gap" }
    val shown = links.usable()
    val names = shown.flatMap { listOf(it.from, it.to) }.distinct()
    if (names.isEmpty()) return ChordLayout(emptyList(), emptyList())
    val index = names.withIndex().associate { (i, n) -> n to i }
    val sums = DoubleArray(names.size)
    for (l in shown) { sums[index.getValue(l.from)] += l.value; sums[index.getValue(l.to)] += l.value }
    val space = if (names.size == 1) 0.0 else minOf(gap, 0.5 / names.size)
    val scale = (1 - space * names.size) / sums.sum()
    val starts = DoubleArray(names.size)
    var at = space / 2
    for (i in names.indices) { starts[i] = at; at += sums[i] * scale + space }
    // The ends of a node go around the circle in the order of the nodes on the other side, so the links cross little.
    class End(val link: Int, val isStart: Boolean, val node: Int, val other: Int)
    val ends = shown.flatMapIndexed { k, l -> val a = index.getValue(l.from); val b = index.getValue(l.to); listOf(End(k, true, a, b), End(k, false, b, a)) }
    val first = DoubleArray(2 * shown.size)
    for ((node, list) in ends.groupBy { it.node }) {
        var y = starts[node]
        for (e in list.sortedWith(compareBy({ (node - it.other + names.size) % names.size }, { it.link }, { it.isStart }))) {
            first[2 * e.link + if (e.isStart) 0 else 1] = y
            y += shown[e.link].value * scale
        }
    }
    return ChordLayout(
        names.mapIndexed { i, n -> ChordNode(n, starts[i], starts[i] + sums[i] * scale, sums[i]) },
        shown.mapIndexed { k, l -> ChordLink(l, first[2 * k], first[2 * k] + l.value * scale, first[2 * k + 1], first[2 * k + 1] + l.value * scale) },
    )
}

/** The place of a node in a [forceLayout]. [value] is the sum of its links. */
public class GraphNode(public val name: String, public val x: Double, public val y: Double, public val value: Double) {
    override fun toString(): String = "GraphNode($name, $x, $y)"
}

/**
 * Places the nodes of a graph, so linked nodes come close and all others keep a distance (Fruchterman and Reingold, 1991). The
 * same links always give the same picture. The time grows with the square of the number of nodes, so it fits up to about 1,000.
 *
 * @param nodes names of nodes to add, also ones without a link.
 */
public fun forceLayout(links: List<Link>, nodes: List<String> = emptyList(), iterations: Int = 300): List<GraphNode> {
    val shown = links.usable()
    val names = (nodes + shown.flatMap { listOf(it.from, it.to) }).distinct()
    val index = names.withIndex().associate { (i, n) -> n to i }
    val n = names.size
    val value = DoubleArray(n)
    for (l in shown) { value[index.getValue(l.from)] += l.value; if (l.from != l.to) value[index.getValue(l.to)] += l.value }
    // A sunflower spiral: no two nodes start at the same place, and no line of them is straight.
    // Rounded, because sin and cos can differ in the last bit between two processors, and the steps below make that grow.
    fun start(v: Double) = round(v * 1e6) / 1e6
    val x = DoubleArray(n) { start(sqrt(it + 0.5) * cos(it * PI * (3 - sqrt(5.0)))) }
    val y = DoubleArray(n) { start(sqrt(it + 0.5) * sin(it * PI * (3 - sqrt(5.0)))) }
    // Two links between the same nodes pull once.
    val pairs = shown.map { index.getValue(it.from) to index.getValue(it.to) }.filter { it.first != it.second }.map { (a, b) -> minOf(a, b) to maxOf(a, b) }.distinct()
    val dx = DoubleArray(n)
    val dy = DoubleArray(n)
    for (step in 0 until iterations) {
        dx.fill(0.0)
        dy.fill(0.0)
        for (i in 0 until n) for (j in i + 1 until n) {
            val ux = x[i] - x[j]
            val uy = y[i] - y[j]
            val push = 1 / maxOf(ux * ux + uy * uy, 1e-6)
            dx[i] += ux * push; dy[i] += uy * push
            dx[j] -= ux * push; dy[j] -= uy * push
        }
        for ((i, j) in pairs) {
            val ux = x[i] - x[j]
            val uy = y[i] - y[j]
            val pull = sqrt(ux * ux + uy * uy)
            dx[i] -= ux * pull; dy[i] -= uy * pull
            dx[j] += ux * pull; dy[j] += uy * pull
        }
        // The longest step gets shorter, so the picture comes to rest.
        val limit = 0.1 * sqrt(n.toDouble()) * (1 - step.toDouble() / iterations) + 0.002
        for (i in 0 until n) {
            // A weak pull to the middle keeps the parts of the graph together.
            val fx = dx[i] - 0.05 * x[i]
            val fy = dy[i] - 0.05 * y[i]
            val length = sqrt(fx * fx + fy * fy)
            if (length > 0) { x[i] += fx / length * minOf(length, limit); y[i] += fy / length * minOf(length, limit) }
        }
    }
    return names.mapIndexed { i, name -> GraphNode(name, x[i], y[i], value[i]) }
}
