/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.hierarchy

import io.github.yuroyami.kiteplot.CartesianScope
import io.github.yuroyami.kiteplot.PlotShape
import io.github.yuroyami.kiteplot.ShapeScope
import io.github.yuroyami.kiteplot.color.Palette
import io.github.yuroyami.kiteplot.color.PlotColor
import io.github.yuroyami.kiteplot.format.NumberFormat
import io.github.yuroyami.kiteplot.shape
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.sin

/**
 * A treemap chart: a rectangle for each leaf of the tree under [root], with an area that shows its value. Each branch of the
 * root has its own color. Set `colorBy` in [style] to color by a value instead.
 *
 * @param aspect the width of the plot divided by its height. The rectangles are close to squares when it is right.
 * @param padding the free space around the children of a node, as a share of the height. Above 0, the chart shows the parents too.
 */
public fun <T> CartesianScope.treemapChart(
    root: TreeNode<T>, name: (T) -> String, aspect: Double = 1.6, padding: Double = 0.0, style: ShapeScope<TreeNode<T>>.() -> Unit = {},
) {
    val boxes = treemap(root, aspect, 1.0, padding).filter { it.node.isLeaf || (padding > 0 && it.node.depth > 0) }
    nodes(root, boxes.associate { it.node to it.outline() }, name, 0.0, aspect, 0.0, 1.0, style)
}

/** An icicle chart: the [icicle] of the tree under [root], with a row for each depth. Each branch of the root has its own color. */
public fun <T> CartesianScope.icicleChart(root: TreeNode<T>, name: (T) -> String, style: ShapeScope<TreeNode<T>>.() -> Unit = {}) {
    val boxes = icicle(root)
    nodes(root, boxes.associate { it.node to it.outline() }, name, 0.0, 1.0, boxes.minOf { it.bottom }, 0.0, style, isNested = false)
}

/**
 * A sunburst chart: an [icicle] in a circle. The root is in the middle, each ring is one level deeper, and the angle shows the
 * value. It starts at the top and goes clockwise. Each branch of the root has its own color.
 */
public fun <T> CartesianScope.sunburstChart(root: TreeNode<T>, name: (T) -> String, style: ShapeScope<TreeNode<T>>.() -> Unit = {}) {
    equalAspect()
    val boxes = icicle(root)
    val size = boxes.maxOf { it.node.depth } + 1.0
    nodes(root, boxes.associate { it.node to sector(it.left, it.right, it.node.depth.toDouble(), it.node.depth + 1.0) }, name, -size, size, -size, size, style, isNested = false)
}

/** A chart of a [circlePacking]: the area of each leaf shows its value, and a parent is a circle around its children. */
public fun <T> CartesianScope.circlePackingChart(root: TreeNode<T>, name: (T) -> String, style: ShapeScope<TreeNode<T>>.() -> Unit = {}) {
    equalAspect()
    val circles = circlePacking(root).filter { it.radius > 0 }
    nodes(root, circles.associate { it.node to PlotShape(listOf(listOf(arc(it.x, it.y, it.radius, 0.0, 1.0, false)))) }, name, -1.02, 1.02, -1.02, 1.02, style)
}

private fun TreeBox<*>.outline() = PlotShape(listOf(listOf(doubleArrayOf(left, bottom, right, bottom, right, top, left, top))))

// Points on a circle between two shares of a full turn. 0 is at the top, and it goes clockwise.
private fun arc(cx: Double, cy: Double, r: Double, from: Double, to: Double, isOpen: Boolean): DoubleArray {
    val steps = ceil((to - from) * 180).toInt().coerceAtLeast(1)
    // A full circle must not repeat its first point.
    return DoubleArray(2 * (if (isOpen) steps + 1 else steps)) { k ->
        val a = 2 * PI * (from + (to - from) * (k / 2) / steps)
        if (k % 2 == 0) cx + r * sin(a) else cy + r * cos(a)
    }
}

private fun sector(from: Double, to: Double, inner: Double, outer: Double): PlotShape {
    if (to <= from) return PlotShape(emptyList())
    if (to - from > 1 - 1e-9) {
        val ring = arc(0.0, 0.0, outer, 0.0, 1.0, false)
        return if (inner == 0.0) PlotShape(listOf(listOf(ring))) else PlotShape(listOf(listOf(ring, arc(0.0, 0.0, inner, 0.0, 1.0, false))), labelX = 0.0, labelY = (inner + outer) / 2)
    }
    val out = arc(0.0, 0.0, outer, from, to, true)
    val back = arc(0.0, 0.0, inner, from, to, true)
    val ring = out.copyOf(out.size + back.size)
    for (k in back.indices step 2) {
        ring[out.size + k] = back[back.size - 2 - k]
        ring[out.size + k + 1] = back[back.size - 1 - k]
    }
    val middle = PI * (from + to)
    return PlotShape(listOf(listOf(ring)), labelX = (inner + outer) / 2 * sin(middle), labelY = (inner + outer) / 2 * cos(middle))
}

// Draws the nodes of a tree. In a nested chart the children lie on top of their parent, so only the leaves have room for a label.
private fun <T> CartesianScope.nodes(
    root: TreeNode<T>, outlines: Map<TreeNode<T>, PlotShape>, name: (T) -> String, left: Double, right: Double, bottom: Double, top: Double,
    style: ShapeScope<TreeNode<T>>.() -> Unit, isNested: Boolean = true,
) {
    xAxis { hide(); limits(left, right) }
    yAxis { hide(); limits(bottom, top) }
    val order = root.children.withIndex().associate { (i, n) -> n to i }
    val deepest = root.all().maxOf { it.depth }
    shape(outlines.keys.toList(), { outlines.getValue(it) }) {
        color { branchColor(order[it.branch], it.depth, deepest) }
        label { if (isNested && !it.isLeaf) "" else name(it.item) }
        describe { n ->
            val path = generateSequence(n) { it.parent }.takeWhile { it.depth > 0 || n.depth == 0 }.toList().asReversed().joinToString(", ") { name(it.item) }
            "$path: ${NumberFormat.significant(6).format(n.value)}"
        }
        showLabels()
        showInLegend = false
        style()
    }
}

// The color of a branch, lighter with each level. A node outside of all branches is the root, which is gray.
private fun branchColor(branch: Int?, depth: Int, deepest: Int): PlotColor {
    if (branch == null) return PlotColor.rgb(0xC9CED6)
    val base = Palette.Kite10[branch].toOklab()
    return base.lerp(PlotColor.White.toOklab(), 0.45 * (depth - 1) / maxOf(1, deepest - 1)).toColor()
}
