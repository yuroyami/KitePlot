/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.hierarchy

import io.github.yuroyami.kiteplot.CartesianScope
import io.github.yuroyami.kiteplot.PlotShape
import io.github.yuroyami.kiteplot.color.Palette
import io.github.yuroyami.kiteplot.color.PlotColor
import io.github.yuroyami.kiteplot.scene.TextAnchor
import io.github.yuroyami.kiteplot.shape
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/** A circle that stands for one set in [euler]. y grows upwards. */
public class SetCircle internal constructor(public val name: String, public val x: Double, public val y: Double, public val radius: Double) {
    override fun toString(): String = "SetCircle($name at $x, $y, radius $radius)"
}

/**
 * Places a circle for each of [sets]. The area of a circle is the size of its set, and two circles share the area that their sets
 * share, as far as circles can do that. Sets with nothing in common stay apart, and a set inside another one is drawn inside of it.
 *
 * With three sets or more, an exact answer does not always exist. The result is then the closest one that a search finds, and the area
 * where three circles meet can differ from the data.
 */
public fun euler(sets: Map<String, Set<*>>): List<SetCircle> {
    val names = sets.keys.toList()
    val all = sets.values.toList()
    val r = DoubleArray(all.size) { sqrt(all[it].size / PI) }
    val shared = Array(all.size) { i -> DoubleArray(all.size) { j -> all[i].count { it in all[j] }.toDouble() } }
    val place = arrange(r, shared)
    return names.indices.map { SetCircle(names[it], place[2 * it], place[2 * it + 1], r[it]) }
}

/** The area that two circles with the radii [r] and [s] share when their middles are [d] apart. */
internal fun lens(r: Double, s: Double, d: Double): Double {
    if (d >= r + s) return 0.0
    val small = min(r, s)
    if (d <= abs(r - s)) return PI * small * small
    val a = acos(((d * d + r * r - s * s) / (2 * d * r)).coerceIn(-1.0, 1.0))
    val b = acos(((d * d + s * s - r * r) / (2 * d * s)).coerceIn(-1.0, 1.0))
    return r * r * (a - sin(2 * a) / 2) + s * s * (b - sin(2 * b) / 2)
}

// The distance at which two circles share [area]. The shared area falls while the distance grows.
private fun distanceFor(r: Double, s: Double, area: Double): Double {
    var low = abs(r - s)
    var high = r + s
    repeat(60) {
        val middle = (low + high) / 2
        if (lens(r, s, middle) > area) low = middle else high = middle
    }
    return (low + high) / 2
}

// Moves the circles until each pair has its distance. Several starts, because one can end in a bad place.
private fun arrange(r: DoubleArray, shared: Array<DoubleArray>): DoubleArray {
    val n = r.size
    val size = r.maxOrNull() ?: 0.0
    if (n == 0 || size == 0.0) return DoubleArray(2 * n)
    // The lowest and the highest distance that is right for each pair.
    val low = Array(n) { DoubleArray(n) }
    val high = Array(n) { DoubleArray(n) { Double.POSITIVE_INFINITY } }
    for (i in 0 until n) for (j in 0 until n) if (i != j) {
        val a = shared[i][j]
        when {
            a == 0.0 -> low[i][j] = (r[i] + r[j]) * 1.03
            a >= PI * min(r[i], r[j]).let { it * it } * (1 - 1e-9) -> high[i][j] = abs(r[i] - r[j])
            else -> distanceFor(r[i], r[j], a).let { low[i][j] = it; high[i][j] = it }
        }
    }
    val rnd = Random(1)
    var best = DoubleArray(2 * n)
    var bestLoss = Double.POSITIVE_INFINITY
    for (start in 0 until if (n < 3) 1 else 12) {
        val p = DoubleArray(2 * n) { k ->
            val angle = PI / 2 + 2 * PI * (k / 2) / n
            if (start == 0) size * (if (k % 2 == 0) cos(angle + PI / 2) else sin(angle + PI / 2)) else rnd.nextDouble(-2 * size, 2 * size)
        }
        val loss = settle(p, low, high)
        if (loss < bestLoss * (1 - 1e-6)) { best = p; bestLoss = loss }
        if (bestLoss < 1e-12 * size * size) break
    }
    return best
}

// Moves each pair half of the way to its distance, over and over. Returns the rest that is left.
private fun settle(p: DoubleArray, low: Array<DoubleArray>, high: Array<DoubleArray>): Double {
    val n = low.size
    var loss = 0.0
    val share = 1.0 / max(1, n - 1)
    val move = DoubleArray(p.size)
    for (round in 0 until 4000) {
        loss = 0.0
        move.fill(0.0)
        for (i in 0 until n) for (j in 0 until i) {
            var dx = p[2 * i] - p[2 * j]
            var dy = p[2 * i + 1] - p[2 * j + 1]
            var d = hypot(dx, dy)
            if (d < 1e-12) { dx = 1.0; dy = 0.0; d = 0.0 } else { dx /= d; dy /= d }
            val by = d.coerceIn(low[i][j], high[i][j]) - d
            loss += by * by
            move[2 * i] += dx * by / 2 * share
            move[2 * i + 1] += dy * by / 2 * share
            move[2 * j] -= dx * by / 2 * share
            move[2 * j + 1] -= dy * by / 2 * share
        }
        if (loss < 1e-20) break
        for (k in p.indices) p[k] += move[k]
    }
    return loss
}

private val SetColors: (String, Int) -> PlotColor = { _, i -> Palette.Kite10[i] }

