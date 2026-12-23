/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.network

import io.github.yuroyami.kiteplot.CartesianScope
import io.github.yuroyami.kiteplot.PlotShape
import io.github.yuroyami.kiteplot.color.Palette
import io.github.yuroyami.kiteplot.color.PlotColor
import io.github.yuroyami.kiteplot.format.NumberFormat
import io.github.yuroyami.kiteplot.point
import io.github.yuroyami.kiteplot.scene.TextAnchor
import io.github.yuroyami.kiteplot.shape
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

private val DefaultColors: (String, Int) -> PlotColor = { _, i -> Palette.Kite10[i] }

private val Above = TextAnchor(TextAnchor.Horizontal.Center, TextAnchor.Vertical.Bottom)

internal fun number(value: Double) = NumberFormat.significant(6).format(value)

private fun Link.text() = "$from to $to: ${number(value)}"

internal fun CartesianScope.frame(left: Double, right: Double, bottom: Double, top: Double) {
    xAxis { hide(); limits(left, right) }
    yAxis { hide(); limits(bottom, top) }
}

/**
 * A Sankey diagram: bands between nodes, and the width of a band shows how much flows from left to right. See [sankey] for the
 * layout. [color] gives the color of a node from its name and its number. A band has the color of the node it comes from.
 */
public fun CartesianScope.sankeyChart(links: List<Link>, color: (name: String, index: Int) -> PlotColor = DefaultColors) {
    val layout = sankey(links, 1.0, 1.0, nodeWidth = 0.02, gap = 0.03)
    frame(0.0, 1.0, 0.0, 1.0)
    val colors = layout.nodes.withIndex().associate { (i, n) -> n to color(n.name, i) }
    shape(layout.links, { band(it) }) {
        color { colors.getValue(it.from).withAlpha(0.4f) }
        lineWidth(0f)
        describe { it.link.text() }
        showInLegend = false
    }
    shape(layout.nodes, { PlotShape(listOf(listOf(doubleArrayOf(it.left, it.bottom, it.right, it.bottom, it.right, it.top, it.left, it.top)))) }) {
        color { colors.getValue(it) }
        describe { "${it.name}: ${number(it.value)}" }
        showInLegend = false
    }
    drawAbovePanel {
        for (n in layout.nodes) {
            // A name goes to the side that has more room.
            val isLeft = n.left < 0.5
            val p = at(if (isLeft) n.right else n.left, (n.top + n.bottom) / 2) ?: continue
            text(n.name, p.x + if (isLeft) 4f else -4f, p.y, theme.typography.dataLabel, if (isLeft) TextAnchor.MiddleStart else TextAnchor.MiddleEnd)
        }
    }
}

private const val STEPS = 32

// A band that leaves and arrives level, with the same height all the way.
internal fun band(l: SankeyLink): PlotShape {
    val ring = DoubleArray(4 * (STEPS + 1))
    for (k in 0..STEPS) {
        val t = k.toDouble() / STEPS
        // A cubic curve with both control points in the middle.
        val x = l.from.right + (l.to.left - l.from.right) * (1.5 * t * (1 - t) + t * t * t)
        val y = l.startY + (l.endY - l.startY) * t * t * (3 - 2 * t)
        ring[2 * k] = x
        ring[2 * k + 1] = y + l.width / 2
        ring[ring.size - 2 - 2 * k] = x
        ring[ring.size - 1 - 2 * k] = y - l.width / 2
    }
    return PlotShape(listOf(listOf(ring)))
}

/** A chord diagram: nodes around a circle with bands between them. See [chord] for the layout and [sankeyChart] for [color]. */
public fun CartesianScope.chordChart(links: List<Link>, color: (name: String, index: Int) -> PlotColor = DefaultColors) {
    equalAspect()
    val layout = chord(links)
    // The names need more room at the sides than above.
    frame(-1.75, 1.75, -1.25, 1.25)
    val colors = layout.nodes.withIndex().associate { (i, n) -> n.name to color(n.name, i) }
    shape(layout.links, { PlotShape(listOf(listOf(curve(it.startFrom, it.startTo) + bend(it.startTo, it.endFrom) + curve(it.endFrom, it.endTo) + bend(it.endTo, it.startFrom)))) }) {
        color { colors.getValue(it.link.from).withAlpha(0.55f) }
        describe { it.link.text() }
        showInLegend = false
    }
    shape(layout.nodes, { PlotShape(listOf(listOf(curve(it.from, it.to, 1.03) + curve(it.to, it.from, 1.1)))) }) {
        color { colors.getValue(it.name) }
        describe { "${it.name}: ${number(it.value)}" }
        showInLegend = false
    }
    drawAbovePanel {
        for (n in layout.nodes) {
            val a = PI * (n.from + n.to)
            val p = at(1.14 * sin(a), 1.14 * cos(a)) ?: continue
            text(n.name, p.x, p.y, theme.typography.dataLabel, if (abs(sin(a)) < 0.2) (if (cos(a) > 0) Above else TextAnchor.TopCenter) else if (sin(a) > 0) TextAnchor.MiddleStart else TextAnchor.MiddleEnd)
        }
    }
}

