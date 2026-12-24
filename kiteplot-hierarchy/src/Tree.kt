/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.hierarchy

import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * An item of a tree with the sum of its values. [children] go from the largest to the smallest value.
 *
 * @property depth 0 for the root, 1 for its children, and so on.
 * @property value the value of the item itself and of everything below it.
 */
public class TreeNode<T> internal constructor(public val item: T, public val depth: Int, public val parent: TreeNode<T>?) {
    public var children: List<TreeNode<T>> = emptyList()
        internal set
    public var value: Double = 0.0
        internal set
    public val isLeaf: Boolean get() = children.isEmpty()

    /** The ancestor right below the root, or this node when it is the root or one of its children. A chart gives each branch a color. */
    public val branch: TreeNode<T> get() = if (depth <= 1) this else parent!!.branch

    /** This node and everything below it. A parent comes before its children. */
    public fun all(): List<TreeNode<T>> {
        val out = arrayListOf(this)
        var i = 0
        while (i < out.size) out += out[i++].children
        return out
    }

    override fun toString(): String = "TreeNode($item, $value)"
}

/**
 * Builds the tree under [root]. [value] gives the value of one item without its children. Often only the leaves have one.
 * A missing or negative value counts as 0.
 */
public fun <T> treeOf(root: T, children: (T) -> List<T>, value: (T) -> Double): TreeNode<T> {
    val top = TreeNode(root, 0, null)
    val all = arrayListOf(top)
    var i = 0
    while (i < all.size) {
        val node = all[i++]
        // A cycle has no end, so it must not fill the memory.
        require(node.depth < MAX_DEPTH) { "the tree is deeper than $MAX_DEPTH levels. Does an item contain itself?" }
        node.children = children(node.item).map { TreeNode(it, node.depth + 1, node) }
        all += node.children
    }
    for (node in all.asReversed()) {
        node.value = value(node.item).let { if (it.isFinite() && it > 0) it else 0.0 } + node.children.sumOf { it.value }
        node.children = node.children.sortedByDescending { it.value }
    }
    return top
}

private const val MAX_DEPTH = 1000

/** The place of a node in a [treemap] or an [icicle]. y grows upwards. */
public class TreeBox<T>(public val node: TreeNode<T>, public val left: Double, public val bottom: Double, public val right: Double, public val top: Double) {
    override fun toString(): String = "TreeBox(${node.item}, $left, $bottom, $right, $top)"
}

/**
 * A treemap: each node is a rectangle, and its area shows its value. The rectangles stay close to squares (Bruls, Huizing and
 * van Wijk, 2000). The largest one is at the top left. The space that the children leave free is the value of the node itself.
 *
 * @param padding the free space around the children of a node, in the units of [width] and [height].
 */
public fun <T> treemap(root: TreeNode<T>, width: Double, height: Double, padding: Double = 0.0): List<TreeBox<T>> {
    require(width > 0 && height > 0) { "a treemap needs a size, got $width by $height" }
    require(padding >= 0) { "the padding must be 0 or more, got $padding" }
    val out = arrayListOf(TreeBox(root, 0.0, 0.0, width, height))
    var i = 0
    while (i < out.size) {
        val b = out[i++]
        // A box that is thinner than its padding gives up the padding on that side only.
        val px = min(padding, (b.right - b.left) / 2)
        val py = min(padding, (b.top - b.bottom) / 2)
        // The layout counts y from the top.
        squarify(b.node, b.left + px, height - b.top + py, b.right - px, height - b.bottom - py) { n, x0, y0, x1, y1 -> out += TreeBox(n, x0, height - y1, x1, height - y0) }
    }
    return out
}

private const val GOLDEN = 1.618033988749895

private fun <T> squarify(
    parent: TreeNode<T>, left: Double, top: Double, right: Double, bottom: Double, place: (TreeNode<T>, Double, Double, Double, Double) -> Unit,
) {
    var x0 = left
    var y0 = top
    val nodes = parent.children
    var rest = parent.value
    var from = 0
    while (from < nodes.size) {
        val dx = right - x0
        val dy = bottom - y0
        // Fills one row along the shorter side, as long as each new box makes the row more square.
        var to = from + 1
        var sum = nodes[from].value
        var smallest = sum
        var largest = sum
        val alpha = max(dy / dx, dx / dy) / (rest * GOLDEN)
        fun worst(sum: Double): Double = (sum * sum * alpha).let { max(largest / it, it / smallest) }
        var ratio = worst(sum)
        while (to < nodes.size) {
            val v = nodes[to].value
            val before = smallest to largest
            smallest = min(smallest, v)
            largest = max(largest, v)
            val next = worst(sum + v)
            if (next > ratio) { smallest = before.first; largest = before.second; break }
            ratio = next
            sum += v
            to++
        }
        val share = if (rest > 0) (sum / rest).coerceAtMost(1.0) else 0.0
        if (dx < dy) {
            val y1 = y0 + dy * share
            var x = x0
            for (k in from until to) { val w = if (sum > 0) dx * nodes[k].value / sum else 0.0; place(nodes[k], x, y0, x + w, y1); x += w }
            y0 = y1
        } else {
            val x1 = x0 + dx * share
            var y = y0
            for (k in from until to) { val h = if (sum > 0) dy * nodes[k].value / sum else 0.0; place(nodes[k], x0, y, x1, y + h); y += h }
            x0 = x1
        }
        rest -= sum
        from = to
    }
}

