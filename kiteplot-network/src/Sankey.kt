/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.network

import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/** A flow or a connection between two nodes, with the names of the nodes. */
public class Link(public val from: String, public val to: String, public val value: Double = 1.0) {
    override fun toString(): String = "Link($from to $to, $value)"
}

// Only links with a size can draw.
internal fun List<Link>.usable(): List<Link> = filter { it.value > 0 && it.value.isFinite() }

/** The place of a node in a [sankey]. y grows upwards. [column] counts from the left. */
public class SankeyNode internal constructor(public val name: String, internal val index: Int) {
    public var value: Double = 0.0
        internal set
    public var column: Int = 0
        internal set
    public var left: Double = 0.0
        internal set
    public var right: Double = 0.0
        internal set

    // The layout counts y from the top.
    internal var y0 = 0.0
    internal var y1 = 0.0
    internal var height = 0.0
    internal val outgoing = ArrayList<SankeyLink>()
    internal val incoming = ArrayList<SankeyLink>()
    public val top: Double get() = height - y0
    public val bottom: Double get() = height - y1
    override fun toString(): String = "SankeyNode($name, $value)"
}

/** The band of a [link] in a [sankey], with the same [width] from [startY] at its left end to [endY] at its right end. */
public class SankeyLink internal constructor(public val link: Link, public val from: SankeyNode, public val to: SankeyNode, internal val index: Int) {
    public var width: Double = 0.0
        internal set
    internal var y0 = 0.0
    internal var y1 = 0.0
    public val startY: Double get() = from.height - y0
    public val endY: Double get() = to.height - y1
    override fun toString(): String = "SankeyLink($link, $width)"
}

/** The nodes and the links of a [sankey]. */
public class SankeyLayout internal constructor(public val nodes: List<SankeyNode>, public val links: List<SankeyLink>)

/**
 * Places the nodes of a Sankey diagram in columns, so every link goes to the right, and moves them up and down until the links
 * cross little. The size of a node is the larger one of what comes in and what goes out. The links must not form a circle.
 *
 * @param nodeWidth the width of a node.
 * @param gap the space between two nodes of a column. It gets smaller when a column has many nodes.
 */
public fun sankey(links: List<Link>, width: Double, height: Double, nodeWidth: Double, gap: Double, iterations: Int = 6): SankeyLayout {
    require(width > nodeWidth && nodeWidth > 0 && height > 0 && gap >= 0) { "a Sankey diagram needs a positive size, and room for its nodes" }
    val nodes = LinkedHashMap<String, SankeyNode>()
    fun node(name: String) = nodes.getOrPut(name) { SankeyNode(name, nodes.size) }
    val bands = links.usable().mapIndexed { i, l -> SankeyLink(l, node(l.from), node(l.to), i).also { it.from.outgoing += it; it.to.incoming += it } }
    val all = nodes.values.toList()
    if (all.isEmpty()) return SankeyLayout(emptyList(), emptyList())
    for (n in all) {
        n.value = max(n.outgoing.sumOf { it.link.value }, n.incoming.sumOf { it.link.value })
        n.height = height
    }
    columns(all)
    val last = all.maxOf { it.column }
    val columns = List(last + 1) { c -> all.filter { it.column == c }.toMutableList() }
    val step = if (last > 0) (width - nodeWidth) / last else 0.0
    for (n in all) {
        n.left = n.column * step
        n.right = n.left + nodeWidth
    }
    Relaxation(columns, height, min(gap, columns.maxOf { it.size }.let { if (it > 1) height / (it - 1) / 2 else gap })).run(bands, iterations)
    return SankeyLayout(all, bands)
}

// The column of a node is its longest way from a start. A node with no way out goes to the last column.
private fun columns(all: List<SankeyNode>) {
    val waiting = IntArray(all.size) { all[it].incoming.size }
    val ready = ArrayDeque(all.filter { it.incoming.isEmpty() })
    var seen = 0
    while (ready.isNotEmpty()) {
        val n = ready.removeFirst()
        seen++
        for (l in n.outgoing) {
            l.to.column = max(l.to.column, n.column + 1)
            if (--waiting[l.to.index] == 0) ready += l.to
        }
    }
    require(seen == all.size) { "the links of a Sankey diagram must not form a circle, but they do around ${all.filter { waiting[it.index] > 0 }.take(5).map { it.name }}" }
    val last = all.maxOf { it.column }
    for (n in all) if (n.outgoing.isEmpty()) n.column = last
}