/**
 * An Euler diagram: a circle for each set, with areas that show how much is in the sets and how much they share. See [euler] for the
 * limits. A number shows how many elements are in exactly the sets that meet there, when it has room.
 */
public fun CartesianScope.eulerDiagram(sets: Map<String, Set<*>>, color: (name: String, index: Int) -> PlotColor = SetColors) {
    require(sets.size <= MAX_SETS) { "an Euler diagram takes up to $MAX_SETS sets, got ${sets.size}" }
    circles(sets, euler(sets), color)
}

/**
 * A Venn diagram of two or three sets: circles of one size that show every way in which the sets can meet, also the empty ones. Each
 * place shows how many elements are in exactly those sets. Use [eulerDiagram] when the areas should show the numbers.
 */
public fun CartesianScope.vennDiagram(sets: Map<String, Set<*>>, color: (name: String, index: Int) -> PlotColor = SetColors) {
    require(sets.size in 2..3) { "a Venn diagram takes 2 or 3 sets, got ${sets.size}" }
    val away = if (sets.size == 2) 0.55 else 0.62
    circles(sets, sets.keys.mapIndexed { i, name ->
        val angle = if (sets.size == 2) PI * (1 - i) else PI * 5 / 6 - i * 2 * PI / 3
        SetCircle(name, away * cos(angle), away * sin(angle), 1.0)
    }, color)
}

private const val MAX_SETS = 12
private const val POINTS = 96
private const val GRID = 90

private fun CartesianScope.circles(sets: Map<String, Set<*>>, circles: List<SetCircle>, color: (String, Int) -> PlotColor) {
    val shown = circles.filter { it.radius > 0 }
    if (shown.isEmpty()) return
    val left = shown.minOf { it.x - it.radius }
    val right = shown.maxOf { it.x + it.radius }
    val bottom = shown.minOf { it.y - it.radius }
    val top = shown.maxOf { it.y + it.radius }
    val room = max(right - left, top - bottom) * 0.12
    equalAspect()
    xAxis { hide(); limits(left - room, right + room) }
    yAxis { hide(); limits(bottom - room, top + room) }
    val colors = circles.withIndex().associate { (i, c) -> c.name to color(c.name, i) }
    // Large circles first, so a small one inside stays on top and a pointer finds it.
    shape(shown.sortedByDescending { it.radius }, { c ->
        PlotShape(listOf(listOf(DoubleArray(2 * POINTS) { k -> (2 * PI * (k / 2) / POINTS).let { if (k % 2 == 0) c.x + c.radius * cos(it) else c.y + c.radius * sin(it) } })))
    }) {
        color { colors.getValue(it.name).withAlpha(0.45f) }
        label { it.name }
        describe { "${it.name}: ${sets.getValue(it.name).size}" }
        showInLegend = false
    }
    val counts = regions(shown.map { sets.getValue(it.name) })
    val spots = spots(shown, left, right, bottom, top)
    val middleX = shown.sumOf { it.x } / shown.size
    val middleY = shown.sumOf { it.y } / shown.size
    drawAbovePanel {
        val unit = at(1.0, 0.0)!!.x - at(0.0, 0.0)!!.x
        for ((mask, spot) in spots) {
            // A number needs about this much room.
            if (spot.room * unit < theme.typography.dataLabel.size * 0.6f) continue
            val p = at(spot.x, spot.y) ?: continue
            text("${counts[mask] ?: 0}", p.x, p.y)
        }
        for (c in shown) {
            // The name goes to the edge that looks away from the other circles.
            val dx = c.x - middleX
            val dy = c.y - middleY
            val d = hypot(dx, dy)
            val (ux, uy) = if (d < 1e-6 * c.radius) 0.0 to 1.0 else dx / d to dy / d
            val p = at(c.x + ux * c.radius, c.y + uy * c.radius) ?: continue
            val style = theme.typography.axisTitle
            // A long name moves over its circle, so it stays inside of the plot.
            val half = textWidth(c.name, style) / 2
            val side = if (ux > 0.3) 1 else if (ux < -0.3) -1 else 0
            val middle = p.x + (ux * 6).toFloat() + side * half
            val x = if (2 * half >= panel.width) (panel.left + panel.right) / 2 else middle.coerceIn(panel.left + half, panel.right - half)
            text(c.name, x, p.y - (uy * 10).toFloat(), style, TextAnchor.Center)
        }
    }
}

/** How many elements are in exactly the sets of each mask. Bit i stands for set i. */
internal fun regions(sets: List<Set<*>>): Map<Int, Int> {
    val masks = HashMap<Any?, Int>()
    for ((i, set) in sets.withIndex()) for (e in set) masks[e] = (masks[e] ?: 0) or (1 shl i)
    return masks.values.groupingBy { it }.eachCount()
}

internal class Spot(val x: Double, val y: Double, val room: Double)

/** For each way in which the circles meet, the point that is farthest from every edge. */
internal fun spots(circles: List<SetCircle>, left: Double, right: Double, bottom: Double, top: Double): Map<Int, Spot> {
    val best = HashMap<Int, Spot>()
    for (i in 0..GRID) for (j in 0..GRID) {
        val x = left + (right - left) * i / GRID
        val y = bottom + (top - bottom) * j / GRID
        var mask = 0
        var room = Double.POSITIVE_INFINITY
        for ((k, c) in circles.withIndex()) {
            val inside = c.radius - hypot(x - c.x, y - c.y)
            if (inside > 0) mask = mask or (1 shl k)
            room = min(room, abs(inside))
        }
        if (mask != 0 && room > (best[mask]?.room ?: 0.0) * (1 + 1e-9)) best[mask] = Spot(x, y, room)
    }
    return best
}