/**
 * An icicle: one row for each depth, from the root at the top. The width of a node shows its value, from 0 to 1. The space next
 * to the children is the value of the node itself.
 */
public fun <T> icicle(root: TreeNode<T>): List<TreeBox<T>> {
    val out = arrayListOf(TreeBox(root, 0.0, -1.0, 1.0, 0.0))
    var i = 0
    while (i < out.size) {
        val b = out[i++]
        var x = b.left
        for (n in b.node.children) {
            val w = if (b.node.value > 0) (b.right - b.left) * n.value / b.node.value else 0.0
            out += TreeBox(n, x, b.bottom - 1, x + w, b.bottom)
            x += w
        }
    }
    return out
}

/** The circle of a node in a [circlePacking]. */
public class TreeCircle<T>(public val node: TreeNode<T>, public val x: Double, public val y: Double, public val radius: Double) {
    override fun toString(): String = "TreeCircle(${node.item}, $x, $y, $radius)"
}

/**
 * Circle packing: the area of each leaf shows its value, and a parent is a circle around its children. The circle of the root has
 * a radius of 1 and its center at 0. The siblings touch each other (Wang and others, 2006).
 *
 * @param padding the free space around each circle, as a share of the radius of the largest leaf.
 */
public fun <T> circlePacking(root: TreeNode<T>, padding: Double = 0.06): List<TreeCircle<T>> {
    require(padding >= 0) { "the padding must be 0 or more, got $padding" }
    val nodes = root.all()
    val gap = padding * sqrt(nodes.filter { it.isLeaf }.maxOf { it.value })
    val circles = HashMap<TreeNode<T>, Circle>()
    for (node in nodes.asReversed()) {
        val inner = node.children.map { circles.getValue(it) }
        val radius = if (inner.isEmpty()) sqrt(node.value) else {
            for (c in inner) c.r += gap / 2
            val r = pack(inner)
            for (c in inner) c.r -= gap / 2
            r + gap / 2
        }
        circles[node] = Circle(0.0, 0.0, radius)
    }
    val scale = circles.getValue(root).r.let { if (it > 0) 1 / it else 1.0 }
    // The place of a child counts from the center of its parent, so it moves with it.
    for (node in nodes) for (child in node.children) {
        val p = circles.getValue(node)
        circles.getValue(child).let { it.x += p.x; it.y += p.y }
    }
    return nodes.map { n -> circles.getValue(n).let { TreeCircle(n, it.x * scale, it.y * scale, it.r * scale) } }
}

internal class Circle(var x: Double, var y: Double, var r: Double)

/** Puts [circles] next to each other around 0 and returns the radius of the circle around them. */
internal fun pack(circles: List<Circle>): Double {
    if (circles.isEmpty()) return 0.0
    val a = circles[0]
    a.x = 0.0
    a.y = 0.0
    if (circles.size == 1) return a.r
    val b = circles[1]
    a.x = -b.r
    b.x = a.r
    b.y = 0.0
    if (circles.size > 2) {
        // The front is the ring of circles on the outside. Each new circle touches two neighbors of the front.
        class Link(val c: Circle) { lateinit var next: Link; lateinit var previous: Link }
        fun score(l: Link): Double {
            val p = l.c
            val q = l.next.c
            val sum = p.r + q.r
            if (sum == 0.0) return 0.0
            val x = (p.x * q.r + q.x * p.r) / sum
            val y = (p.y * q.r + q.y * p.r) / sum
            return x * x + y * y
        }
        place(b, a, circles[2])
        var la = Link(a)
        var lb = Link(b)
        val lc = Link(circles[2])
        la.next = lb; lc.previous = lb
        lb.next = lc; la.previous = lc
        lc.next = la; lb.previous = la
        var i = 3
        next@ while (i < circles.size) {
            val c = circles[i]
            place(la.c, lb.c, c)
            // Looks both ways along the front for a circle in the way, the nearer side first.
            var j = lb.next
            var k = la.previous
            var sj = lb.c.r
            var sk = la.c.r
            do {
                if (sj <= sk) {
                    if (overlaps(j.c, c)) { lb = j; la.next = lb; lb.previous = la; continue@next }
                    sj += j.c.r
                    j = j.next
                } else {
                    if (overlaps(k.c, c)) { la = k; la.next = lb; lb.previous = la; continue@next }
                    sk += k.c.r
                    k = k.previous
                }
            } while (j !== k.next)
            val link = Link(c)
            link.previous = la
            link.next = lb
            la.next = link
            lb.previous = link
            lb = link
            // The next circle goes to the pair nearest to the middle.
            var best = score(la)
            var l = link
            while (true) {
                l = l.next
                if (l === lb) break
                val s = score(l)
                if (s < best) { la = l; best = s }
            }
            lb = la.next
            i++
        }
    }
    val around = enclose(circles)
    for (c in circles) { c.x -= around.x; c.y -= around.y }
    return around.r
}