// Moves each node towards the middle of its links, and then moves the nodes of a column apart again. The steps get smaller.
private class Relaxation(private val columns: List<MutableList<SankeyNode>>, private val height: Double, private val gap: Double) {
    fun run(links: List<SankeyLink>, iterations: Int) {
        val scale = columns.minOf { c -> (height - (c.size - 1) * gap) / c.sumOf { it.value } }
        for (l in links) l.width = l.link.value * scale
        for (c in columns) {
            var y = 0.0
            for (n in c) {
                n.y0 = y
                n.y1 = y + n.value * scale
                y = n.y1 + gap
            }
            val rest = (height - y + gap) / (c.size + 1)
            for ((i, n) in c.withIndex()) n.move(rest * (i + 1))
            for (n in c) n.sortLinks()
        }
        for (i in 0 until iterations) {
            val pull = 0.99.pow(i)
            val push = max(1 - pull, (i + 1.0) / iterations)
            for (c in columns.indices.reversed().drop(1)) relax(columns[c], pull, push) { n -> n.outgoing.map { Triple(startTop(n, it.to), it, it.to.column - n.column) } }
            for (c in columns.drop(1)) relax(c, pull, push) { n -> n.incoming.map { Triple(endTop(it.from, n), it, n.column - it.from.column) } }
        }
        for (c in columns) for (n in c) {
            var y = n.y0
            for (l in n.outgoing) { l.y0 = y + l.width / 2; y += l.width }
            y = n.y0
            for (l in n.incoming) { l.y1 = y + l.width / 2; y += l.width }
        }
    }

    private fun SankeyNode.move(by: Double) { y0 += by; y1 += by }

    private fun SankeyNode.sortLinks() {
        outgoing.sortWith(compareBy({ it.to.y0 }, { it.index }))
        incoming.sortWith(compareBy({ it.from.y0 }, { it.index }))
    }

    private fun relax(column: MutableList<SankeyNode>, pull: Double, push: Double, wishes: (SankeyNode) -> List<Triple<Double, SankeyLink, Int>>) {
        for (n in column) {
            var y = 0.0
            var w = 0.0
            for ((top, l, distance) in wishes(n)) {
                y += top * l.link.value * distance
                w += l.link.value * distance
            }
            if (w > 0) {
                n.move((y / w - n.y0) * pull)
                // The next node of the column already sees the new order, as in d3-sankey.
                for (l in n.incoming) l.from.outgoing.sortWith(compareBy({ it.to.y0 }, { it.index }))
                for (l in n.outgoing) l.to.incoming.sortWith(compareBy({ it.from.y0 }, { it.index }))
            }
        }
        column.sortBy { it.y0 }
        val middle = column.size / 2
        up(column, column[middle].y0 - gap, middle - 1, push)
        down(column, column[middle].y1 + gap, middle + 1, push)
        up(column, height, column.size - 1, push)
        down(column, 0.0, 0, push)
    }

    private fun down(column: List<SankeyNode>, from: Double, first: Int, push: Double) {
        var y = from
        for (i in first until column.size) {
            val by = (y - column[i].y0) * push
            if (by > 1e-9 * height) column[i].move(by)
            y = column[i].y1 + gap
        }
    }

    private fun up(column: List<SankeyNode>, from: Double, first: Int, push: Double) {
        var y = from
        for (i in first downTo 0) {
            val by = (column[i].y1 - y) * push
            if (by > 1e-9 * height) column[i].move(-by)
            y = column[i].y0 - gap
        }
    }

    // The top of [to] that makes its link from [from] straight.
    private fun endTop(from: SankeyNode, to: SankeyNode): Double {
        var y = from.y0 - (from.outgoing.size - 1) * gap / 2
        for (l in from.outgoing) { if (l.to === to) break; y += l.width + gap }
        for (l in to.incoming) { if (l.from === from) break; y -= l.width }
        return y
    }

    // The top of [from] that makes its link to [to] straight.
    private fun startTop(from: SankeyNode, to: SankeyNode): Double {
        var y = to.y0 - (to.incoming.size - 1) * gap / 2
        for (l in to.incoming) { if (l.from === from) break; y += l.width + gap }
        for (l in from.outgoing) { if (l.to === to) break; y -= l.width }
        return y
    }
}