// Points on a circle between two shares of a full turn, in steps of 2 degrees or less.
private fun curve(from: Double, to: Double, radius: Double = 1.0): DoubleArray {
    val steps = ceil(abs(to - from) * 180).toInt().coerceAtLeast(1)
    return DoubleArray(2 * (steps + 1)) { k ->
        val a = 2 * PI * (from + (to - from) * (k / 2) / steps)
        radius * if (k % 2 == 0) sin(a) else cos(a)
    }
}

// The inner points of a curve through the circle that bends towards its middle.
private fun bend(from: Double, to: Double): DoubleArray = DoubleArray(2 * (STEPS - 1)) { k ->
    val t = (k / 2 + 1.0) / STEPS
    val a = 2 * PI * from
    val b = 2 * PI * to
    if (k % 2 == 0) (1 - t) * (1 - t) * sin(a) + t * t * sin(b) else (1 - t) * (1 - t) * cos(a) + t * t * cos(b)
}

/**
 * An arc diagram: the nodes on one line, in the order of the links, with an arc for each link. A wider arc has a larger value.
 * See [sankeyChart] for [color].
 */
public fun CartesianScope.arcDiagram(links: List<Link>, color: (name: String, index: Int) -> PlotColor = DefaultColors) {
    val shown = links.usable()
    val names = shown.flatMap { listOf(it.from, it.to) }.distinct()
    val index = names.withIndex().associate { (i, n) -> n to i }
    val widest = shown.maxOfOrNull { it.value } ?: 1.0
    val reach = shown.maxOfOrNull { abs(index.getValue(it.from) - index.getValue(it.to)) }?.coerceAtLeast(1) ?: 1
    frame(-0.5, maxOf(names.size, 1) - 0.5, -0.12 * reach / 2, reach / 2.0 * 1.08)
    shape(shown.filter { it.from != it.to }, { l ->
        val a = index.getValue(l.from)
        val b = index.getValue(l.to)
        val middle = (a + b) / 2.0
        val r = abs(a - b) / 2.0
        val half = 0.12 * minOf(1.0, l.value / widest) + 0.004
        fun arc(radius: Double, from: Int, to: Int) = DoubleArray(2 * (STEPS + 1)) { k ->
            val t = PI * (from + (to - from) * (k / 2).toDouble() / STEPS)
            if (k % 2 == 0) middle + radius * cos(t) else radius * sin(t)
        }
        PlotShape(listOf(listOf(arc(r + half, 0, 1) + arc(r - half, 1, 0))))
    }) {
        color { color(it.from, index.getValue(it.from)).withAlpha(0.5f) }
        lineWidth(0f)
        describe { it.text() }
        showInLegend = false
    }
    point(names, x = { index.getValue(it).toDouble() }, y = { 0.0 }) {
        color { color(it, index.getValue(it)) }
        size(9f)
        describe { it }
        showInLegend = false
    }
    drawAbovePanel {
        for ((i, name) in names.withIndex()) at(i.toDouble(), 0.0)?.let { text(name, it.x, it.y + 8f, theme.typography.dataLabel, TextAnchor.TopCenter) }
    }
}

/**
 * A graph of nodes and links. See [forceLayout] for the places. The size of a node shows the sum of its links.
 * See [sankeyChart] for [color].
 *
 * @param nodes names of nodes to add, also ones without a link.
 */
public fun CartesianScope.networkGraph(
    links: List<Link>, nodes: List<String> = emptyList(), showNames: Boolean = true, color: (name: String, index: Int) -> PlotColor = { _, _ -> Palette.Kite10[0] },
) {
    equalAspect()
    val places = forceLayout(links, nodes)
    val byName = places.associateBy { it.name }
    val index = places.withIndex().associate { (i, n) -> n.name to i }
    val reach = (places.maxOfOrNull { maxOf(abs(it.x), abs(it.y)) } ?: 1.0).coerceAtLeast(0.5) * 1.12
    frame(-reach, reach, -reach, reach)
    shape(links.usable().filter { it.from != it.to }, { l ->
        val a = byName.getValue(l.from)
        val b = byName.getValue(l.to)
        PlotShape(emptyList(), listOf(doubleArrayOf(a.x, a.y, b.x, b.y)))
    }) {
        color(PlotColor.of(128, 134, 145, 150))
        lineWidth(1.2f)
        describe { it.text() }
        showInLegend = false
    }
    point(places, x = { it.x }, y = { it.y }) {
        color { color(it.name, index.getValue(it.name)) }
        sizeBy { it.value }
        describe { "${it.name}: ${number(it.value)}" }
        showInLegend = false
    }
    if (showNames) drawAbovePanel {
        val least = places.minOfOrNull { it.value } ?: 0.0
        val most = places.maxOfOrNull { it.value } ?: 0.0
        for (n in places) at(n.x, n.y)?.let {
            // The size of a node goes from 0.6 to 3 times the point size, and its area follows the value.
            val share = if (most > least) (n.value - least) / (most - least) else 0.5
            val radius = theme.pointSize * sqrt(0.36 + 8.64 * share).toFloat() / 2
            text(n.name, it.x, it.y - radius - 3f, theme.typography.dataLabel, Above)
        }
    }
}