// Puts c next to both a and b.
private fun place(b: Circle, a: Circle, c: Circle) {
    val dx = b.x - a.x
    val dy = b.y - a.y
    val d2 = dx * dx + dy * dy
    if (d2 == 0.0) { c.x = a.x + c.r; c.y = a.y; return }
    val a2 = (a.r + c.r) * (a.r + c.r)
    val b2 = (b.r + c.r) * (b.r + c.r)
    if (a2 > b2) {
        val x = (d2 + b2 - a2) / (2 * d2)
        val y = sqrt(max(0.0, b2 / d2 - x * x))
        c.x = b.x - x * dx - y * dy
        c.y = b.y - x * dy + y * dx
    } else {
        val x = (d2 + a2 - b2) / (2 * d2)
        val y = sqrt(max(0.0, a2 / d2 - x * x))
        c.x = a.x + x * dx - y * dy
        c.y = a.y + x * dy + y * dx
    }
}

private fun overlaps(a: Circle, b: Circle): Boolean {
    val dr = a.r + b.r - 1e-6 * max(1e-12, a.r + b.r)
    val dx = b.x - a.x
    val dy = b.y - a.y
    return dr > 0 && dr * dr > dx * dx + dy * dy
}

/** The smallest circle around [circles]. */
internal fun enclose(circles: List<Circle>): Circle {
    // Welzl's method with move to front: the circle is set by at most three of the circles on its edge.
    val list = ArrayList(circles)
    var edge = listOf<Circle>()
    var around: Circle? = null
    var i = 0
    while (i < list.size) {
        val c = list[i]
        if (around != null && holds(around, c)) { i++; continue }
        edge = extend(edge, c)
        around = around(edge)
        i = 0
    }
    return around!!
}

private fun holds(a: Circle, b: Circle): Boolean {
    val dr = a.r - b.r + max(max(a.r, b.r), 1e-300) * 1e-9
    val dx = b.x - a.x
    val dy = b.y - a.y
    return dr >= 0 && dr * dr >= dx * dx + dy * dy
}

private fun extend(edge: List<Circle>, c: Circle): List<Circle> {
    fun fits(set: List<Circle>) = around(set).let { a -> edge.all { holds(a, it) } && holds(a, c) }
    if (edge.all { holds(c, it) }) return listOf(c)
    for (e in edge) if (fits(listOf(e, c))) return listOf(e, c)
    // More than one set of three can hold the others. Only the smallest circle is right.
    var best: List<Circle>? = null
    for (i in edge.indices) for (j in i + 1 until edge.size) {
        val set = listOf(edge[i], edge[j], c)
        if (fits(set) && (best == null || around(set).r < around(best).r)) best = set
    }
    if (best != null) return best
    // Only rounding leads here. The widest set still holds every circle after the next step.
    return (edge + c).sortedByDescending { it.r }.take(3)
}

private fun around(edge: List<Circle>): Circle = when (edge.size) {
    1 -> edge[0].let { Circle(it.x, it.y, it.r) }
    2 -> {
        val (a, b) = edge
        val dx = b.x - a.x
        val dy = b.y - a.y
        val l = sqrt(dx * dx + dy * dy)
        val t = if (l == 0.0) 0.0 else (b.r - a.r) / l
        Circle((a.x + b.x + dx * t) / 2, (a.y + b.y + dy * t) / 2, (l + a.r + b.r) / 2)
    }
    else -> {
        // The circle that touches all three from outside (the problem of Apollonius).
        val (a, b, c) = edge
        val a2 = a.x - b.x
        val a3 = a.x - c.x
        val b2 = a.y - b.y
        val b3 = a.y - c.y
        val c2 = b.r - a.r
        val c3 = c.r - a.r
        val d1 = a.x * a.x + a.y * a.y - a.r * a.r
        val d2 = d1 - b.x * b.x - b.y * b.y + b.r * b.r
        val d3 = d1 - c.x * c.x - c.y * c.y + c.r * c.r
        val ab = a3 * b2 - a2 * b3
        val xa = (b2 * d3 - b3 * d2) / (ab * 2) - a.x
        val xb = (b3 * c2 - b2 * c3) / ab
        val ya = (a3 * d2 - a2 * d3) / (ab * 2) - a.y
        val yb = (a2 * c3 - a3 * c2) / ab
        val p = xb * xb + yb * yb - 1
        val q = 2 * (a.r + xa * xb + ya * yb)
        val s = xa * xa + ya * ya - a.r * a.r
        val r = -(if (kotlin.math.abs(p) > 1e-6) (q + sqrt(max(0.0, q * q - 4 * p * s))) / (2 * p) else s / q)
        Circle(a.x + xa + xb * r, a.y + ya + yb * r, r)
    }
}
